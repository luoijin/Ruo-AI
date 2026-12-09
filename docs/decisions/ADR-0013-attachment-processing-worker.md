# ADR-0013: Background attachment-processing worker

- **Purpose:** Automate document processing (extract/OCR/classify/chunk/embed) off the upload request path with retries, leasing and cleanup.
- **Audience:** Engineers, agents, owner.
- **Status:** Accepted
- **Last updated:** 2026-12-10
- **Related docs:** [ADR-0007](ADR-0007-postgres-queue-and-quotas.md), [ADR-0012](ADR-0012-account-backed-attachment-retention.md), [AI_PIPELINE](../AI_PIPELINE.md), [API_CONTRACT](../API_CONTRACT.md)

**ADR status:** Accepted with owner approval (2026-12-10). Implements the in-process worker already described by ADR-0007 and the file-extraction pipeline.

## Context

Document processing previously ran synchronously inside the final chunk-upload request. Slow OCR/embedding on mid-range phones and flaky networks held the request open, a single provider failure discarded the upload with no retry, and nothing reclaimed interrupted work after a restart. The `processing_jobs` table existed but no worker consumed it. The security baseline also requires predictable cleanup of expired in-progress uploads.

## Decision

- Add an in-process, single-instance asyncio worker started from the FastAPI lifespan (`app/attachments/worker.py`, started in `app/main.py`). No Redis, Celery, or extra service is introduced (ADR-0005, ADR-0007).
- The final chunk upload enqueues the job (`status="queued"`) and returns immediately; the worker performs extraction, Vision OCR, topic classification, chunking, embedding, and indexing.
- Claims use `SELECT ... FOR UPDATE SKIP LOCKED` with a lease (`locked_by`, `lease_expires_at`) and heartbeat. One job is processed at a time.
- Transient failures (provider 429/5xx, unexpected errors) are retried with exponential backoff (`next_attempt_at`) up to `MAX_ATTEMPTS`; validation/extraction errors (4xx such as unsupported type or password-protected) fail immediately. Exhausted jobs mark the attachment `failed` with an error code.
- Stale leases are requeued (or failed when attempts are exhausted), and expired in-progress uploads are swept.
- The client polls `GET /attachments/{id}` until a terminal status before sending, so the existing "send only ready attachments" rule still holds.
- The worker can be disabled with `ATTACHMENT_WORKER_ENABLED=false` (for example in tests or a migration window).

## Consequences

- Uploads return faster; processing continues in the background and survives transient failures and restarts.
- Behavior change: invalid/password-protected files now surface as a `failed` attachment status shortly after upload instead of a synchronous `422` on the chunk request. The client maps a failed poll to an upload error.
- One in-process worker limits throughput to a single instance; acceptable for the invite-only beta (ADR-0007). Scaling out requires preserving the `SKIP LOCKED` + lease semantics across processes.
- No new provider data category; the same extraction/embedding calls are made, just off the request path.
