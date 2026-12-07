from collections.abc import AsyncIterator
from dataclasses import dataclass
from typing import Protocol


@dataclass
class ChatChunk:
    text: str
    finish_reason: str | None = None
    input_tokens: int = 0
    output_tokens: int = 0
    model_used: str | None = None
    fallback: bool = False


@dataclass
class ChatRequest:
    messages: list[dict[str, str]]
    model: str | None = None
    system_instruction: str | None = None
    temperature: float = 0.7
    images: list[dict[str, str]] | None = None


class ModelProvider(Protocol):
    async def stream_chat(self, request: ChatRequest) -> AsyncIterator[ChatChunk]:
        """Stream response tokens as chunks."""
        ...

    async def embed(self, texts: list[str]) -> list[list[float]]:
        """Generate embedding vectors for a list of text chunks."""
        ...

    async def ocr_image(self, image_bytes: bytes, mime_type: str) -> str:
        """Extract Markdown text and math/tables from an image or scanned page."""
        ...

    async def transcribe(
        self, audio_bytes: bytes, mime_type: str, language_hint: str | None = None
    ) -> dict[str, object]:
        """Transcribe audio bytes and return transcript, detected_language, confidence."""
        ...

    async def moderate(self, text: str) -> dict[str, bool | float]:
        """Basic moderation check; returns flags like is_harmful, self_harm."""
        ...
