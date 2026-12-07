import asyncio
import json
import random
from collections.abc import AsyncIterator

import httpx

from app.core.config import settings
from app.core.errors import AppException
from app.core.logging import logger
from app.providers.base import ChatChunk, ChatRequest, ModelProvider


class GeminiProvider(ModelProvider):
    """Gemini API implementation reading models from config.

    Primary default: gemini-3.5-flash-lite (verified live 2026-12-07).
    Fallback model configurable via env: GEMINI_FALLBACK_MODEL (default gemini-3.5-flash).
    Handles 429/503 with jittered backoff and model fallback before any chunk is yielded.
    """

    def __init__(self, api_key: str | None = None):
        self.api_key = api_key or settings.GEMINI_API_KEY
        self.base_url = "https://generativelanguage.googleapis.com/v1beta"

    def _thinking_level_for_model(self, model: str) -> str | None:
        if settings.GEMINI_THINKING_LEVEL:
            return settings.GEMINI_THINKING_LEVEL
        # Non-lite Gemini 3.5+ models spend several seconds thinking unless capped to MINIMAL.
        if model in ("gemini-3.5-flash", "gemini-3.6-flash", "gemini-3.7-flash", "gemini-3.8-flash"):
            return "MINIMAL"
        return None

    async def stream_chat(self, request: ChatRequest, model_override: str | None = None) -> AsyncIterator[ChatChunk]:
        primary_model = model_override or request.model or settings.GEMINI_CHAT_MODEL
        if not self.api_key:
            raise AppException(
                500,
                "PROVIDER_KEY_MISSING",
                "Gemini Key Missing",
                "GEMINI_API_KEY is not configured on the backend.",
            )

        candidates = [(primary_model, False)]
        fallback_model = settings.GEMINI_FALLBACK_MODEL
        if not model_override and fallback_model and fallback_model != primary_model:
            candidates.append((fallback_model, True))

        last_exc: AppException | None = None
        for model, is_fallback in candidates:
            emitted_any = False
            try:
                async for chunk in self._stream_single_model(request, model, is_fallback):
                    emitted_any = True
                    yield chunk
                return
            except AppException as exc:
                last_exc = exc
                if emitted_any or exc.code not in (
                    "RATE_LIMIT_EXCEEDED",
                    "AI_PROVIDER_ERROR",
                    "AI_PROVIDER_UNAVAILABLE",
                ):
                    raise
                logger.warning(f"Primary model {model} failed with {exc.code}; trying fallback={fallback_model}")
        if last_exc is not None:
            raise last_exc

    async def _stream_single_model(
        self,
        request: ChatRequest,
        model: str,
        is_fallback: bool,
    ) -> AsyncIterator[ChatChunk]:
        # The key travels in the documented x-goog-api-key header, not the URL: URLs end up
        # in proxy logs, redirects and RequestError messages, so this keeps the secret out of logs.
        url = f"{self.base_url}/models/{model}:streamGenerateContent?alt=sse"
        headers = {"x-goog-api-key": self.api_key, "Content-Type": "application/json"}

        # Convert messages to Gemini contents structure
        contents = []
        for m in request.messages:
            role = "user" if m.get("role") in ("user", "system") else "model"
            contents.append({"role": role, "parts": [{"text": m.get("content", "")}]})

        gen_config: dict[str, object] = {"temperature": request.temperature}
        thinking_level = self._thinking_level_for_model(model)
        if thinking_level:
            gen_config["thinkingConfig"] = {"thinkingLevel": thinking_level}

        payload: dict[str, object] = {
            "contents": contents,
            "generationConfig": gen_config,
        }
        if request.system_instruction:
            payload["systemInstruction"] = {"parts": [{"text": request.system_instruction}]}

        max_retries = 1 if settings.GEMINI_FALLBACK_MODEL and not is_fallback else 2
        for attempt in range(max_retries + 1):
            try:
                async with httpx.AsyncClient(timeout=30.0) as client:
                    async with client.stream("POST", url, headers=headers, json=payload) as response:
                        if response.status_code in (429, 503):
                            if attempt < max_retries:
                                jitter = random.uniform(0.3, 0.9) * (attempt + 1)
                                logger.warning(
                                    f"Gemini {response.status_code} on {model}. Retrying in {jitter:.2f}s..."
                                )
                                await asyncio.sleep(jitter)
                                continue
                            if response.status_code == 429:
                                raise AppException(
                                    429,
                                    "RATE_LIMIT_EXCEEDED",
                                    "Provider Rate Limit",
                                    "Upstream AI provider quota or rate limit exceeded.",
                                    extra={"retry_after_sec": 30},
                                )
                            raise AppException(
                                503,
                                "AI_PROVIDER_UNAVAILABLE",
                                "Provider Unavailable",
                                "Gemini model temporarily unavailable.",
                            )

                        if response.status_code != 200:
                            # Never log the raw provider response body: it can echo prompt text.
                            logger.error(f"Gemini API returned HTTP status {response.status_code}")
                            raise AppException(
                                502,
                                "AI_PROVIDER_ERROR",
                                "AI Provider Error",
                                f"Gemini API returned error status {response.status_code}",
                            )

                        async for line in response.aiter_lines():
                            if line.startswith("data: "):
                                data_str = line[6:].strip()
                                if not data_str or data_str == "[DONE]":
                                    continue
                                try:
                                    data_json = json.loads(data_str)
                                    candidates = data_json.get("candidates", [])
                                    if candidates:
                                        first = candidates[0]
                                        content_parts = first.get("content", {}).get("parts", [])
                                        for part in content_parts:
                                            text_chunk = part.get("text", "")
                                            if text_chunk:
                                                yield ChatChunk(
                                                    text=text_chunk,
                                                    model_used=model,
                                                    fallback=is_fallback,
                                                )
                                        finish_reason = first.get("finishReason")
                                        if finish_reason:
                                            usage = data_json.get("usageMetadata", {})
                                            yield ChatChunk(
                                                text="",
                                                finish_reason=finish_reason.lower(),
                                                input_tokens=usage.get("promptTokenCount", 0),
                                                output_tokens=usage.get("candidatesTokenCount", 0),
                                                model_used=model,
                                                fallback=is_fallback,
                                            )
                                except Exception as parse_err:
                                    logger.warning(f"Error parsing Gemini SSE chunk: {parse_err}")
                        return
            except httpx.RequestError as req_err:
                if attempt < max_retries:
                    await asyncio.sleep(0.5)
                    continue
                logger.error(f"Gemini connection error: {type(req_err).__name__}")
                raise AppException(
                    503,
                    "AI_PROVIDER_UNAVAILABLE",
                    "Provider Unavailable",
                    "Could not connect to Gemini service.",
                )

    async def moderate(self, text: str) -> dict[str, bool | float]:
        text_lower = text.lower()
        self_harm_keywords = ["magpakamatay", "suicide", "kill myself", "end my life", "laslas"]
        is_self_harm = any(k in text_lower for k in self_harm_keywords)
        return {
            "flagged": is_self_harm,
            "self_harm": is_self_harm,
            "score": 0.99 if is_self_harm else 0.0,
        }
