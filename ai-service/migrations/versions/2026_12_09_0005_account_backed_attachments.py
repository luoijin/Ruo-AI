"""Retain originals for account-owned attachments and link them to chat messages.

Revision ID: 0005_account_backed_attachments
Revises: 0004_rag_ocr_audio
Create Date: 2026-12-09
"""

from collections.abc import Sequence

import sqlalchemy as sa
from alembic import op

revision: str = "0005_account_backed_attachments"
down_revision: str | None = "0004_rag_ocr_audio"
branch_labels: str | Sequence[str] | None = None
depends_on: str | Sequence[str] | None = None


def upgrade() -> None:
    op.add_column(
        "attachments",
        sa.Column("original_available", sa.Boolean(), nullable=False, server_default=sa.false()),
    )
    op.create_table(
        "message_attachments",
        sa.Column("attachment_id", sa.String(length=36), nullable=False),
        sa.Column("client_msg_id", sa.String(length=128), nullable=False),
        sa.Column("conversation_id", sa.String(length=36), nullable=False),
        sa.Column("created_at", sa.DateTime(), nullable=False),
        sa.ForeignKeyConstraint(["attachment_id"], ["attachments.id"], ondelete="CASCADE"),
        sa.ForeignKeyConstraint(["client_msg_id"], ["messages.client_msg_id"], ondelete="CASCADE"),
        sa.ForeignKeyConstraint(["conversation_id"], ["conversations.id"], ondelete="CASCADE"),
        sa.PrimaryKeyConstraint("attachment_id", "client_msg_id"),
    )
    op.create_index(
        "ix_message_attachments_conversation_id",
        "message_attachments",
        ["conversation_id"],
        unique=False,
    )


def downgrade() -> None:
    op.drop_index("ix_message_attachments_conversation_id", table_name="message_attachments")
    op.drop_table("message_attachments")
    op.drop_column("attachments", "original_available")
