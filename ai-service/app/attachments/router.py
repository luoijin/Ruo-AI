from fastapi import APIRouter, Depends, Query, Request
from fastapi.responses import Response, StreamingResponse
from sqlalchemy.ext.asyncio import AsyncSession

from app.attachments.schemas import (
    AttachmentInitRequest,
    AttachmentResponse,
    ChunkUploadResponse,
    ConversationAttachmentResponse,
)
from app.attachments.service import (
    delete_attachment,
    export_attachment_file,
    get_attachment_detail,
    get_attachment_original,
    init_attachment,
    list_conversation_attachments,
    stream_attachment_events,
    upload_attachment_chunk,
)
from app.conversations.service import get_current_user_id
from app.core.database import get_db_session

router = APIRouter(prefix="/attachments", tags=["attachments"])
conversation_attachments_router = APIRouter(prefix="/conversations", tags=["attachments"])


@conversation_attachments_router.get(
    "/{conversation_id}/attachments",
    response_model=list[ConversationAttachmentResponse],
)
async def get_conversation_attachments(
    request: Request,
    conversation_id: str,
    session: AsyncSession = Depends(get_db_session),
):
    user_id = await get_current_user_id(request)
    return await list_conversation_attachments(
        session,
        user_id=user_id,
        conversation_id=conversation_id,
    )


@router.post("/init", response_model=AttachmentResponse)
async def post_attachment_init(
    request: Request,
    req: AttachmentInitRequest,
    session: AsyncSession = Depends(get_db_session),
):
    user_id = await get_current_user_id(request)
    return await init_attachment(session, user_id, req)


@router.put("/{attachment_id}/chunk", response_model=ChunkUploadResponse)
async def put_attachment_chunk(
    request: Request,
    attachment_id: str,
    chunk_index: int = Query(default=0, ge=0),
    session: AsyncSession = Depends(get_db_session),
):
    user_id = await get_current_user_id(request)
    raw_bytes = await request.body()
    return await upload_attachment_chunk(
        session,
        user_id=user_id,
        attachment_id=attachment_id,
        chunk_index=chunk_index,
        chunk_bytes=raw_bytes,
    )


@router.get("/{attachment_id}/events")
async def get_attachment_events(
    request: Request,
    attachment_id: str,
    session: AsyncSession = Depends(get_db_session),
):
    user_id = await get_current_user_id(request)
    return StreamingResponse(
        stream_attachment_events(session, user_id=user_id, attachment_id=attachment_id),
        media_type="text/event-stream",
        headers={"Cache-Control": "no-cache", "Connection": "keep-alive"},
    )


@router.get("/{attachment_id}", response_model=AttachmentResponse)
async def get_attachment(
    request: Request,
    attachment_id: str,
    session: AsyncSession = Depends(get_db_session),
):
    user_id = await get_current_user_id(request)
    return await get_attachment_detail(session, user_id=user_id, attachment_id=attachment_id)


@router.get("/{attachment_id}/export")
async def get_attachment_export(
    request: Request,
    attachment_id: str,
    format: str = Query(default="txt"),
    session: AsyncSession = Depends(get_db_session),
):
    user_id = await get_current_user_id(request)
    data, media_type, download_name = await export_attachment_file(
        session,
        user_id=user_id,
        attachment_id=attachment_id,
        fmt=format,
    )
    return Response(
        content=data,
        media_type=media_type,
        headers={"Content-Disposition": f'attachment; filename="{download_name}"'},
    )


@router.get("/{attachment_id}/original")
async def get_attachment_original_file(
    request: Request,
    attachment_id: str,
    session: AsyncSession = Depends(get_db_session),
):
    user_id = await get_current_user_id(request)
    data, media_type, filename = await get_attachment_original(
        session,
        user_id=user_id,
        attachment_id=attachment_id,
    )
    safe_filename = filename.replace("\r", "").replace("\n", "").replace('"', "")
    return Response(
        content=data,
        media_type=media_type,
        headers={"Content-Disposition": f'attachment; filename="{safe_filename}"'},
    )


@router.delete("/{attachment_id}")
async def remove_attachment(
    request: Request,
    attachment_id: str,
    session: AsyncSession = Depends(get_db_session),
):
    user_id = await get_current_user_id(request)
    await delete_attachment(session, user_id=user_id, attachment_id=attachment_id)
    return {"status": "ok", "message": "Attachment deleted"}
