import re
from pathlib import Path

import fitz

from app.core.errors import AppException

_PAGE_MARKER_RE = re.compile(r"<!--\s*page:(\d+)\s*-->\s*")


def _clean_export_text(full_markdown: str) -> str:
    return _PAGE_MARKER_RE.sub(lambda m: f"--- Page {m.group(1)} ---\n", full_markdown).strip()


def export_extracted_document(
    *,
    full_markdown: str,
    filename: str,
    fmt: str,
) -> tuple[bytes, str, str]:
    """Export extracted document text as UTF-8 .txt or multi-page .pdf."""
    normalized = fmt.strip().lower()
    stem = Path(filename).stem or "extracted"
    clean_text = _clean_export_text(full_markdown)

    if normalized == "txt":
        return clean_text.encode("utf-8"), "text/plain; charset=utf-8", f"{stem}-extracted.txt"

    if normalized == "pdf":
        doc = fitz.open()
        try:
            page_width, page_height = 595, 842  # A4
            margin = 48
            rect = fitz.Rect(margin, margin, page_width - margin, page_height - margin)
            paragraphs = clean_text.splitlines() or [""]
            lines_per_page = 42
            for start in range(0, len(paragraphs), lines_per_page):
                page = doc.new_page(width=page_width, height=page_height)
                block_text = "\n".join(paragraphs[start : start + lines_per_page])
                page.insert_textbox(rect, block_text, fontsize=10.5, fontname="helv")
            return doc.tobytes(), "application/pdf", f"{stem}-extracted.pdf"
        finally:
            doc.close()

    raise AppException(
        422,
        "VALIDATION_ERROR",
        "Unsupported Format",
        "Export format must be 'txt' or 'pdf'.",
    )
