"""Add background-worker lease columns to processing_jobs.

Revision ID: 0006_processing_job_worker
Revises: 0005_account_backed_attachments
Create Date: 2026-12-10
"""

from collections.abc import Sequence

import sqlalchemy as sa
from alembic import op

revision: str = "0006_processing_job_worker"
down_revision: str | None = "0005_account_backed_attachments"
branch_labels: str | Sequence[str] | None = None
depends_on: str | Sequence[str] | None = None


def upgrade() -> None:
    op.add_column("processing_jobs", sa.Column("locked_by", sa.String(length=64), nullable=True))
    op.add_column("processing_jobs", sa.Column("lease_expires_at", sa.DateTime(), nullable=True))
    op.add_column("processing_jobs", sa.Column("next_attempt_at", sa.DateTime(), nullable=True))
    op.create_index("ix_processing_jobs_status", "processing_jobs", ["status"], unique=False)


def downgrade() -> None:
    op.drop_index("ix_processing_jobs_status", table_name="processing_jobs")
    op.drop_column("processing_jobs", "next_attempt_at")
    op.drop_column("processing_jobs", "lease_expires_at")
    op.drop_column("processing_jobs", "locked_by")
