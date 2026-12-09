"""In-process Postgres-backed attachment-processing worker (ADR-0007 / ADR-0012).

A single asyncio task claims queued :class:`ProcessingJob` rows with
``FOR UPDATE SKIP LOCKED``, processes one attachment at a time, retries transient
failures with exponential backoff, reclaims jobs whose lease has gone stale, and
sweeps expired in-progress uploads. No Redis or extra service is required.
"""

import asyncio
from datetime import UTC, datetime, timedelta

from sqlalchemy import delete, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.attachments.models import Attachment, ProcessingJob, UploadChunk
from app.attachments.service import process_attachment
from app.core.config import settings
from app.core.database import async_session_maker
from app.core.errors import AppException
from app.core.logging import logger

MAX_ATTEMPTS = 3
LEASE_SECONDS = 120
IDLE_POLL_SECONDS = 1.0
RETRY_BASE_SECONDS = 5
RETRY_MAX_SECONDS = 300
SWEEP_INTERVAL_SECONDS = 300.0
WORKER_LOCK_ID = "attachment-worker"

_task: asyncio.Task | None = None


def _now() -> datetime:
    return datetime.now(UTC).replace(tzinfo=None)


def _error_code(exc: Exception) -> str:
    return exc.code if isinstance(exc, AppException) else "PROCESSING_ERROR"


def _is_retryable(exc: Exception) -> bool:
    # Validation/extraction errors (4xx) are permanent; provider rate limits and 5xx retry.
    if isinstance(exc, AppException):
        return exc.status_code == 429 or exc.status_code >= 500
    return True


def _retry_delay(attempts: int) -> timedelta:
    seconds = min(RETRY_MAX_SECONDS, RETRY_BASE_SECONDS * (2 ** max(0, attempts - 1)))
    return timedelta(seconds=seconds)


async def claim_next_job(session: AsyncSession) -> tuple[ProcessingJob, Attachment] | None:
    """Lock and lease the oldest claimable job, or return ``None`` if the queue is empty."""
    now = _now()
    job = await session.scalar(
        select(ProcessingJob)
        .where(
            ProcessingJob.status == "queued",
            (ProcessingJob.next_attempt_at.is_(None)) | (ProcessingJob.next_attempt_at <= now),
        )
        .order_by(ProcessingJob.created_at.asc())
        .with_for_update(skip_locked=True)
        .limit(1)
    )
    if job is None:
        return None

    attachment = await session.get(Attachment, job.attachment_id)
    if attachment is None:
        job.status = "failed"
        job.stage = "failed"
        job.error_code = "ATTACHMENT_NOT_FOUND"
        job.locked_by = None
        job.lease_expires_at = None
        await session.commit()
        return None

    job.status = "running"
    job.stage = "parsing"
    job.attempts += 1
    job.locked_by = WORKER_LOCK_ID
    job.heartbeat_at = now
    job.lease_expires_at = now + timedelta(seconds=LEASE_SECONDS)
    attachment.status = "parsing"
    await session.commit()
    return job, attachment


async def _mark_failed(session: AsyncSession, job: ProcessingJob, attachment: Attachment, code: str) -> None:
    await session.execute(delete(UploadChunk).where(UploadChunk.attachment_id == attachment.id))
    job.status = "failed"
    job.stage = "failed"
    job.error_code = code
    job.locked_by = None
    job.lease_expires_at = None
    job.next_attempt_at = None
    attachment.status = "failed"
    attachment.original_available = False
    attachment.error_code = code
    await session.commit()


async def execute_claimed_job(session: AsyncSession, job: ProcessingJob, attachment: Attachment) -> bool:
    """Run a claimed job; retry transient errors or mark the attachment failed."""
    job_id, attachment_id = job.id, attachment.id
    try:
        await process_attachment(session, attachment=attachment)
        return True
    except asyncio.CancelledError:
        raise
    except Exception as exc:
        await session.rollback()
        job = await session.get(ProcessingJob, job_id)
        attachment = await session.get(Attachment, attachment_id)
        if job is None or attachment is None:
            return False
        code = _error_code(exc)
        if _is_retryable(exc) and job.attempts < MAX_ATTEMPTS:
            job.status = "queued"
            job.stage = "queued"
            job.error_code = code
            job.locked_by = None
            job.lease_expires_at = None
            job.next_attempt_at = _now() + _retry_delay(job.attempts)
            attachment.status = "queued"
            attachment.error_code = code
            await session.commit()
            logger.warning(f"Attachment job {job_id} failed ({code}); retry scheduled.")
        else:
            await _mark_failed(session, job, attachment, code)
            logger.error(f"Attachment job {job_id} failed permanently ({code}).")
        return False


async def process_next_job_once() -> bool:
    """Claim and process a single queued job. Returns ``True`` when a job was handled."""
    async with async_session_maker() as session:
        claimed = await claim_next_job(session)
        if claimed is None:
            return False
        job, attachment = claimed
        return await execute_claimed_job(session, job, attachment)


async def reclaim_stale_jobs(session: AsyncSession) -> int:
    """Requeue or fail jobs whose lease expired (e.g. after a crash/restart)."""
    now = _now()
    stale = (
        (
            await session.execute(
                select(ProcessingJob).where(
                    ProcessingJob.status == "running",
                    ProcessingJob.lease_expires_at.is_not(None),
                    ProcessingJob.lease_expires_at < now,
                )
            )
        )
        .scalars()
        .all()
    )
    for job in stale:
        attachment = await session.get(Attachment, job.attachment_id)
        if job.attempts >= MAX_ATTEMPTS:
            if attachment is not None:
                await _mark_failed(session, job, attachment, job.error_code or "PROCESSING_ERROR")
        else:
            job.status = "queued"
            job.stage = "queued"
            job.locked_by = None
            job.lease_expires_at = None
            job.next_attempt_at = now
            if attachment is not None:
                attachment.status = "queued"
            await session.commit()
    return len(stale)


async def sweep_expired_uploads(session: AsyncSession) -> int:
    """Delete in-progress uploads that never completed before their TTL."""
    now = _now()
    expired = (
        (
            await session.execute(
                select(Attachment).where(
                    Attachment.status == "uploading",
                    Attachment.expires_at.is_not(None),
                    Attachment.expires_at < now,
                )
            )
        )
        .scalars()
        .all()
    )
    for attachment in expired:
        await session.delete(attachment)
    if expired:
        await session.commit()
    return len(expired)


async def _worker_loop() -> None:
    loop = asyncio.get_running_loop()
    last_sweep = 0.0
    while True:
        try:
            handled = await process_next_job_once()
            now = loop.time()
            if now - last_sweep >= SWEEP_INTERVAL_SECONDS:
                last_sweep = now
                async with async_session_maker() as session:
                    await reclaim_stale_jobs(session)
                    await sweep_expired_uploads(session)
            if not handled:
                await asyncio.sleep(IDLE_POLL_SECONDS)
        except asyncio.CancelledError:
            raise
        except Exception as exc:  # noqa: BLE001 - the loop must survive any error
            logger.exception(f"Attachment worker loop error: {exc}")
            await asyncio.sleep(IDLE_POLL_SECONDS)


def start_worker() -> asyncio.Task | None:
    global _task
    if not settings.ATTACHMENT_WORKER_ENABLED:
        return None
    if _task is not None and not _task.done():
        return _task
    _task = asyncio.create_task(_worker_loop(), name="attachment-worker")
    logger.info("Attachment background worker started.")
    return _task


async def stop_worker() -> None:
    global _task
    if _task is None:
        return
    _task.cancel()
    try:
        await _task
    except asyncio.CancelledError:
        pass
    _task = None
    logger.info("Attachment background worker stopped.")
