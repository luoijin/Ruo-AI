import io
import json
import zipfile
from dataclasses import dataclass

import fitz
from docx import Document

from app.core.errors import AppException
from app.providers.base import ModelProvider

MAX_ATTACHMENT_BYTES = 15 * 1024 * 1024  # 15 MB
MAX_PDF_PAGES = 50
MAX_DOCX_UNCOMPRESSED_BYTES = 50 * 1024 * 1024  # Zip-bomb protection

SUPPORTED_MIME_TYPES = {
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "text/plain",
    "text/csv",
    "image/png",
    "image/jpeg",
    "image/webp",
}


@dataclass
class ExtractedDocument:
    full_markdown: str
    page_count: int
    token_count: int
    ocr_pages: list[int]


def estimate_tokens(text: str) -> int:
    # Rough 4 chars/token approximation for routing short vs long documents.
    return max(1, len(text) // 4) if text.strip() else 0


def detect_mime_from_header(raw_bytes: bytes, declared_mime: str, filename: str) -> str:
    """Verify file type by magic header rather than trusting filename extension alone."""
    if raw_bytes.startswith(b"%PDF-"):
        return "application/pdf"
    if raw_bytes.startswith(b"\x89PNG\r\n\x1a\n"):
        return "image/png"
    if raw_bytes.startswith(b"\xff\xd8\xff"):
        return "image/jpeg"
    if len(raw_bytes) >= 12 and raw_bytes[:4] == b"RIFF" and raw_bytes[8:12] == b"WEBP":
        return "image/webp"
    if raw_bytes.startswith(b"PK\x03\x04"):
        try:
            with zipfile.ZipFile(io.BytesIO(raw_bytes)) as zf:
                total_uncompressed = sum(info.file_size for info in zf.infolist())
                if total_uncompressed > MAX_DOCX_UNCOMPRESSED_BYTES:
                    raise AppException(
                        422,
                        "ZIP_BOMB_REJECTED",
                        "File Rejected",
                        "Document archive exceeds safe uncompressed size limits.",
                    )
                if "word/document.xml" in zf.namelist():
                    return "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        except AppException:
            raise
        except zipfile.BadZipFile:
            raise AppException(422, "CORRUPT_FILE", "Corrupt File", "The uploaded archive is corrupt.")

    if declared_mime in ("text/plain", "text/csv") or filename.lower().endswith((".txt", ".csv")):
        try:
            raw_bytes.decode("utf-8")
            return "text/csv" if declared_mime == "text/csv" or filename.lower().endswith(".csv") else "text/plain"
        except UnicodeDecodeError:
            raise AppException(422, "UNSUPPORTED_TYPE", "Unsupported File", "Text file must be valid UTF-8.")

    raise AppException(
        422,
        "UNSUPPORTED_TYPE",
        "Unsupported File",
        "Supported types are PDF, DOCX, TXT, CSV, PNG, JPEG, and WEBP.",
    )


async def extract_document(
    raw_bytes: bytes,
    *,
    declared_mime: str,
    filename: str,
    provider: ModelProvider,
) -> ExtractedDocument:
    if len(raw_bytes) > MAX_ATTACHMENT_BYTES:
        raise AppException(422, "FILE_TOO_LARGE", "File Too Large", "Attachment exceeds 15 MB limit.")

    verified_mime = detect_mime_from_header(raw_bytes, declared_mime, filename)

    if verified_mime in ("image/png", "image/jpeg", "image/webp"):
        ocr_text = await provider.ocr_image(raw_bytes, verified_mime)
        md = f"<!-- page:1 -->\n{ocr_text.strip()}"
        return ExtractedDocument(
            full_markdown=md,
            page_count=1,
            token_count=estimate_tokens(md),
            ocr_pages=[1],
        )

    if verified_mime == "application/pdf":
        return await _extract_pdf(raw_bytes, provider)

    if verified_mime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document":
        return _extract_docx(raw_bytes)

    text = raw_bytes.decode("utf-8").strip()
    md = f"<!-- page:1 -->\n{text}"
    return ExtractedDocument(
        full_markdown=md,
        page_count=1,
        token_count=estimate_tokens(md),
        ocr_pages=[],
    )


async def _extract_pdf(raw_bytes: bytes, provider: ModelProvider) -> ExtractedDocument:
    try:
        doc = fitz.open(stream=raw_bytes, filetype="pdf")
    except Exception:
        raise AppException(422, "CORRUPT_FILE", "Corrupt PDF", "Could not open PDF document.")

    try:
        if doc.needs_pass:
            raise AppException(
                422,
                "PASSWORD_PROTECTED",
                "Password Protected",
                "Password-protected PDFs are not supported.",
            )
        if doc.page_count > MAX_PDF_PAGES:
            raise AppException(
                422,
                "PAGE_LIMIT_EXCEEDED",
                "Too Many Pages",
                f"PDF exceeds the {MAX_PDF_PAGES}-page limit.",
            )

        sections: list[str] = []
        ocr_pages: list[int] = []
        for idx in range(doc.page_count):
            page_num = idx + 1
            page = doc.load_page(idx)
            text = (page.get_text("text") or "").strip()
            if len(text) < 20:
                pix = page.get_pixmap(dpi=150)
                png_bytes = pix.tobytes("png")
                ocr_text = (await provider.ocr_image(png_bytes, "image/png")).strip()
                if ocr_text:
                    text = ocr_text
                    ocr_pages.append(page_num)
            sections.append(f"<!-- page:{page_num} -->\n{text}")

        full_md = "\n\n".join(sections).strip()
        return ExtractedDocument(
            full_markdown=full_md,
            page_count=doc.page_count,
            token_count=estimate_tokens(full_md),
            ocr_pages=ocr_pages,
        )
    finally:
        doc.close()


def _extract_docx(raw_bytes: bytes) -> ExtractedDocument:
    try:
        doc = Document(io.BytesIO(raw_bytes))
    except Exception:
        raise AppException(422, "CORRUPT_FILE", "Corrupt DOCX", "Could not read DOCX document.")

    parts: list[str] = ["<!-- page:1 -->"]
    for para in doc.paragraphs:
        text = para.text.strip()
        if text:
            parts.append(text)
    for table in doc.tables:
        rows_md: list[str] = []
        for row_idx, row in enumerate(table.rows):
            cells = [cell.text.strip().replace("\n", " ") for cell in row.cells]
            rows_md.append("| " + " | ".join(cells) + " |")
            if row_idx == 0:
                rows_md.append("| " + " | ".join(["---"] * len(cells)) + " |")
        if rows_md:
            parts.append("\n".join(rows_md))

    full_md = "\n\n".join(parts).strip()
    return ExtractedDocument(
        full_markdown=full_md,
        page_count=1,
        token_count=estimate_tokens(full_md),
        ocr_pages=[],
    )


def format_ocr_pages_json(ocr_pages: list[int]) -> str:
    return json.dumps(ocr_pages)
