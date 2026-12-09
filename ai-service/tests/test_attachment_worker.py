from datetime import timedelta
from uuid import uuid4

import pytest
from sqlalchemy import select

from app.attachments import worker
from app.attachments.models import Attachment, ProcessingJob
from app.core.database import async_session_maker
from app.core.errors import AppException
from app.models.all_models import User


def test_retry_classification_and_backoff():
    assert worker._is_retryable(AppException(503, "TEMPORARILY_UNAVAILABLE", "t", "d")) is True
    assert worker._is_retryable(AppException(429, "RATE_LIMIT_EXCEEDED", "t", "d")) is True
    assert worker._is_retryable(AppException(422, "UNSUPPORTED_TYPE", "t", "d")) is False
    assert worker._is_retryable(RuntimeError("boom")) is True
    assert worker._retry_delay(1).total_seconds() < worker._retry_delay(3).total_seconds()


async def _make_running_job(session, *, attempts: int = 1) -> tuple[ProcessingJob, Attachment]:
    user_id = f"wk_{uuid4().hex[:8]}"
    session.add(User(id=user_id, email=f"{user_id}@example.com"))
    await session.flush()
    attachment = Attachment(
        user_id=user_id,
        filename="doc.txt",
        mime_type="text/plain",
        size_bytes=10,
        status="parsing",
    )
    session.add(attachment)
    await session.flush()
    job = ProcessingJob(
        attachment_id=attachment.id,
        status="running",
        stage="parsing",
        attempts=attempts,
        locked_by=worker.WORKER_LOCK_ID,
        lease_expires_at=worker._now() + timedelta(seconds=worker.LEASE_SECONDS),
    )
    session.add(job)
    await session.commit()
    return job, attachment


@pytest.mark.asyncio
async def test_transient_failure_is_requeued(monkeypatch):
    monkeypatch.setattr(
        "app.attachments.worker.process_attachment",
        lambda session, attachment: _raise(AppException(503, "UPSTREAM", "t", "d")),
    )
    async with async_session_maker() as session:
        job, attachment = await _make_running_job(session, attempts=1)
        job_id, attachment_id = job.id, attachment.id
        await worker.execute_claimed_job(session, job, attachment)

    async with async_session_maker() as session:
        job = await session.scalar(select(ProcessingJob).where(ProcessingJob.id == job_id))
        attachment = await session.get(Attachment, attachment_id)
        assert job.status == "queued"
        assert job.next_attempt_at is not None
        assert job.locked_by is None
        assert attachment.status == "queued"


@pytest.mark.asyncio
async def test_permanent_failure_marks_failed(monkeypatch):
    monkeypatch.setattr(
        "app.attachments.worker.process_attachment",
        lambda session, attachment: _raise(AppException(422, "UNSUPPORTED_TYPE", "t", "d")),
    )
    async with async_session_maker() as session:
        job, attachment = await _make_running_job(session, attempts=1)
        job_id, attachment_id = job.id, attachment.id
        await worker.execute_claimed_job(session, job, attachment)

    async with async_session_maker() as session:
        job = await session.scalar(select(ProcessingJob).where(ProcessingJob.id == job_id))
        attachment = await session.get(Attachment, attachment_id)
        assert job.status == "failed"
        assert job.error_code == "UNSUPPORTED_TYPE"
        assert attachment.status == "failed"
        assert attachment.error_code == "UNSUPPORTED_TYPE"


@pytest.mark.asyncio
async def test_stale_lease_is_reclaimed():
    async with async_session_maker() as session:
        user_id = f"stale_{uuid4().hex[:8]}"
        session.add(User(id=user_id, email=f"{user_id}@example.com"))
        await session.flush()
        attachment = Attachment(
            user_id=user_id, filename="d.txt", mime_type="text/plain", size_bytes=1, status="parsing"
        )
        session.add(attachment)
        await session.flush()
        job = ProcessingJob(
            attachment_id=attachment.id,
            status="running",
            stage="parsing",
            attempts=1,
            locked_by=worker.WORKER_LOCK_ID,
            lease_expires_at=worker._now() - timedelta(seconds=5),
        )
        session.add(job)
        await session.commit()
        job_id = job.id

    async with async_session_maker() as session:
        reclaimed = await worker.reclaim_stale_jobs(session)
        assert reclaimed >= 1
        job = await session.scalar(select(ProcessingJob).where(ProcessingJob.id == job_id))
        assert job.status == "queued"
        assert job.locked_by is None


async def _raise(exc: Exception) -> None:
    raise exc
