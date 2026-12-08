import json
from collections.abc import AsyncIterator
from datetime import UTC, datetime, timedelta

from sqlalchemy import delete, func, or_, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.attachments.models import Attachment, ExtractedContent, ProcessingJob, UploadChunk
from app.attachments.schemas import (
    AttachmentInitRequest,
    AttachmentResponse,
    ChunkUploadResponse,
    ConversationAttachmentResponse,
)
from app.auth.models import User
from app.conversations.models import Conversation, Message, MessageAttachment
from app.core.errors import AppException
from app.documents import (
    LONG_DOCUMENT_TOKEN_THRESHOLD,
    SUPPORTED_MIME_TYPES,
    classify_document_topic,
    export_extracted_document,
    extract_document,
    format_ocr_pages_json,
    hybrid_search_chunks,
    index_document_chunks,
    wrap_untrusted_document_text,
)
from app.providers.registry import get_model_provider

RAW_UPLOAD_TTL_HOURS = 24
MAX_ACCOUNT_ATTACHMENT_BYTES = 250_000_000


def _to_attachment_response(att: Attachment, token_count: int | None = None) -> AttachmentResponse:
    return AttachmentResponse(
        id=att.id,
        filename=att.filename,
        mime_type=att.mime_type,
        size_bytes=att.size_bytes,
        page_count=att.page_count,
        status=att.status,
        error_code=att.error_code,
        category=att.category,
        token_count=token_count,
        created_at=att.created_at,
        updated_at=att.updated_at,
    )


async def init_attachment(
    session: AsyncSession,
    user_id: str,
    req: AttachmentInitRequest,
) -> AttachmentResponse:
    if req.mime_type not in SUPPORTED_MIME_TYPES:
        raise AppException(
            422,
            "UNSUPPORTED_TYPE",
            "Unsupported File",
            "Supported types are PDF, DOCX, TXT, CSV, PNG, JPEG, and WEBP.",
        )
    user = await session.scalar(select(User).where(User.id == user_id).with_for_update())
    if user is None:
        raise AppException(404, "USER_NOT_FOUND", "Not Found", "User not found.")

    now = datetime.now(UTC).replace(tzinfo=None)
    expired = (
        (
            await session.execute(
                select(Attachment).where(
                    Attachment.user_id == user_id,
                    Attachment.status == "uploading",
                    Attachment.expires_at <= now,
                )
            )
        )
        .scalars()
        .all()
    )
    for attachment in expired:
        await session.delete(attachment)

    current_bytes = await session.scalar(
        select(func.coalesce(func.sum(Attachment.size_bytes), 0)).where(
            Attachment.user_id == user_id,
            or_(
                Attachment.original_available.is_(True),
                Attachment.status.in_(("uploading", "parsing", "indexing")),
            ),
        )
    )
    if int(current_bytes or 0) + req.size_bytes > MAX_ACCOUNT_ATTACHMENT_BYTES:
        raise AppException(
            413,
            "ATTACHMENT_STORAGE_QUOTA_EXCEEDED",
            "Attachment Storage Full",
            "The account's retained attachment storage limit has been reached.",
        )

    att = Attachment(
        user_id=user_id,
        sha256=req.sha256,
        filename=req.filename.strip(),
        mime_type=req.mime_type,
        size_bytes=req.size_bytes,
        status="uploading",
        expires_at=now + timedelta(hours=RAW_UPLOAD_TTL_HOURS),
    )
    session.add(att)
    await session.flush()
    session.add(ProcessingJob(attachment_id=att.id, status="queued", stage="uploading"))
    await session.commit()
    return _to_attachment_response(att)


async def upload_attachment_chunk(
    session: AsyncSession,
    *,
    user_id: str,
    attachment_id: str,
    chunk_index: int,
    chunk_bytes: bytes,
) -> ChunkUploadResponse:
    att = await session.scalar(select(Attachment).where(Attachment.id == attachment_id, Attachment.user_id == user_id))
    if att is None:
        raise AppException(404, "ATTACHMENT_NOT_FOUND", "Not Found", "Attachment not found.")
    if not chunk_bytes:
        raise AppException(422, "VALIDATION_ERROR", "Empty Chunk", "Chunk body cannot be empty.")

    existing = await session.scalar(
        select(UploadChunk).where(
            UploadChunk.attachment_id == attachment_id,
            UploadChunk.chunk_index == chunk_index,
        )
    )
    if existing is None:
        session.add(UploadChunk(attachment_id=attachment_id, chunk_index=chunk_index, data=chunk_bytes))
    else:
        existing.data = chunk_bytes
    await session.commit()

    total_received = await session.scalar(
        select(func.coalesce(func.sum(func.length(UploadChunk.data)), 0)).where(
            UploadChunk.attachment_id == attachment_id
        )
    )
    received_bytes = int(total_received or 0)
    if received_bytes > att.size_bytes:
        raise AppException(422, "FILE_TOO_LARGE", "Size Mismatch", "Uploaded chunks exceed declared size.")

    if received_bytes == att.size_bytes:
        await process_attachment(session, attachment=att)

    return ChunkUploadResponse(
        attachment_id=att.id,
        chunk_index=chunk_index,
        received_bytes=received_bytes,
        total_bytes=att.size_bytes,
        status=att.status,
    )


async def process_attachment(session: AsyncSession, *, attachment: Attachment) -> Attachment:
    """Assemble chunks, extract/OCR text, classify topic, chunk+embed, and purge raw chunks."""
    provider = get_model_provider()
    job = await session.scalar(select(ProcessingJob).where(ProcessingJob.attachment_id == attachment.id))
    if job is None:
        job = ProcessingJob(attachment_id=attachment.id, status="running", stage="parsing", attempts=1)
        session.add(job)
    else:
        job.status = "running"
        job.stage = "parsing"
        job.attempts += 1

    attachment.status = "parsing"
    await session.commit()

    chunk_rows = (
        (
            await session.execute(
                select(UploadChunk)
                .where(UploadChunk.attachment_id == attachment.id)
                .order_by(UploadChunk.chunk_index.asc())
            )
        )
        .scalars()
        .all()
    )
    raw_bytes = b"".join(row.data for row in chunk_rows)

    try:
        extracted = await extract_document(
            raw_bytes,
            declared_mime=attachment.mime_type,
            filename=attachment.filename,
            provider=provider,
        )
        category = classify_document_topic(extracted.full_markdown)
        attachment.status = "indexing"
        attachment.page_count = extracted.page_count
        attachment.category = category
        job.stage = "indexing"
        await session.flush()

        existing_extracted = await session.scalar(
            select(ExtractedContent).where(ExtractedContent.attachment_id == attachment.id)
        )
        if existing_extracted is None:
            session.add(
                ExtractedContent(
                    attachment_id=attachment.id,
                    full_markdown=extracted.full_markdown,
                    token_count=extracted.token_count,
                    ocr_pages_json=format_ocr_pages_json(extracted.ocr_pages),
                    category=category,
                )
            )
        else:
            existing_extracted.full_markdown = extracted.full_markdown
            existing_extracted.token_count = extracted.token_count
            existing_extracted.ocr_pages_json = format_ocr_pages_json(extracted.ocr_pages)
            existing_extracted.category = category

        await index_document_chunks(
            session,
            attachment_id=attachment.id,
            full_markdown=extracted.full_markdown,
            provider=provider,
        )

        attachment.status = "ready"
        attachment.error_code = None
        attachment.original_available = True
        attachment.expires_at = None
        job.status = "ready"
        job.stage = "ready"
        await session.commit()
        return attachment
    except AppException as exc:
        await session.execute(delete(UploadChunk).where(UploadChunk.attachment_id == attachment.id))
        attachment.status = "failed"
        attachment.original_available = False
        attachment.error_code = exc.code
        job.status = "failed"
        job.stage = "failed"
        job.error_code = exc.code
        await session.commit()
        raise
    except Exception:
        await session.execute(delete(UploadChunk).where(UploadChunk.attachment_id == attachment.id))
        attachment.status = "failed"
        attachment.original_available = False
        attachment.error_code = "PROCESSING_ERROR"
        job.status = "failed"
        job.stage = "failed"
        job.error_code = "PROCESSING_ERROR"
        await session.commit()
        raise


async def get_attachment_detail(session: AsyncSession, *, user_id: str, attachment_id: str) -> AttachmentResponse:
    att = await session.scalar(select(Attachment).where(Attachment.id == attachment_id, Attachment.user_id == user_id))
    if att is None:
        raise AppException(404, "ATTACHMENT_NOT_FOUND", "Not Found", "Attachment not found.")
    extracted = await session.scalar(select(ExtractedContent).where(ExtractedContent.attachment_id == attachment_id))
    return _to_attachment_response(att, token_count=extracted.token_count if extracted else None)


async def list_conversation_attachments(
    session: AsyncSession,
    *,
    user_id: str,
    conversation_id: str,
) -> list[ConversationAttachmentResponse]:
    conversation = await session.scalar(
        select(Conversation).where(
            Conversation.id == conversation_id,
            Conversation.user_id == user_id,
            Conversation.deleted_at.is_(None),
        )
    )
    if conversation is None:
        raise AppException(404, "CONVERSATION_NOT_FOUND", "Not Found", "Conversation not found.")
    rows = await session.execute(
        select(Attachment, MessageAttachment.client_msg_id)
        .join(MessageAttachment, MessageAttachment.attachment_id == Attachment.id)
        .join(Message, Message.client_msg_id == MessageAttachment.client_msg_id)
        .where(
            Attachment.user_id == user_id,
            MessageAttachment.conversation_id == conversation_id,
            Message.conversation_id == conversation_id,
            Message.role == "user",
        )
        .order_by(Message.created_at.asc(), Attachment.created_at.asc(), Attachment.id.asc())
    )
    return [
        ConversationAttachmentResponse(
            attachment_id=attachment.id,
            client_msg_id=client_msg_id,
            filename=attachment.filename,
            mime_type=attachment.mime_type,
            size_bytes=attachment.size_bytes,
            original_available=attachment.original_available,
        )
        for attachment, client_msg_id in rows.all()
    ]


async def get_attachment_original(
    session: AsyncSession,
    *,
    user_id: str,
    attachment_id: str,
) -> tuple[bytes, str, str]:
    attachment = await session.scalar(
        select(Attachment).where(Attachment.id == attachment_id, Attachment.user_id == user_id)
    )
    if attachment is None:
        raise AppException(404, "ATTACHMENT_NOT_FOUND", "Not Found", "Attachment not found.")
    if attachment.status != "ready" or not attachment.original_available:
        raise AppException(409, "ATTACHMENT_ORIGINAL_UNAVAILABLE", "Not Available", "Original file is not available.")
    chunks = (
        (
            await session.execute(
                select(UploadChunk)
                .where(UploadChunk.attachment_id == attachment_id)
                .order_by(UploadChunk.chunk_index.asc())
            )
        )
        .scalars()
        .all()
    )
    original = b"".join(chunk.data for chunk in chunks)
    if len(original) != attachment.size_bytes:
        raise AppException(500, "ATTACHMENT_STORAGE_ERROR", "Storage Error", "Original file could not be read.")
    return original, attachment.mime_type, attachment.filename


async def link_attachments_to_message(
    session: AsyncSession,
    *,
    user_id: str,
    conversation_id: str,
    client_msg_id: str,
    attachment_ids: list[str],
) -> None:
    unique_ids = list(dict.fromkeys(attachment_ids))
    if not unique_ids:
        return
    await validate_message_attachments(session, user_id=user_id, attachment_ids=unique_ids)
    session.add_all(
        MessageAttachment(
            attachment_id=attachment_id,
            client_msg_id=client_msg_id,
            conversation_id=conversation_id,
        )
        for attachment_id in unique_ids
    )


async def validate_message_attachments(
    session: AsyncSession,
    *,
    user_id: str,
    attachment_ids: list[str],
) -> None:
    unique_ids = list(dict.fromkeys(attachment_ids))
    if not unique_ids:
        return
    owned_ids = set(
        (
            await session.execute(
                select(Attachment.id).where(
                    Attachment.id.in_(unique_ids),
                    Attachment.user_id == user_id,
                    Attachment.status == "ready",
                )
            )
        ).scalars()
    )
    if owned_ids != set(unique_ids):
        raise AppException(404, "ATTACHMENT_NOT_FOUND", "Not Found", "Attachment not found.")


async def export_attachment_file(
    session: AsyncSession,
    *,
    user_id: str,
    attachment_id: str,
    fmt: str,
) -> tuple[bytes, str, str]:
    att = await session.scalar(select(Attachment).where(Attachment.id == attachment_id, Attachment.user_id == user_id))
    if att is None:
        raise AppException(404, "ATTACHMENT_NOT_FOUND", "Not Found", "Attachment not found.")
    extracted = await session.scalar(select(ExtractedContent).where(ExtractedContent.attachment_id == attachment_id))
    if extracted is None or att.status != "ready":
        raise AppException(409, "ATTACHMENT_NOT_READY", "Not Ready", "Attachment extraction is not ready.")
    return export_extracted_document(
        full_markdown=extracted.full_markdown,
        filename=att.filename,
        fmt=fmt,
    )


async def delete_attachment(session: AsyncSession, *, user_id: str, attachment_id: str) -> None:
    att = await session.scalar(select(Attachment).where(Attachment.id == attachment_id, Attachment.user_id == user_id))
    if att is None:
        raise AppException(404, "ATTACHMENT_NOT_FOUND", "Not Found", "Attachment not found.")
    await session.delete(att)
    await session.commit()


async def stream_attachment_events(
    session: AsyncSession,
    *,
    user_id: str,
    attachment_id: str,
) -> AsyncIterator[str]:
    att = await session.scalar(select(Attachment).where(Attachment.id == attachment_id, Attachment.user_id == user_id))
    if att is None:
        yield f"event: failed\ndata: {json.dumps({'code': 'ATTACHMENT_NOT_FOUND'})}\n\n"
        return
    payload = {
        "attachment_id": att.id,
        "status": att.status,
        "category": att.category,
        "page_count": att.page_count,
        "error_code": att.error_code,
    }
    yield f"event: {att.status}\ndata: {json.dumps(payload)}\n\n"


async def build_attachment_context_and_citations(
    session: AsyncSession,
    *,
    user_id: str,
    attachment_ids: list[str],
    query: str,
) -> tuple[str | None, list[dict[str, object]]]:
    """Assemble injection-isolated document context and validated page citations for chat."""
    if not attachment_ids:
        return None, []

    rows = (
        await session.execute(
            select(Attachment, ExtractedContent)
            .join(ExtractedContent, ExtractedContent.attachment_id == Attachment.id)
            .where(
                Attachment.id.in_(attachment_ids),
                Attachment.user_id == user_id,
                Attachment.status == "ready",
            )
        )
    ).all()
    if not rows:
        return None, []

    provider = get_model_provider()
    context_blocks: list[str] = []
    citations: list[dict[str, object]] = []

    short_rows = [(att, ext) for att, ext in rows if ext.token_count <= LONG_DOCUMENT_TOKEN_THRESHOLD]
    long_rows = [(att, ext) for att, ext in rows if ext.token_count > LONG_DOCUMENT_TOKEN_THRESHOLD]

    for att, ext in short_rows:
        wrapped = wrap_untrusted_document_text(
            ext.full_markdown,
            attachment_id=att.id,
            filename=att.filename,
            category=ext.category,
        )
        attachment_block = (
            f"Attachment `{att.filename}` (id={att.id}, category={ext.category}, pages={att.page_count}):\n{wrapped}"
        )
        context_blocks.append(attachment_block)
        snippet = ext.full_markdown.replace("\n", " ").strip()[:180]
        citations.append({"attachment_id": att.id, "page": 1, "snippet": snippet})

    if long_rows:
        long_map = {att.id: (att, ext) for att, ext in long_rows}
        retrieved = await hybrid_search_chunks(
            session,
            attachment_ids=list(long_map.keys()),
            query=query,
            provider=provider,
            top_k=6,
        )
        for chunk in retrieved:
            att, ext = long_map[chunk.attachment_id]
            page = max(1, min(chunk.page_number, max(1, att.page_count)))
            wrapped = wrap_untrusted_document_text(
                chunk.content,
                attachment_id=att.id,
                filename=att.filename,
                category=ext.category,
                page=page,
            )
            context_blocks.append(
                f"Attachment `{att.filename}` (id={att.id}, category={ext.category}, page={page}):\n{wrapped}"
            )
            citations.append(
                {
                    "attachment_id": att.id,
                    "page": page,
                    "snippet": chunk.content.replace("\n", " ").strip()[:180],
                }
            )

    return "\n\n".join(context_blocks), citations
