from datetime import datetime

from pydantic import BaseModel, Field


class AttachmentInitRequest(BaseModel):
    filename: str = Field(..., min_length=1, max_length=255)
    mime_type: str = Field(..., min_length=3, max_length=120)
    size_bytes: int = Field(..., ge=1, le=15 * 1024 * 1024)
    sha256: str | None = Field(default=None, min_length=64, max_length=64)


class AttachmentResponse(BaseModel):
    id: str
    filename: str
    mime_type: str
    size_bytes: int
    page_count: int
    status: str
    error_code: str | None = None
    category: str | None = None
    token_count: int | None = None
    created_at: datetime
    updated_at: datetime


class ConversationAttachmentResponse(BaseModel):
    attachment_id: str
    client_msg_id: str
    filename: str
    mime_type: str
    size_bytes: int
    original_available: bool


class ChunkUploadResponse(BaseModel):
    attachment_id: str
    chunk_index: int
    received_bytes: int
    total_bytes: int
    status: str
