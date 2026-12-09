# Automation Workflow: Automatic Attachment Processing

- **Purpose:** Document the chosen automation workflow for Ruo AI: turning an uploaded study document into searchable, citation-ready knowledge without manual steps.
- **Audience:** Owner, course reviewer, engineers.
- **Status:** Implemented (ADR-0013)
- **Last updated:** 2026-12-10
- **Related docs:** [AI pipeline](AI_PIPELINE.md), [ADR-0007 Postgres queue](decisions/ADR-0007-postgres-queue-and-quotas.md), [Security and privacy](SECURITY_PRIVACY.md)

---

## I. Identify the Problem (the "Why")

### a. Problem to solve
Ruo AI lets a student attach a PDF, DOCX, image, or text file so the tutor can answer from that material. Turning a raw file into usable knowledge means extracting text, running OCR on scanned pages, detecting the topic, splitting the text into chunks, and generating embeddings for semantic search. Today this heavy processing runs *synchronously inside the upload request* (`ai-service/app/attachments/service.py:153`), so:

- The upload stays open for as long as OCR and embedding take, which is slow on a mid-range phone and a flaky network.
- If extraction or the provider call fails, there is no automatic retry — the student must upload again by hand.
- The `processing_jobs` table exists (`ai-service/app/attachments/models.py:110`) but no worker claims jobs, so there is no recovery, backoff, or progress tracking.
- The security requirement that raw uploads are purged after processing is not guaranteed to run reliably.

In short: a required feature (documents must be searchable and citable) depends on a fragile, manual, request-bound process.

### b. The trigger (the start)
The workflow starts automatically when the **last chunk of a file finishes uploading** — i.e. when `received_bytes == size_bytes` for an attachment. At that moment the system enqueues a processing job instead of doing the work inline.

(Secondary trigger, optional in the same loop: a **daily timer** that reclaims stale jobs and expires old in-progress uploads and one-time codes.)

### c. The goal (the end)
The attachment reaches a terminal, correct state **without any human action**:

- Status moves `queued → running → ready` (or `failed` after bounded retries), visible to the app.
- Text and OCR are extracted, the topic is classified, and chunks are stored in PostgreSQL with both a pgvector embedding and a full-text index, ready for hybrid retrieval and citations.
- Raw intermediate upload chunks are purged per the retention rule.
- Failures retry with backoff and, if they still fail, surface a clear status instead of silently breaking.

---

## II. Design the Workflow (the "How")

### a. Flowchart

```mermaid
flowchart TD
    A([Student uploads file]) --> B{Final chunk received?}
    B -- No --> A
    B -- Yes --> C[Validate size + MIME by header]
    C --> D[Enqueue ProcessingJob: status=queued]
    D --> E([Upload request returns immediately])
    E -. in-process worker loop .-> F{Claim a queued job<br/>FOR UPDATE SKIP LOCKED}
    F -- none --> F
    F -- claimed --> G[Mark running<br/>update heartbeat]
    G --> H[Extract text / OCR scanned pages<br/>AI Vision]
    H --> I[Classify document topic]
    I --> J[Chunk text ~500 tokens + overlap]
    J --> K[Generate embeddings<br/>AI embedding model]
    K --> L[Store chunks: pgvector + tsvector]
    L --> M[Purge raw upload chunks<br/>retention rule]
    M --> N[Mark job ready]
    H --> X{Error?}
    K --> X
    X -- yes, attempts left --> Y[Backoff, requeue]
    Y --> F
    X -- retries exhausted --> Z[Mark failed + error code]
    N --> P([App shows ready / citations])
    Z --> Q([App shows clear failure + retry option])
```

### b. Step detail

| # | Step | Where | Automation type |
|---|------|-------|-----------------|
| 1 | Trigger on final chunk | `attachments/service.py` | Rule |
| 2 | Validate header/MIME/size | existing service | Rule |
| 3 | Enqueue job; return fast | new enqueue call | Rule |
| 4 | Claim with `FOR UPDATE SKIP LOCKED` + heartbeat | new worker in `main.py` | Rule |
| 5 | Extract text / OCR pages | `documents/extractor.py` | AI (Vision) |
| 6 | Classify topic | `documents/classifier.py` | Rule (keywords) |
| 7 | Chunk + embed + index | `documents/retrieval.py` | AI (embeddings) |
| 8 | Purge raw chunks | `attachments/service.py` | Rule |
| 9 | Retry/backoff/fail | new worker | Rule |
| 10 | Notify app of status | existing status field | Rule |

The runner is a single in-process asyncio loop started at app startup (per ADR-0007), so there is no Redis, no Celery, and no new service.

---

## III. Final Review (the "So What")

### a. AI / Automation enhancement
The automation is mostly **rule-based orchestration** (trigger, queue, claim, retry, purge), but two steps are genuinely improved by AI:

| Step | Rule-based alternative | AI version | Why AI is better |
|------|------------------------|------------|------------------|
| OCR of scanned pages | Tesseract / fixed OCR engine, brittle on low-quality phone photos, poor on mixed English/Filipino/Bisaya | Vision model (`ocr_image`) | Reads messy, rotated, low-light scans and code-switched text far more reliably, so fewer re-uploads |
| Retrieval indexing | Keyword-only search (exact words only) | Embeddings + pgvector fused with full-text (hybrid RRF) | Understands meaning and synonyms, so a question matches the right page even when it uses different words — the core of a useful tutor |

Everything else (queue, retries, retention) is deterministic rules; mixing AI only where it adds judgment and keeping the rest rule-based is what makes the workflow both smart and predictable.

### b. Time / effort saved (estimate, not measured)
Assumptions: a student processes ~5–10 documents per week; manual handling (open file, screenshot/copy, run OCR, clean text, re-upload, wait for reprocessing, retry on failure) is roughly 10–15 minutes per document.

| Item | Before (manual) | After (automated) | Saved |
|------|-----------------|-------------------|-------|
| 5 documents/week | ~50–75 min | ~2–3 min (just upload) | ~45–70 min/week |
| 10 documents/week | ~100–150 min | ~5 min | ~95–145 min/week |
| Failed processing | manual re-upload each time | automatic retry, no user action | avoids repeat work + frustration |

**Bottom line: an estimated 1–2.5 hours per week** of user effort recovered for a typical load, plus the reliability win of never losing a document to a single failed provider call.

---

## Implementation (2026-12-10)

Shipped as [ADR-0013](decisions/ADR-0013-attachment-processing-worker.md) and `PRODUCT.md` feature #18:

- Backend: `ai-service/app/attachments/worker.py` starts an asyncio worker from the FastAPI lifespan; `upload_attachment_chunk` enqueues instead of processing inline; Alembic `0006_processing_job_worker` adds `locked_by`, `lease_expires_at`, `next_attempt_at`. Disable with `ATTACHMENT_WORKER_ENABLED=false`.
- Client: `MediaApiClient.uploadAttachment` polls `GET /attachments/{id}` until `ready`/`failed` before returning, so sending still waits for a processed document.
- Tests: `ai-service/tests/test_attachment_worker.py` (retry, permanent failure, stale-lease reclaim) and updated RAG/OCR flow tests; Android polling test in `MediaApiClientTest`.
- Behavior change: invalid or password-protected files now surface as a failed status shortly after upload instead of a synchronous `422` on the chunk request.
