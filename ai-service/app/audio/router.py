from fastapi import APIRouter, File, Form, Request, UploadFile
from pydantic import BaseModel

from app.conversations.service import get_current_user_id
from app.core.errors import AppException
from app.providers.registry import get_model_provider

router = APIRouter(prefix="/audio", tags=["audio"])

MAX_AUDIO_BYTES = 15 * 1024 * 1024
SUPPORTED_AUDIO_MIMES = {
    "audio/wav",
    "audio/x-wav",
    "audio/mpeg",
    "audio/mp3",
    "audio/mp4",
    "audio/m4a",
    "audio/aac",
    "audio/ogg",
    "audio/webm",
}


class TranscribeResponse(BaseModel):
    transcript: str
    detected_language: str
    confidence: float


@router.post("/transcribe", response_model=TranscribeResponse)
async def post_audio_transcribe(
    request: Request,
    file: UploadFile = File(...),
    language_hint: str | None = Form(default=None),
):
    await get_current_user_id(request)
    mime = (file.content_type or "audio/mpeg").lower()
    if mime not in SUPPORTED_AUDIO_MIMES:
        raise AppException(
            422,
            "UNSUPPORTED_AUDIO_TYPE",
            "Unsupported Audio",
            "Supported audio types are WAV, MP3, M4A/MP4, AAC, OGG, and WEBM.",
        )
    audio_bytes = await file.read()
    if not audio_bytes:
        raise AppException(422, "VALIDATION_ERROR", "Empty Audio", "Audio file cannot be empty.")
    if len(audio_bytes) > MAX_AUDIO_BYTES:
        raise AppException(422, "FILE_TOO_LARGE", "Audio Too Large", "Audio file exceeds 15 MB limit.")

    provider = get_model_provider()
    res = await provider.transcribe(audio_bytes, mime, language_hint=language_hint)
    return TranscribeResponse(
        transcript=str(res.get("transcript", "")),
        detected_language=str(res.get("detected_language", language_hint or "en")),
        confidence=float(res.get("confidence", 0.85)),
    )
