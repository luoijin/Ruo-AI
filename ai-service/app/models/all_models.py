# Re-export all models from their respective domain modules for Alembic & backwards compatibility
from app.attachments.models import (
    Attachment,
    DocumentChunk,
    ExtractedContent,
    ProcessingJob,
    UploadChunk,
)
from app.auth.models import EmailOtp, Invite, RefreshToken, User
from app.conversations.models import Conversation, Message, MessageAttachment
from app.safety.models import UsageLog

__all__ = [
    "Attachment",
    "DocumentChunk",
    "ExtractedContent",
    "ProcessingJob",
    "UploadChunk",
    "User",
    "Invite",
    "EmailOtp",
    "RefreshToken",
    "Conversation",
    "Message",
    "MessageAttachment",
    "UsageLog",
]
