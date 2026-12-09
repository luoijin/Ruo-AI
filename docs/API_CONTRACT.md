# API Contract

- **Purpose:** Define all /v1 endpoints, SSE events, error format, idempotency and versioning. Canonical home for the API.
- **Audience:** Backend and client engineers, agents.
- **Status:** Draft
- **Last updated:** 2026-12-07
- **Related docs:** [DATA_MODEL](DATA_MODEL.md), [RUST_CORE](RUST_CORE.md), [AI_PIPELINE](AI_PIPELINE.md), [SECURITY_PRIVACY](SECURITY_PRIVACY.md)

All endpoints live under `/v1` [v1]. Numeric defaults are starting points to tune. Contracts stay gateway-ready.

## Auth [v1]
| Method | Path | Notes |
|---|---|---|
| POST | /auth/google | Verify Google ID token; requires invite code or allowlisted email to sign up |
| POST | /auth/email/request | Send one-time code |
| POST | /auth/email/verify | Exchange code for tokens |
| POST | /auth/refresh | Rotating refresh token |

Access token about 15 min; refresh token about 30 days, rotating, stored hashed.

## Profile [v1]
GET `/me` (profile: `id`, `email`, `ui_lang`, `preferred_ai_lang`) · PATCH `/me` (update `ui_lang`, `preferred_ai_lang`) · POST `/me/export` (async data export) · DELETE `/me` (authenticated in-app account deletion; hard-deletes the user and cascades to account data, including attachments and original chunks; returns `{"status":"ok"}`).

## Conversations [v1]
POST `/conversations` requires a client-generated UUID `conversation_id`; when omitted, `title` defaults to `"Bagong Pag-uusap"`, `active_language` to `"en"`, and `study_mode_default` to `false`. Supported language codes are `"auto"`, `"en"`, `"tl-PH"`, `"taglish"`, `"ceb"`, and `"ceb-en"`. Setting `active_language` to a non-`"auto"` code on create or `PATCH /conversations/{id}` locks the conversation's reply language (`language_locked = true`); setting `"auto"` unlocks per-turn detection. Repeating the same ID for the same owner returns the existing row without changing it; an ID owned by another user returns `409 CONVERSATION_ID_CONFLICT`.

GET `/conversations` accepts `q`, `limit`, `before_updated_at`, `before_id`, and `include_deleted`. Results are newest-first by `(updated_at DESC, id DESC)`. The cursor fields must be supplied together; the next page uses the last row's `updated_at` and `id`. `include_deleted=true` is for sync and includes tombstones with `deleted_at`; normal UI reads exclude soft-deleted conversations. PATCH `/conversations/{id}` (rename, study mode, active language) and DELETE `/conversations/{id}` (soft delete) are server-first and online-only in Phase 1.

GET `/conversations/{id}` returns conversation metadata. GET `/conversations/{id}/messages` accepts `limit`, `before_created_at`, and `before_id`, ordered newest-first by `(created_at DESC, id DESC)`; clients reverse a page for chronological display. Each message includes its stable `status` (`complete`, `streaming`, or `failed`). Note: message responses use `content_md` (Markdown source), not `content`. The client configures its page size and bounded recent-message sync window. Delete tombstones are propagated through the conversation list, not by returning deleted messages.

## Messages [v1]
Message responses are `MessageItem` objects with fields: `id`, `conversation_id`, `client_msg_id`, `parent_message_id` (nullable), `role`, `content_md`, `citations_json` (nullable), `study_step` (nullable), `language` (nullable), `model_used` (nullable), `status`, `created_at`. `GET /conversations/{id}/messages` returns a bare list of `MessageItem`; message `content` in a send request is separate from response `content_md`.

POST `/conversations/{id}/messages` starts an SSE stream. Body fields:
| Field | Meaning |
|---|---|
| client_msg_id | Required idempotency key (time-ordered unique ID from the client) |
| content | Required user message text |
| parent_message_id | For edit or regenerate (default null) |
| attachment_ids | Attachments to include (default `[]`) |
| intent | summarize, explain, translate, solve, check_answer (optional, default null) |
| study_mode | boolean (default `false`) |

## Attachments [v1]
POST `/attachments/init` (reserves bytes against a 250,000,000-byte per-account cumulative cap; enforces the existing 15 MiB/file limit; the documented 5 uploads/day target is not currently enforced by this router) · PUT `/attachments/{id}/chunk` (about 2 MB chunks; the final chunk enqueues a background job and returns `status="queued"` immediately, and the worker then performs extraction, Vision OCR, topic categorization, and `pgvector` + `tsvector` chunk indexing, retrying transient failures) · GET `/attachments/{id}` (metadata, status and category; clients poll until `ready`/`failed` before sending an attachment) · GET `/attachments/{id}/events` (SSE: `uploading`, `queued`, `parsing`, `indexing`, `ready`, `failed`) · GET `/attachments/{id}/original` (authenticated original bytes; only the owning account) · GET `/attachments/{id}/export?format=txt|pdf` (download extracted text as `.txt` or `.pdf`) · DELETE `/attachments/{id}`. Successful original uploads remain in PostgreSQL until their conversation/attachment or account is deleted; processing failures discard their raw chunks.

GET `/conversations/{id}/attachments` returns the owning user's message-linked attachments (`attachment_id`, `client_msg_id`, filename, MIME type, size and original availability). Attachments are linked to a user message when its send request is accepted.

## Audio [v1]
POST `/audio/transcribe` (multipart audio file + optional `language_hint`) returns `transcript`, `detected_language`, `confidence`.

## Feedback [v1]
POST `/feedback` with rating, reason code, optional comment, linked to a message.

## SSE events (message stream) [v1]
```
event: status
data: {"state":"working","assistant_message_id":"...","elapsed_sec":15}

event: meta
data: {"client_msg_id":"...","user_message_id":"...","assistant_message_id":"...","detected_language":"tl-PH","user_language":"tl-PH","active_language":"tl-PH","study_step":1,"model":"...","fallback":false,"replayed":false}

event: delta
data: {"text":"Una, tingnan natin ang "}

event: citation
data: {"attachment_id":"...","page":3,"snippet":"..."}

event: done
data: {"client_msg_id":"...","assistant_message_id":"...","replayed":false,"usage":{"input_tokens":840,"output_tokens":210},"finish_reason":"stop"}

event: error
data: {"code":"RATE_LIMIT_EXCEEDED","message":"...","retryable":true,"retry_after_sec":42}
```
Numbers above are illustrative payload examples, not limits. The `fallback` flag is set when a fallback model was used ([AI_PIPELINE](AI_PIPELINE.md)).

`status` keep-alive: emitted (with a `: keep-alive` SSE comment) only when no chunk has been written for `SSE_KEEPALIVE_INTERVAL_SECONDS` (default `15`, `0` disables). It is never persisted and never sent after `done` or `error`. Keep-alives are best-effort across intermediaries; clients keep their own timeout/reconnect logic and ignore `status` if not explicitly handled.

`usage` in `done`: `usage` is present on first completion (`replayed=false`) when a provider reply was generated; replayed `done` (`replayed=true`, `finish_reason="stop"`) omits `usage`, and the safety-moderation completion (`model="safety_moderation"`, no provider tokens) also omits `usage`. Clients must tolerate `usage` being absent. A replayed stream is `meta` + one full `delta` + `done`; no second user row is created. No zero/placeholder `usage` is sent on replays.

## Errors [v1]
Problem-details object (type, title, status, detail) plus a machine-readable `code` and a `request_id`. Content type `application/problem+json`.

SSE `error` events carry `{"code","message","retryable","retry_after_sec"}` (`retry_after_sec` optional/nullable; `message` is generic, never echoes user content, tokens, keys, or raw provider bodies). Stable SSE error codes on the message stream, with retryable semantics:
| Code | Retryable | Notes |
|---|---|---|
| `CONVERSATION_NOT_FOUND` | false | Conversation missing or not owned |
| `IDEMPOTENCY_CONFLICT` | false | Same `client_msg_id` reused with different content/conversation |
| `STREAM_IN_PROGRESS` | true | Original send still active; `retry_after_sec=1`; retry the same `client_msg_id`. Rust maps this server code to client `STREAM_BUSY`, not `CONFLICT`. |
| `QUOTA_EXCEEDED` | false | Daily quota exhausted; `retry_after_sec` may carry retry time; not charged again on retry |
| `RATE_LIMIT_EXCEEDED` | true | Provider rate limit passthrough; `retry_after_sec=30` |
| `INTERNAL_ERROR` | true | Unexpected failure; no raw provider/network detail |

Additionally, any backend `AppException.code` raised mid-stream is passed through as the SSE `code` with `retryable = code != "QUOTA_EXCEEDED"` and `retry_after_sec` from the error extra (currently `AI_PROVIDER_ERROR`, `AI_PROVIDER_UNAVAILABLE`, `PROVIDER_KEY_MISSING` from `GeminiProvider`); clients must tolerate unknown codes (map to `INTERNAL`).

Client mapping (backend code -> `CoreError`, `docs/RUST_CORE.md`): `RATE_LIMIT_EXCEEDED` -> `RATE_LIMITED`; `QUOTA_EXCEEDED` stays `QUOTA_EXCEEDED`; **`STREAM_IN_PROGRESS` -> `STREAM_BUSY`, not `CONFLICT`**; `IDEMPOTENCY_CONFLICT` -> `CONFLICT`. `STREAM_IN_PROGRESS` is the server SSE code; `STREAM_BUSY` is the Rust/client code surfaced after Rust's bounded `STREAM_IN_PROGRESS` retries are exhausted. Non-SSE HTTP failures use problem-details codes (e.g. `UNAUTHORIZED`, `INVALID_TOKEN`, `INVALID_REFRESH_TOKEN`, `TOKEN_EXPIRED`, `TOKEN_REVOKED`, `CONVERSATION_ID_CONFLICT`, `INVALID_CURSOR`, `AppException`-based 422s; request-validation 422 returns input-free problem+json `VALIDATION_ERROR`; invalid cursor values return 4xx `INVALID_CURSOR`, never 500), distinct from the SSE list above; the Rust client normalizes auth failures to `UNAUTHENTICATED`.

## Idempotency [v1]
`messages.client_msg_id` is unique. The client-generated `client_msg_id` identifies the send and is the client-side stream handle; database `messages.id` values are server IDs and are returned separately as `user_message_id` and `assistant_message_id`. An assistant row uses `asst_{client_msg_id}` as its unique client idempotency key.

A send persists its user row and streaming assistant placeholder before emitting deltas. A retry with the same `client_msg_id` returns a full replay when complete; while the original is active it returns `STREAM_IN_PROGRESS` with `retryable=true` and `retry_after_sec`; after a failed stream it restarts generation using the same rows and does not charge quota again. Rust retries `STREAM_IN_PROGRESS` with the same `client_msg_id`, using `retry_after_sec` when supplied or bounded backoff otherwise; it surfaces retryable **`STREAM_BUSY`, not `CONFLICT`, only after bounded attempts are exhausted**. The assistant row's final content and `complete` state are committed before the `done` event. Retries never create another user or assistant row. Mid-stream continuation from a byte/event cursor is not promised. Outbox replays rely on this behavior ([DATA_MODEL](DATA_MODEL.md)).

## Versioning rules [v1]
- Breaking changes require `/v2` paths; additive changes (new optional fields, new SSE events) stay in `/v1`.
- Clients ignore unknown SSE events and fields.
- Any contract change updates this doc, the Rust types and the changelog in the same change.
