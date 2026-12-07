import asyncio
import hashlib
import math
import re
from collections.abc import AsyncIterator

from app.core.config import settings
from app.providers.base import ChatChunk, ChatRequest, ModelProvider


def _fake_embedding(text: str, dim: int) -> list[float]:
    vec = [0.0] * dim
    tokens = re.findall(r"[a-z0-9]+", text.lower()) or ["empty"]
    for tok in tokens:
        digest = hashlib.sha256(tok.encode("utf-8")).digest()
        idx = int.from_bytes(digest[:4], "big") % dim
        sign = 1.0 if digest[4] % 2 == 0 else -1.0
        vec[idx] += sign
    norm = math.sqrt(sum(v * v for v in vec)) or 1.0
    return [v / norm for v in vec]


class FakeProvider(ModelProvider):
    """Deterministic streaming, embedding, OCR, and transcription provider for offline tests."""

    def __init__(self, sample_response: str | None = None, delay_sec: float = 0.01):
        self.sample_response = sample_response or (
            "Kumusta! Handa akong tulungan ka sa iyong pag-aaral. "
            "Una, alamin natin kung ano ang target concept na kailangan mong lutasin. "
            "May tanong ka ba tungkol sa math, science, o Filipino?"
        )
        self.delay_sec = delay_sec

    async def stream_chat(self, request: ChatRequest) -> AsyncIterator[ChatChunk]:
        # Split sample response into small token-like pieces
        words = self.sample_response.split(" ")
        for i, word in enumerate(words):
            if self.delay_sec > 0:
                await asyncio.sleep(self.delay_sec)
            prefix = "" if i == 0 else " "
            yield ChatChunk(text=f"{prefix}{word}")

        # Final chunk with finish reason and token stats
        yield ChatChunk(
            text="",
            finish_reason="stop",
            input_tokens=len(request.messages) * 15,
            output_tokens=len(words) * 2,
        )

    async def embed(self, texts: list[str]) -> list[list[float]]:
        dim = settings.GEMINI_EMBEDDING_DIM
        return [_fake_embedding(text, dim) for text in texts]

    async def ocr_image(self, image_bytes: bytes, mime_type: str) -> str:
        return "Sample OCR extracted text from image."

    async def transcribe(
        self, audio_bytes: bytes, mime_type: str, language_hint: str | None = None
    ) -> dict[str, object]:
        return {
            "transcript": "Paano ba mag-solve ng quadratic equation?",
            "detected_language": language_hint or "taglish",
            "confidence": 0.92,
        }

    async def moderate(self, text: str) -> dict[str, bool | float]:
        text_lower = text.lower()
        # Basic self-harm and harm keywords detection
        self_harm_keywords = ["magpakamatay", "suicide", "kill myself", "end my life", "laslas"]
        is_self_harm = any(k in text_lower for k in self_harm_keywords)
        return {
            "flagged": is_self_harm,
            "self_harm": is_self_harm,
            "score": 0.99 if is_self_harm else 0.0,
        }
