import re
from dataclasses import dataclass

from sqlalchemy import delete, func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.attachments.models import DocumentChunk
from app.providers.base import ModelProvider

LONG_DOCUMENT_TOKEN_THRESHOLD = 12_000
CHUNK_TARGET_CHARS = 2_000  # ~500 tokens
CHUNK_OVERLAP_CHARS = 200  # ~50 tokens

_PAGE_MARKER_RE = re.compile(r"<!--\s*page:(\d+)\s*-->")
_HEADING_RE = re.compile(r"^#{1,4}\s+(.+)$", re.MULTILINE)


@dataclass
class ChunkSpec:
    chunk_index: int
    page_number: int
    heading: str | None
    content: str


@dataclass
class RetrievedChunk:
    attachment_id: str
    page_number: int
    heading: str | None
    content: str
    score: float


def chunk_markdown(full_markdown: str) -> list[ChunkSpec]:
    """Split extracted Markdown with <!-- page:N --> markers into ~500-token overlapping chunks."""
    matches = list(_PAGE_MARKER_RE.finditer(full_markdown))
    pages: list[tuple[int, str]] = []
    if not matches:
        pages.append((1, full_markdown.strip()))
    else:
        for idx, match in enumerate(matches):
            page_num = int(match.group(1))
            start = match.end()
            end = matches[idx + 1].start() if idx + 1 < len(matches) else len(full_markdown)
            body = full_markdown[start:end].strip()
            if body:
                pages.append((page_num, body))

    chunks: list[ChunkSpec] = []
    chunk_idx = 0
    for page_num, page_text in pages:
        heading_match = _HEADING_RE.search(page_text)
        heading = heading_match.group(1).strip()[:255] if heading_match else None

        pos = 0
        text_len = len(page_text)
        while pos < text_len:
            end = min(text_len, pos + CHUNK_TARGET_CHARS)
            snippet = page_text[pos:end].strip()
            if snippet:
                chunks.append(
                    ChunkSpec(
                        chunk_index=chunk_idx,
                        page_number=page_num,
                        heading=heading,
                        content=snippet,
                    )
                )
                chunk_idx += 1
            if end >= text_len:
                break
            pos = max(pos + 1, end - CHUNK_OVERLAP_CHARS)
    return chunks


async def index_document_chunks(
    session: AsyncSession,
    *,
    attachment_id: str,
    full_markdown: str,
    provider: ModelProvider,
) -> int:
    """Chunk, embed, and store document chunks with pgvector + tsvector in Postgres."""
    specs = chunk_markdown(full_markdown)
    await session.execute(delete(DocumentChunk).where(DocumentChunk.attachment_id == attachment_id))
    if not specs:
        return 0

    vectors = await provider.embed([spec.content for spec in specs])
    for spec, vector in zip(specs, vectors, strict=True):
        session.add(
            DocumentChunk(
                attachment_id=attachment_id,
                chunk_index=spec.chunk_index,
                page_number=spec.page_number,
                heading=spec.heading,
                content=spec.content,
                search_vector=func.to_tsvector("simple", spec.content),
                embedding=vector,
            )
        )
    return len(specs)


async def hybrid_search_chunks(
    session: AsyncSession,
    *,
    attachment_ids: list[str],
    query: str,
    provider: ModelProvider,
    top_k: int = 6,
) -> list[RetrievedChunk]:
    """Hybrid pgvector cosine similarity + PostgreSQL full-text search via Reciprocal Rank Fusion."""
    if not attachment_ids:
        return []

    query_vecs = await provider.embed([query])
    query_vec = query_vecs[0]

    vec_stmt = (
        select(
            DocumentChunk.id,
            DocumentChunk.attachment_id,
            DocumentChunk.page_number,
            DocumentChunk.heading,
            DocumentChunk.content,
        )
        .where(DocumentChunk.attachment_id.in_(attachment_ids))
        .order_by(DocumentChunk.embedding.cosine_distance(query_vec))
        .limit(top_k * 2)
    )
    vec_rows = (await session.execute(vec_stmt)).all()

    ts_query = func.plainto_tsquery("simple", query)
    kw_stmt = (
        select(
            DocumentChunk.id,
            DocumentChunk.attachment_id,
            DocumentChunk.page_number,
            DocumentChunk.heading,
            DocumentChunk.content,
        )
        .where(
            DocumentChunk.attachment_id.in_(attachment_ids),
            DocumentChunk.search_vector.op("@@")(ts_query),
        )
        .order_by(func.ts_rank_cd(DocumentChunk.search_vector, ts_query).desc())
        .limit(top_k * 2)
    )
    kw_rows = (await session.execute(kw_stmt)).all()

    rrf_k = 60.0
    scores: dict[str, float] = {}
    payloads: dict[str, tuple[str, int, str | None, str]] = {}

    for rank, row in enumerate(vec_rows, start=1):
        scores[row.id] = scores.get(row.id, 0.0) + 1.0 / (rrf_k + rank)
        payloads[row.id] = (row.attachment_id, row.page_number, row.heading, row.content)

    for rank, row in enumerate(kw_rows, start=1):
        scores[row.id] = scores.get(row.id, 0.0) + 1.0 / (rrf_k + rank)
        payloads[row.id] = (row.attachment_id, row.page_number, row.heading, row.content)

    ranked_ids = sorted(scores.keys(), key=lambda cid: scores[cid], reverse=True)[:top_k]
    return [
        RetrievedChunk(
            attachment_id=payloads[cid][0],
            page_number=payloads[cid][1],
            heading=payloads[cid][2],
            content=payloads[cid][3],
            score=scores[cid],
        )
        for cid in ranked_ids
    ]
