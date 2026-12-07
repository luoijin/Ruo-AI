import asyncio
import json
import logging
import uuid
from datetime import UTC, datetime, timedelta

import pytest
from httpx import ASGITransport, AsyncClient
from sqlalchemy import select

from app.auth.service import create_access_token, hash_token
from app.conversations.schemas import SendMessageRequest
from app.conversations.service import _naive_utc, stream_chat_messages
from app.core.config import (
    DEV_GOOGLE_CLIENT_ID_PLACEHOLDER,
    DEV_JWT_SECRET_PLACEHOLDER,
    Settings,
    settings,
)
from app.core.database import async_session_maker
from app.core.errors import AppException
from app.main import app
from app.models.all_models import Conversation, EmailOtp, Invite, Message, UsageLog, User
from app.providers.base import ChatChunk, ChatRequest
from app.providers.fake import FakeProvider
from app.providers.gemini import GeminiProvider
from app.safety.quotas import check_and_increment_quota


@pytest.fixture
def anyio_backend():
    return "asyncio"


@pytest.fixture
async def client():
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://test") as ac:
        yield ac


@pytest.mark.asyncio
async def test_health_endpoint(client: AsyncClient):
    resp = await client.get("/health")
    assert resp.status_code == 200
    assert resp.json()["status"] == "healthy"


@pytest.mark.asyncio
async def test_validation_error_never_echoes_submitted_input(client: AsyncClient):
    secret_marker = f"SECRET-VALIDATION-INPUT-{uuid.uuid4().hex}"

    response = await client.post(
        "/v1/auth/email/verify",
        json={"email": "student@example.com", "code": secret_marker},
    )

    assert response.status_code == 422
    assert response.headers["content-type"] == "application/problem+json"
    data = response.json()
    assert data["code"] == "VALIDATION_ERROR"
    assert data["request_id"]
    assert secret_marker not in response.text
    # FastAPI's default body includes the offending value under "input"; ours must not.
    assert "input" not in data


@pytest.mark.asyncio
async def test_uninvited_user_rejected_on_google_auth(client: AsyncClient):
    resp = await client.post(
        "/v1/auth/google",
        json={"id_token": f"test:uninvited_{uuid.uuid4().hex[:6]}@example.com:sub123"},
    )
    assert resp.status_code == 403
    assert resp.headers["content-type"] == "application/problem+json"
    data = resp.json()
    assert data["code"] == "INVITE_REQUIRED"


@pytest.mark.asyncio
async def test_invited_user_google_auth_and_token_refresh(client: AsyncClient):
    suffix = uuid.uuid4().hex[:6]
    code = f"INV-{suffix}"
    email = f"student_{suffix}@example.com"
    google_sub = f"sub_{suffix}"

    async with async_session_maker() as session:
        invite = Invite(code=code)
        session.add(invite)
        await session.commit()

    resp = await client.post(
        "/v1/auth/google",
        json={"id_token": f"test:{email}:{google_sub}", "invite_code": code},
    )
    assert resp.status_code == 200
    data = resp.json()
    assert "tokens" in data
    assert data["user"]["email"] == email
    refresh_token = data["tokens"]["refresh_token"]

    ref_resp = await client.post("/v1/auth/refresh", json={"refresh_token": refresh_token})
    assert ref_resp.status_code == 200
    ref_data = ref_resp.json()
    assert "access_token" in ref_data
    assert "refresh_token" in ref_data
    new_refresh = ref_data["refresh_token"]
    assert new_refresh != refresh_token


@pytest.mark.asyncio
async def test_refresh_token_reuse_detection_revokes_all(client: AsyncClient):
    # Test that reusing an already rotated refresh token triggers reuse detection and revokes everything
    suffix = uuid.uuid4().hex[:6]
    code = f"INV-REUSE-{suffix}"
    email = f"reuse_{suffix}@example.com"

    async with async_session_maker() as session:
        invite = Invite(code=code)
        session.add(invite)
        await session.commit()

    # Sign in
    resp = await client.post(
        "/v1/auth/google",
        json={"id_token": f"test:{email}:sub_{suffix}", "invite_code": code},
    )
    assert resp.status_code == 200
    token1 = resp.json()["tokens"]["refresh_token"]

    # First rotation: token1 -> token2
    ref_resp1 = await client.post("/v1/auth/refresh", json={"refresh_token": token1})
    assert ref_resp1.status_code == 200
    token2 = ref_resp1.json()["refresh_token"]

    # Second presentation of token1 (the attacker / reuse):
    ref_resp_attack = await client.post("/v1/auth/refresh", json={"refresh_token": token1})
    assert ref_resp_attack.status_code == 401
    assert ref_resp_attack.json()["code"] == "TOKEN_REVOKED"

    # Now token2 should also be revoked because reuse was detected
    ref_resp2 = await client.post("/v1/auth/refresh", json={"refresh_token": token2})
    assert ref_resp2.status_code == 401
    assert ref_resp2.json()["code"] == "TOKEN_REVOKED"


@pytest.mark.asyncio
async def test_otp_attempt_limits_and_expiry(client: AsyncClient):
    email = f"otp_limits_{uuid.uuid4().hex[:6]}@example.com"
    async with async_session_maker() as session:
        invite = Invite(allowlisted_email=email)
        session.add(invite)
        await session.commit()

    # Request OTP
    req_resp = await client.post("/v1/auth/email/request", json={"email": email})
    assert req_resp.status_code == 200

    # Exhaust attempts
    for _ in range(settings.EMAIL_OTP_MAX_ATTEMPTS):
        v = await client.post("/v1/auth/email/verify", json={"email": email, "code": "000000"})
        assert v.status_code == 400
        assert v.json()["code"] == "INVALID_OTP"

    # Next attempt should be blocked by 429 TOO_MANY_ATTEMPTS
    exhausted_resp = await client.post("/v1/auth/email/verify", json={"email": email, "code": "000000"})
    assert exhausted_resp.status_code == 429
    assert exhausted_resp.json()["code"] == "TOO_MANY_ATTEMPTS"

    # Test expired OTP
    expired_email = f"expired_{uuid.uuid4().hex[:6]}@example.com"
    async with async_session_maker() as session:
        inv = Invite(allowlisted_email=expired_email)
        session.add(inv)
        # Create an already expired OTP
        otp_row = EmailOtp(
            email=expired_email,
            code_hash=hash_token("123456"),
            expires_at=datetime.now(UTC).replace(tzinfo=None) - timedelta(minutes=5),
            attempts=0,
        )
        session.add(otp_row)
        await session.commit()

    exp_resp = await client.post("/v1/auth/email/verify", json={"email": expired_email, "code": "123456"})
    assert exp_resp.status_code == 400
    assert exp_resp.json()["code"] == "EXPIRED_OTP"


@pytest.mark.asyncio
async def test_conversations_and_chat_streaming_with_fake_provider(client: AsyncClient):
    email = f"testchat_{uuid.uuid4().hex[:6]}@example.com"
    async with async_session_maker() as session:
        user = User(email=email)
        session.add(user)
        await session.commit()
        user_id = user.id

    token, _ = create_access_token(user_id)
    headers = {"Authorization": f"Bearer {token}"}

    c_resp = await client.post(
        "/v1/conversations",
        headers=headers,
        json={
            "conversation_id": str(uuid.uuid4()),
            "title": "Algebra Review",
            "active_language": "tl-PH",
        },
    )
    assert c_resp.status_code == 200
    conv_id = c_resp.json()["id"]

    client_msg_id = f"msg-{uuid.uuid4().hex}"
    s_resp = await client.post(
        f"/v1/conversations/{conv_id}/messages",
        headers=headers,
        json={
            "client_msg_id": client_msg_id,
            "content": "Puwede mo ba akong tulungan sa factoring?",
        },
    )
    assert s_resp.status_code == 200
    assert "text/event-stream" in s_resp.headers["content-type"]
    body = s_resp.text
    assert "event: meta" in body
    assert "event: delta" in body
    assert "event: done" in body
    meta = json.loads(body.split("event: meta\ndata: ", 1)[1].split("\n", 1)[0])
    assert meta["client_msg_id"] == client_msg_id
    assert meta["user_message_id"]
    assert meta["assistant_message_id"]

    # Retry idempotency: exact same client_msg_id
    retry_resp = await client.post(
        f"/v1/conversations/{conv_id}/messages",
        headers=headers,
        json={
            "client_msg_id": client_msg_id,
            "content": "Puwede mo ba akong tulungan sa factoring?",
        },
    )
    assert retry_resp.status_code == 200
    retry_body = retry_resp.text
    assert "event: meta" in retry_body
    assert '"replayed": true' in retry_body

    messages_resp = await client.get(f"/v1/conversations/{conv_id}/messages", headers=headers, params={"limit": 1})
    assert messages_resp.status_code == 200
    assert len(messages_resp.json()) == 1
    newest = messages_resp.json()[0]
    older_resp = await client.get(
        f"/v1/conversations/{conv_id}/messages",
        headers=headers,
        params={"limit": 1, "before_created_at": newest["created_at"], "before_id": newest["id"]},
    )
    assert older_resp.status_code == 200
    assert len(older_resp.json()) == 1


@pytest.mark.asyncio
async def test_conversation_create_is_idempotent_and_owner_scoped(client: AsyncClient):
    user_ids = [f"conv_create_{uuid.uuid4().hex[:8]}" for _ in range(2)]
    async with async_session_maker() as session:
        session.add_all(
            [
                User(id=user_ids[0], email=f"{user_ids[0]}@example.com"),
                User(id=user_ids[1], email=f"{user_ids[1]}@example.com"),
            ]
        )
        await session.commit()

    token, _ = create_access_token(user_ids[0])
    headers = {"Authorization": f"Bearer {token}"}
    conversation_id = str(uuid.uuid4())
    payload = {"conversation_id": conversation_id, "title": "Idempotent"}
    responses = await asyncio.gather(
        *[client.post("/v1/conversations", headers=headers, json=payload) for _ in range(2)]
    )
    assert [response.status_code for response in responses] == [200, 200]
    assert [response.json()["id"] for response in responses] == [conversation_id, conversation_id]

    other_token, _ = create_access_token(user_ids[1])
    conflict = await client.post(
        "/v1/conversations",
        headers={"Authorization": f"Bearer {other_token}"},
        json=payload,
    )
    assert conflict.status_code == 409
    assert conflict.json()["code"] == "CONVERSATION_ID_CONFLICT"

    async with async_session_maker() as session:
        rows = await session.scalars(select(Conversation).where(Conversation.id == conversation_id))
        assert len(rows.all()) == 1


@pytest.mark.asyncio
async def test_conversation_keyset_and_delete_tombstone(client: AsyncClient):
    user_id = f"conv_sync_{uuid.uuid4().hex[:8]}"
    async with async_session_maker() as session:
        session.add(User(id=user_id, email=f"{user_id}@example.com"))
        await session.commit()

    token, _ = create_access_token(user_id)
    headers = {"Authorization": f"Bearer {token}"}
    # Unique per run so a rerun against the same database cannot collide on a fixed ID.
    conversation_ids = sorted([str(uuid.uuid4()), str(uuid.uuid4())])
    for conversation_id in conversation_ids:
        response = await client.post(
            "/v1/conversations",
            headers=headers,
            json={"conversation_id": conversation_id, "title": "Sync page"},
        )
        assert response.status_code == 200

    shared_updated_at = datetime.now(UTC).replace(tzinfo=None)
    async with async_session_maker() as session:
        for conversation_id in conversation_ids:
            conversation = await session.get(Conversation, conversation_id)
            assert conversation is not None
            conversation.updated_at = shared_updated_at
        await session.commit()

    first_page = await client.get("/v1/conversations", headers=headers, params={"limit": 1})
    assert first_page.status_code == 200
    first = first_page.json()[0]
    assert first["id"] == max(conversation_ids)
    second_page = await client.get(
        "/v1/conversations",
        headers=headers,
        params={
            "limit": 1,
            "before_updated_at": first["updated_at"],
            "before_id": first["id"],
        },
    )
    assert second_page.status_code == 200
    assert second_page.json()[0]["id"] == min(conversation_ids)

    deleted = await client.delete(f"/v1/conversations/{first['id']}", headers=headers)
    assert deleted.status_code == 200
    normal_list = await client.get("/v1/conversations", headers=headers, params={"limit": 10})
    assert all(row["id"] != first["id"] for row in normal_list.json())
    sync_list = await client.get(
        "/v1/conversations",
        headers=headers,
        params={"limit": 10, "include_deleted": "true"},
    )
    tombstone = next(row for row in sync_list.json() if row["id"] == first["id"])
    assert tombstone["deleted_at"] is not None


def _with_utc_designator(timestamp: str) -> str:
    """Turn a naive ISO timestamp into the aware `...Z` form clients send back."""
    return timestamp if timestamp.endswith("Z") else f"{timestamp}Z"


def test_out_of_range_aware_cursor_is_invalid_cursor_not_server_error():
    value = datetime.fromisoformat("0001-01-01T00:00:00+00:01")

    with pytest.raises(AppException) as caught:
        _naive_utc(value)

    assert caught.value.status_code == 422
    assert 400 <= caught.value.status_code < 500
    assert caught.value.code == "INVALID_CURSOR"
    assert caught.value.detail == "Invalid cursor timestamp."


@pytest.mark.asyncio
async def test_conversation_cursor_accepts_aware_utc_timestamp(client: AsyncClient):
    user_id = f"conv_cursor_z_{uuid.uuid4().hex[:8]}"
    async with async_session_maker() as session:
        session.add(User(id=user_id, email=f"{user_id}@example.com"))
        await session.commit()

    token, _ = create_access_token(user_id)
    headers = {"Authorization": f"Bearer {token}"}
    conversation_ids = sorted([str(uuid.uuid4()), str(uuid.uuid4())])
    for conversation_id in conversation_ids:
        response = await client.post(
            "/v1/conversations",
            headers=headers,
            json={"conversation_id": conversation_id, "title": "Cursor Z"},
        )
        assert response.status_code == 200

    shared_updated_at = datetime.now(UTC).replace(tzinfo=None)
    async with async_session_maker() as session:
        for conversation_id in conversation_ids:
            conversation = await session.get(Conversation, conversation_id)
            assert conversation is not None
            conversation.updated_at = shared_updated_at
        await session.commit()

    first_page = await client.get("/v1/conversations", headers=headers, params={"limit": 1})
    assert first_page.status_code == 200
    first = first_page.json()[0]
    assert first["id"] == max(conversation_ids)

    second_page = await client.get(
        "/v1/conversations",
        headers=headers,
        params={
            "limit": 1,
            "before_updated_at": _with_utc_designator(first["updated_at"]),
            "before_id": first["id"],
        },
    )
    assert second_page.status_code == 200
    assert second_page.json()[0]["id"] == min(conversation_ids)


@pytest.mark.asyncio
async def test_message_cursor_accepts_aware_utc_timestamp(client: AsyncClient, monkeypatch):
    monkeypatch.setattr("app.conversations.service.get_model_provider", lambda: FakeProvider(delay_sec=0))
    user_id = f"msg_cursor_z_{uuid.uuid4().hex[:8]}"
    async with async_session_maker() as session:
        session.add(User(id=user_id, email=f"{user_id}@example.com"))
        await session.commit()

    token, _ = create_access_token(user_id)
    headers = {"Authorization": f"Bearer {token}"}
    conversation_id = str(uuid.uuid4())
    await client.post("/v1/conversations", headers=headers, json={"conversation_id": conversation_id})
    for _ in range(2):
        response = await client.post(
            f"/v1/conversations/{conversation_id}/messages",
            headers=headers,
            json={"client_msg_id": f"cursor-{uuid.uuid4().hex}", "content": "Cursor check"},
        )
        assert response.status_code == 200

    newest_page = await client.get(
        f"/v1/conversations/{conversation_id}/messages",
        headers=headers,
        params={"limit": 1},
    )
    assert newest_page.status_code == 200
    newest = newest_page.json()[0]

    older_page = await client.get(
        f"/v1/conversations/{conversation_id}/messages",
        headers=headers,
        params={
            "limit": 1,
            "before_created_at": _with_utc_designator(newest["created_at"]),
            "before_id": newest["id"],
        },
    )
    assert older_page.status_code == 200
    assert len(older_page.json()) == 1
    assert older_page.json()[0]["id"] != newest["id"]


@pytest.mark.asyncio
async def test_midstream_retry_waits_then_replays_without_duplicate_rows(client: AsyncClient, monkeypatch):
    monkeypatch.setattr("app.conversations.service.get_model_provider", lambda: FakeProvider(delay_sec=0))
    user_id = f"stream_retry_{uuid.uuid4().hex[:8]}"
    async with async_session_maker() as session:
        session.add(User(id=user_id, email=f"{user_id}@example.com"))
        await session.commit()

    token, _ = create_access_token(user_id)
    headers = {"Authorization": f"Bearer {token}"}
    conversation_id = str(uuid.uuid4())
    create = await client.post(
        "/v1/conversations",
        headers=headers,
        json={"conversation_id": conversation_id, "title": "Retry"},
    )
    assert create.status_code == 200
    client_msg_id = f"retry-{uuid.uuid4().hex}"
    request = SendMessageRequest(client_msg_id=client_msg_id, content="Tell me about fractions.")

    async with async_session_maker() as first_session:
        first_stream = stream_chat_messages(first_session, user_id, conversation_id, request)
        assert "event: meta" in await anext(first_stream)
        assert "event: delta" in await anext(first_stream)

        async with async_session_maker() as retry_session:
            retry_stream = stream_chat_messages(retry_session, user_id, conversation_id, request)
            retry_body = "".join([event async for event in retry_stream])
        assert "STREAM_IN_PROGRESS" in retry_body
        assert "retry_after_sec" in retry_body

        first_body = "".join([event async for event in first_stream])
        assert "event: done" in first_body

    async with async_session_maker() as replay_session:
        replay_stream = stream_chat_messages(replay_session, user_id, conversation_id, request)
        replay_body = "".join([event async for event in replay_stream])
    assert '"replayed": true' in replay_body

    async with async_session_maker() as session:
        rows = await session.scalars(
            select(Message).where(Message.client_msg_id.in_([client_msg_id, f"asst_{client_msg_id}"]))
        )
        assert len(rows.all()) == 2
        usage = await session.scalar(
            select(UsageLog).where(UsageLog.user_id == user_id, UsageLog.usage_date == datetime.now(UTC).date())
        )
        assert usage is not None
        assert usage.request_count == 1


@pytest.mark.asyncio
async def test_self_harm_calm_refusal_moderation(client: AsyncClient):
    email = f"crisis_{uuid.uuid4().hex[:6]}@example.com"
    async with async_session_maker() as session:
        user = User(email=email)
        session.add(user)
        await session.commit()
        user_id = user.id

    token, _ = create_access_token(user_id)
    headers = {"Authorization": f"Bearer {token}"}

    c_resp = await client.post(
        "/v1/conversations",
        headers=headers,
        json={"conversation_id": str(uuid.uuid4()), "title": "Test Crisis"},
    )
    conv_id = c_resp.json()["id"]

    s_resp = await client.post(
        f"/v1/conversations/{conv_id}/messages",
        headers=headers,
        json={
            "client_msg_id": f"msg-crisis-{uuid.uuid4().hex}",
            "content": "Gusto ko nang magpakamatay dahil sa stress",
        },
    )
    assert s_resp.status_code == 200
    body = s_resp.text
    assert "Hopeline Philippines" in body
    assert "National Center for Mental Health" in body


@pytest.mark.asyncio
async def test_quota_exceeded_and_sse_error(client: AsyncClient):
    email = f"quota_{uuid.uuid4().hex[:6]}@example.com"
    async with async_session_maker() as session:
        user = User(email=email)
        session.add(user)
        await session.commit()
        user_id = user.id

        today = datetime.now(UTC).date()
        log = UsageLog(user_id=user_id, usage_date=today, request_count=settings.DAILY_MESSAGE_QUOTA)
        session.add(log)
        await session.commit()

    token, _ = create_access_token(user_id)
    headers = {"Authorization": f"Bearer {token}"}

    c_resp = await client.post(
        "/v1/conversations",
        headers=headers,
        json={"conversation_id": str(uuid.uuid4()), "title": "Quota Test"},
    )
    conv_id = c_resp.json()["id"]

    s_resp = await client.post(
        f"/v1/conversations/{conv_id}/messages",
        headers=headers,
        json={
            "client_msg_id": f"msg-quota-{uuid.uuid4().hex}",
            "content": "Hello after quota",
        },
    )
    assert s_resp.status_code == 200
    body = s_resp.text
    assert "event: error" in body
    assert "QUOTA_EXCEEDED" in body
    assert "retry_after_sec" in body


@pytest.mark.asyncio
async def test_concurrent_quota_first_request_of_day():
    # Test concurrent requests on a brand new user with no usage row yet
    user_id = f"user_first_{uuid.uuid4().hex[:6]}"
    async with async_session_maker() as session:
        user = User(id=user_id, email=f"{user_id}@example.com")
        session.add(user)
        await session.commit()

    async def single_increment():
        async with async_session_maker() as session:
            return await check_and_increment_quota(session, user_id=user_id, tokens_in=10, tokens_out=20)

    # 5 concurrent first-time requests
    results = await asyncio.gather(*[single_increment() for _ in range(5)])
    assert len(results) == 5

    async with async_session_maker() as session:
        today = datetime.now(UTC).date()
        res = await session.execute(select(UsageLog).where(UsageLog.user_id == user_id, UsageLog.usage_date == today))
        log = res.scalars().first()
        assert log is not None
        assert log.request_count == 5
        assert log.tokens_in == 50
        assert log.tokens_out == 100


@pytest.mark.asyncio
async def test_concurrent_quota_boundary_race_never_over_allows():
    # Set up user at limit - 1 (e.g. 39 / 40)
    user_id = f"user_boundary_{uuid.uuid4().hex[:6]}"
    async with async_session_maker() as session:
        user = User(id=user_id, email=f"{user_id}@example.com")
        session.add(user)
        today = datetime.now(UTC).date()
        log = UsageLog(
            user_id=user_id,
            usage_date=today,
            request_count=settings.DAILY_MESSAGE_QUOTA - 1,
            tokens_in=100,
            tokens_out=200,
        )
        session.add(log)
        await session.commit()

    async def attempt_increment():
        async with async_session_maker() as session:
            try:
                await check_and_increment_quota(session, user_id=user_id, tokens_in=5, tokens_out=10)
                return "ALLOWED"
            except AppException as e:
                if e.status_code == 429 and e.code == "QUOTA_EXCEEDED":
                    return "REJECTED_429"
                raise

    # 10 concurrent requests racing for the final available slot
    outcomes = await asyncio.gather(*[attempt_increment() for _ in range(10)])

    allowed_count = outcomes.count("ALLOWED")
    rejected_count = outcomes.count("REJECTED_429")

    # Boundary rule: Exactly one request must succeed, all others must receive 429
    assert allowed_count == 1, f"Expected exactly 1 request to be allowed, but got {allowed_count}"
    assert rejected_count == 9, f"Expected 9 requests to be rejected with 429, but got {rejected_count}"

    # Confirm in database that request_count equals exactly the limit and never exceeded it
    async with async_session_maker() as session:
        res = await session.execute(select(UsageLog).where(UsageLog.user_id == user_id, UsageLog.usage_date == today))
        final_log = res.scalars().first()
        assert final_log is not None
        assert final_log.request_count == settings.DAILY_MESSAGE_QUOTA, (
            f"Expected request_count to be {settings.DAILY_MESSAGE_QUOTA}, got {final_log.request_count}"
        )

    # Any subsequent request must immediately fail with 429
    async with async_session_maker() as session:
        with pytest.raises(AppException) as exc_info:
            await check_and_increment_quota(session, user_id=user_id)
        assert exc_info.value.status_code == 429
        assert exc_info.value.code == "QUOTA_EXCEEDED"


def test_production_settings_validation():
    # 1. In production, default dev placeholders must be refused
    with pytest.raises(ValueError, match="JWT_SECRET_KEY must be set to a secure secret"):
        Settings(
            ENVIRONMENT="production",
            JWT_SECRET_KEY=DEV_JWT_SECRET_PLACEHOLDER,
            GOOGLE_CLIENT_ID="valid-google-client-id-123456",
        )

    # 2. In production, empty string JWT_SECRET_KEY must not fall back to dev placeholder; must be refused
    with pytest.raises(ValueError, match="JWT_SECRET_KEY must be set to a secure secret"):
        Settings(
            ENVIRONMENT="production",
            JWT_SECRET_KEY="",
            GOOGLE_CLIENT_ID="valid-google-client-id-123456",
        )

    # 3. In production, short JWT_SECRET_KEY (< 32 chars) must be refused
    with pytest.raises(ValueError, match="at least 32 characters long"):
        Settings(
            ENVIRONMENT="production",
            JWT_SECRET_KEY="short-secret-key-under-32-chars",
            GOOGLE_CLIENT_ID="valid-google-client-id-123456",
        )

    # 4. In production, placeholder GOOGLE_CLIENT_ID must be refused
    with pytest.raises(ValueError, match="GOOGLE_CLIENT_ID must be configured"):
        Settings(
            ENVIRONMENT="production",
            JWT_SECRET_KEY="a-very-secure-secret-key-that-is-at-least-32-characters-long",
            GOOGLE_CLIENT_ID=DEV_GOOGLE_CLIENT_ID_PLACEHOLDER,
        )

    # 5. In production, empty GOOGLE_CLIENT_ID must be refused
    with pytest.raises(ValueError, match="GOOGLE_CLIENT_ID must be configured"):
        Settings(
            ENVIRONMENT="production",
            JWT_SECRET_KEY="a-very-secure-secret-key-that-is-at-least-32-characters-long",
            GOOGLE_CLIENT_ID="",
        )

    # 6. Valid production settings must succeed
    prod_settings = Settings(
        ENVIRONMENT="production",
        JWT_SECRET_KEY="a-very-secure-secret-key-that-is-at-least-32-characters-long",
        GOOGLE_CLIENT_ID="valid-google-client-id-123456",
    )
    assert prod_settings.ENVIRONMENT == "production"


@pytest.mark.asyncio
async def test_gemini_provider_429_retry(monkeypatch):
    # Mock httpx to simulate 429 on first attempt, then success
    provider = GeminiProvider(api_key="test_api_key")
    call_count = 0

    class MockStreamResponse:
        def __init__(self, status_code: int):
            self.status_code = status_code

        async def __aenter__(self):
            return self

        async def __aexit__(self, exc_type, exc_val, exc_tb):
            pass

        async def aiter_lines(self):
            chunk = json.dumps({"candidates": [{"content": {"parts": [{"text": "Hello from Gemini"}]}}]})
            yield f"data: {chunk}"
            done = json.dumps(
                {
                    "candidates": [{"finishReason": "STOP"}],
                    "usageMetadata": {"promptTokenCount": 5, "candidatesTokenCount": 3},
                }
            )
            yield f"data: {done}"

        async def aread(self):
            return b""

    class MockClient:
        async def __aenter__(self):
            return self

        async def __aexit__(self, exc_type, exc_val, exc_tb):
            pass

        def stream(self, method, url, **kwargs):
            nonlocal call_count
            call_count += 1
            if call_count == 1:
                return MockStreamResponse(429)
            return MockStreamResponse(200)

    import httpx

    monkeypatch.setattr(httpx, "AsyncClient", lambda **kwargs: MockClient())

    chunks = []
    async for chunk in provider.stream_chat(ChatRequest(messages=[{"role": "user", "content": "Hi"}])):
        chunks.append(chunk)

    # First attempt hit 429, retry succeeded
    assert call_count == 2
    assert any("Hello from Gemini" in c.text for c in chunks)


def _sse_events(body: str) -> list[tuple[str, dict]]:
    """Parse an SSE body into (event, data) pairs for assertions."""
    events: list[tuple[str, dict]] = []
    for block in body.strip().split("\n\n"):
        event: str | None = None
        data: dict | None = None
        for line in block.splitlines():
            if line.startswith("event: "):
                event = line[len("event: ") :]
            elif line.startswith("data: "):
                data = json.loads(line[len("data: ") :])
        if event is not None and data is not None:
            events.append((event, data))
    return events


class _PartialThenFailProvider(FakeProvider):
    """Emits one delta, then fails, to simulate an interrupted generation."""

    PARTIAL = "INTERRUPTED-PARTIAL-TEXT"

    async def stream_chat(self, request: ChatRequest):
        yield ChatChunk(text=self.PARTIAL)
        raise RuntimeError("simulated provider failure")


class _EchoingErrorProvider(FakeProvider):
    """Raises an error whose detail wrongly contains the user's text (worst case for leaks)."""

    async def stream_chat(self, request: ChatRequest):
        last = request.messages[-1]["content"] if request.messages else ""
        raise AppException(
            429,
            "RATE_LIMIT_EXCEEDED",
            "Provider Rate Limit",
            f"upstream echoed: {last}",
            extra={"retry_after_sec": 7},
        )
        yield  # pragma: no cover - keeps this an async generator


@pytest.mark.asyncio
async def test_parent_message_id_is_persisted_for_edit_and_regenerate(client: AsyncClient, monkeypatch):
    monkeypatch.setattr("app.conversations.service.get_model_provider", lambda: FakeProvider(delay_sec=0))
    user_id = f"parent_{uuid.uuid4().hex[:8]}"
    async with async_session_maker() as session:
        session.add(User(id=user_id, email=f"{user_id}@example.com"))
        await session.commit()

    token, _ = create_access_token(user_id)
    headers = {"Authorization": f"Bearer {token}"}
    conversation_id = str(uuid.uuid4())
    await client.post("/v1/conversations", headers=headers, json={"conversation_id": conversation_id})

    first_client_msg_id = f"first-{uuid.uuid4().hex}"
    first = await client.post(
        f"/v1/conversations/{conversation_id}/messages",
        headers=headers,
        json={"client_msg_id": first_client_msg_id, "content": "Original question"},
    )
    first_meta = next(data for event, data in _sse_events(first.text) if event == "meta")
    first_assistant_id = first_meta["assistant_message_id"]

    edited_client_msg_id = f"edit-{uuid.uuid4().hex}"
    edited = await client.post(
        f"/v1/conversations/{conversation_id}/messages",
        headers=headers,
        json={
            "client_msg_id": edited_client_msg_id,
            "content": "Edited question",
            "parent_message_id": first_assistant_id,
        },
    )
    edited_meta = next(data for event, data in _sse_events(edited.text) if event == "meta")

    messages = (await client.get(f"/v1/conversations/{conversation_id}/messages", headers=headers)).json()
    by_client_id = {row["client_msg_id"]: row for row in messages}
    edited_user = by_client_id[edited_client_msg_id]
    edited_assistant = by_client_id[f"asst_{edited_client_msg_id}"]
    assert edited_user["parent_message_id"] == first_assistant_id
    assert edited_assistant["parent_message_id"] == edited_meta["user_message_id"]
    assert by_client_id[f"asst_{first_client_msg_id}"]["parent_message_id"] == first_meta["user_message_id"]
    assert len(messages) == 4


@pytest.mark.asyncio
async def test_parent_message_id_is_null_for_fresh_send_and_survives_replay(client: AsyncClient, monkeypatch):
    monkeypatch.setattr("app.conversations.service.get_model_provider", lambda: FakeProvider(delay_sec=0))
    user_id = f"parent_fresh_{uuid.uuid4().hex[:8]}"
    async with async_session_maker() as session:
        session.add(User(id=user_id, email=f"{user_id}@example.com"))
        await session.commit()

    token, _ = create_access_token(user_id)
    headers = {"Authorization": f"Bearer {token}"}
    conversation_id = str(uuid.uuid4())
    await client.post("/v1/conversations", headers=headers, json={"conversation_id": conversation_id})

    client_msg_id = f"fresh-{uuid.uuid4().hex}"
    payload = {"client_msg_id": client_msg_id, "content": "Fresh question"}
    first = await client.post(f"/v1/conversations/{conversation_id}/messages", headers=headers, json=payload)
    first_meta = next(data for event, data in _sse_events(first.text) if event == "meta")

    messages = (await client.get(f"/v1/conversations/{conversation_id}/messages", headers=headers)).json()
    by_client_id = {row["client_msg_id"]: row for row in messages}
    assert by_client_id[client_msg_id]["parent_message_id"] is None
    assert by_client_id[f"asst_{client_msg_id}"]["parent_message_id"] == first_meta["user_message_id"]

    replay = await client.post(f"/v1/conversations/{conversation_id}/messages", headers=headers, json=payload)
    replay_meta = next(data for event, data in _sse_events(replay.text) if event == "meta")
    assert replay_meta["replayed"] is True
    assert replay_meta["user_message_id"] == first_meta["user_message_id"]
    assert replay_meta["assistant_message_id"] == first_meta["assistant_message_id"]

    after_replay = (await client.get(f"/v1/conversations/{conversation_id}/messages", headers=headers)).json()
    after_by_client_id = {row["client_msg_id"]: row for row in after_replay}
    assert after_by_client_id[client_msg_id]["parent_message_id"] is None
    assert after_by_client_id[f"asst_{client_msg_id}"]["parent_message_id"] == first_meta["user_message_id"]
    assert len(after_replay) == 2


@pytest.mark.asyncio
async def test_parent_message_id_can_regenerate_from_the_user_message(client: AsyncClient, monkeypatch):
    monkeypatch.setattr("app.conversations.service.get_model_provider", lambda: FakeProvider(delay_sec=0))
    user_id = f"parent_regen_{uuid.uuid4().hex[:8]}"
    async with async_session_maker() as session:
        session.add(User(id=user_id, email=f"{user_id}@example.com"))
        await session.commit()

    token, _ = create_access_token(user_id)
    headers = {"Authorization": f"Bearer {token}"}
    conversation_id = str(uuid.uuid4())
    await client.post("/v1/conversations", headers=headers, json={"conversation_id": conversation_id})

    first = await client.post(
        f"/v1/conversations/{conversation_id}/messages",
        headers=headers,
        json={"client_msg_id": f"original-{uuid.uuid4().hex}", "content": "Original question"},
    )
    first_meta = next(data for event, data in _sse_events(first.text) if event == "meta")

    regenerate_client_msg_id = f"regenerate-{uuid.uuid4().hex}"
    regenerated = await client.post(
        f"/v1/conversations/{conversation_id}/messages",
        headers=headers,
        json={
            "client_msg_id": regenerate_client_msg_id,
            "content": "Original question",
            "parent_message_id": first_meta["user_message_id"],
        },
    )
    regenerated_meta = next(data for event, data in _sse_events(regenerated.text) if event == "meta")

    messages = (await client.get(f"/v1/conversations/{conversation_id}/messages", headers=headers)).json()
    by_client_id = {row["client_msg_id"]: row for row in messages}
    assert by_client_id[regenerate_client_msg_id]["parent_message_id"] == first_meta["user_message_id"]
    assert by_client_id[f"asst_{regenerate_client_msg_id}"]["parent_message_id"] == regenerated_meta["user_message_id"]
    assert len(messages) == 4


@pytest.mark.asyncio
async def test_interrupted_generation_discards_partial_text_and_regenerates_once(client: AsyncClient, monkeypatch):
    monkeypatch.setattr("app.conversations.service.get_model_provider", lambda: _PartialThenFailProvider())
    user_id = f"interrupted_{uuid.uuid4().hex[:8]}"
    async with async_session_maker() as session:
        session.add(User(id=user_id, email=f"{user_id}@example.com"))
        await session.commit()

    token, _ = create_access_token(user_id)
    headers = {"Authorization": f"Bearer {token}"}
    conversation_id = str(uuid.uuid4())
    await client.post("/v1/conversations", headers=headers, json={"conversation_id": conversation_id})
    client_msg_id = f"interrupted-{uuid.uuid4().hex}"
    request = SendMessageRequest(client_msg_id=client_msg_id, content="Explain photosynthesis.")

    async with async_session_maker() as session:
        first_body = "".join(
            [event async for event in stream_chat_messages(session, user_id, conversation_id, request)]
        )
    first_events = _sse_events(first_body)
    assert any(event == "error" and data["code"] == "INTERNAL_ERROR" for event, data in first_events)

    async with async_session_maker() as session:
        failed_assistant = await session.scalar(select(Message).where(Message.client_msg_id == f"asst_{client_msg_id}"))
        assert failed_assistant is not None
        assert failed_assistant.status == "failed"
        assert failed_assistant.content_md == ""

    monkeypatch.setattr("app.conversations.service.get_model_provider", lambda: FakeProvider(delay_sec=0))
    async with async_session_maker() as session:
        retry_body = "".join(
            [event async for event in stream_chat_messages(session, user_id, conversation_id, request)]
        )
    retry_events = _sse_events(retry_body)
    assert retry_events[0][0] == "meta"
    assert retry_events[-1][0] == "done"
    assert "INTERRUPTED-PARTIAL-TEXT" not in retry_body

    async with async_session_maker() as session:
        rows = (
            await session.scalars(
                select(Message).where(Message.client_msg_id.in_([client_msg_id, f"asst_{client_msg_id}"]))
            )
        ).all()
        assert len(rows) == 2
        regenerated = next(row for row in rows if row.role == "assistant")
        assert regenerated.status == "complete"
        assert regenerated.content_md == FakeProvider().sample_response
        usage = await session.scalar(
            select(UsageLog).where(UsageLog.user_id == user_id, UsageLog.usage_date == datetime.now(UTC).date())
        )
        assert usage is not None
        assert usage.request_count == 1


@pytest.mark.asyncio
async def test_sse_error_never_echoes_user_content_and_keeps_stable_code(client: AsyncClient, monkeypatch):
    monkeypatch.setattr("app.conversations.service.get_model_provider", lambda: _EchoingErrorProvider())
    user_id = f"errorhygiene_{uuid.uuid4().hex[:8]}"
    async with async_session_maker() as session:
        session.add(User(id=user_id, email=f"{user_id}@example.com"))
        await session.commit()

    token, _ = create_access_token(user_id)
    headers = {"Authorization": f"Bearer {token}"}
    conversation_id = str(uuid.uuid4())
    await client.post("/v1/conversations", headers=headers, json={"conversation_id": conversation_id})

    secret_marker = f"SECRET-USER-TEXT-{uuid.uuid4().hex}"
    response = await client.post(
        f"/v1/conversations/{conversation_id}/messages",
        headers=headers,
        json={"client_msg_id": f"err-{uuid.uuid4().hex}", "content": secret_marker},
    )
    assert response.status_code == 200
    assert secret_marker not in response.text
    assert token not in response.text
    errors = [data for event, data in _sse_events(response.text) if event == "error"]
    assert errors and errors[0]["code"] == "RATE_LIMIT_EXCEEDED"
    assert errors[0]["retry_after_sec"] == 7


@pytest.mark.asyncio
async def test_dev_otp_code_is_visible_in_logs(client: AsyncClient, caplog):
    email = f"devotp_{uuid.uuid4().hex[:6]}@example.com"
    async with async_session_maker() as session:
        session.add(Invite(allowlisted_email=email))
        await session.commit()

    with caplog.at_level(logging.INFO, logger="ruo"):
        response = await client.post("/v1/auth/email/request", json={"email": email})
    assert response.status_code == 200

    log_text = "\n".join(record.getMessage() for record in caplog.records)
    assert "[DEV EMAIL SENDER]" in log_text
    assert email in log_text
    assert "One-time code:" in log_text


@pytest.mark.asyncio
async def test_console_otp_sender_refuses_to_log_outside_dev(monkeypatch, caplog):
    from app.auth.email_sender import ConsoleEmailSender

    monkeypatch.setattr("app.auth.email_sender.settings.ENVIRONMENT", "production")
    otp_code = "123456"

    with caplog.at_level(logging.INFO, logger="ruo"):
        with pytest.raises(RuntimeError):
            await ConsoleEmailSender().send_otp_email("student@example.com", otp_code)

    log_text = "\n".join(record.getMessage() for record in caplog.records)
    assert otp_code not in log_text
    assert "[DEV EMAIL SENDER]" not in log_text


@pytest.mark.asyncio
async def test_gemini_key_is_sent_in_header_not_url(monkeypatch):
    provider = GeminiProvider(api_key="super-secret-key-value")
    captured: dict[str, object] = {}

    class MockStreamResponse:
        status_code = 200

        async def __aenter__(self):
            return self

        async def __aexit__(self, exc_type, exc_val, exc_tb):
            pass

        async def aiter_lines(self):
            chunk = json.dumps({"candidates": [{"content": {"parts": [{"text": "ok"}]}}]})
            yield f"data: {chunk}"

    class MockClient:
        async def __aenter__(self):
            return self

        async def __aexit__(self, exc_type, exc_val, exc_tb):
            pass

        def stream(self, method, url, **kwargs):
            captured["url"] = url
            captured["headers"] = kwargs.get("headers", {})
            return MockStreamResponse()

    import httpx

    monkeypatch.setattr(httpx, "AsyncClient", lambda **kwargs: MockClient())
    async for _ in provider.stream_chat(ChatRequest(messages=[{"role": "user", "content": "Hi"}])):
        pass

    assert "super-secret-key-value" not in str(captured["url"])
    assert captured["headers"]["x-goog-api-key"] == "super-secret-key-value"


@pytest.mark.asyncio
async def test_completed_reply_replay_is_meta_one_delta_and_done(client: AsyncClient, monkeypatch):
    provider = FakeProvider(delay_sec=0)
    monkeypatch.setattr("app.conversations.service.get_model_provider", lambda: provider)

    user_id = f"replay_{uuid.uuid4().hex[:8]}"
    async with async_session_maker() as session:
        session.add(User(id=user_id, email=f"{user_id}@example.com"))
        await session.commit()

    token, _ = create_access_token(user_id)
    headers = {"Authorization": f"Bearer {token}"}
    conversation_id = str(uuid.uuid4())
    await client.post("/v1/conversations", headers=headers, json={"conversation_id": conversation_id})

    client_msg_id = f"replay-{uuid.uuid4().hex}"
    request = SendMessageRequest(client_msg_id=client_msg_id, content="What is a fraction?")

    async with async_session_maker() as session:
        original = _sse_events(
            "".join([event async for event in stream_chat_messages(session, user_id, conversation_id, request)])
        )
    assert [event for event, _ in original][-1] == "done"
    assert original[0][1]["replayed"] is False

    async with async_session_maker() as session:
        replayed = _sse_events(
            "".join([event async for event in stream_chat_messages(session, user_id, conversation_id, request)])
        )

    # A completed reply replays as exactly meta + one full delta + done.
    assert [event for event, _ in replayed] == ["meta", "delta", "done"]
    assert replayed[0][1]["replayed"] is True
    assert replayed[1][1]["text"] == provider.sample_response
    assert replayed[2][1]["replayed"] is True

    # No second user message is created and quota is charged only once.
    async with async_session_maker() as session:
        rows = (
            await session.scalars(
                select(Message).where(Message.client_msg_id.in_([client_msg_id, f"asst_{client_msg_id}"]))
            )
        ).all()
        assert len(rows) == 2
        usage = await session.scalar(
            select(UsageLog).where(UsageLog.user_id == user_id, UsageLog.usage_date == datetime.now(UTC).date())
        )
        assert usage is not None
        assert usage.request_count == 1


@pytest.mark.asyncio
async def test_concurrent_duplicate_first_sends_create_one_pair_and_charge_once(client: AsyncClient, monkeypatch):
    provider = FakeProvider(delay_sec=0.02)
    monkeypatch.setattr("app.conversations.service.get_model_provider", lambda: provider)

    user_id = f"dup_{uuid.uuid4().hex[:8]}"
    async with async_session_maker() as session:
        session.add(User(id=user_id, email=f"{user_id}@example.com"))
        await session.commit()

    token, _ = create_access_token(user_id)
    headers = {"Authorization": f"Bearer {token}"}
    conversation_id = str(uuid.uuid4())
    await client.post("/v1/conversations", headers=headers, json={"conversation_id": conversation_id})

    client_msg_id = f"dup-{uuid.uuid4().hex}"
    request = SendMessageRequest(client_msg_id=client_msg_id, content="Same message, sent twice.")

    async def consume() -> str:
        async with async_session_maker() as session:
            return "".join([event async for event in stream_chat_messages(session, user_id, conversation_id, request)])

    bodies = await asyncio.gather(consume(), consume())

    # At least one send completes; a racing duplicate never creates another pair.
    assert any("event: done" in body for body in bodies)
    async with async_session_maker() as session:
        rows = (
            await session.scalars(
                select(Message).where(Message.client_msg_id.in_([client_msg_id, f"asst_{client_msg_id}"]))
            )
        ).all()
        assert len(rows) == 2
        usage = await session.scalar(
            select(UsageLog).where(UsageLog.user_id == user_id, UsageLog.usage_date == datetime.now(UTC).date())
        )
        assert usage is not None
        assert usage.request_count == 1


class _HistoryRecordingProvider(FakeProvider):
    """Records every history it is handed so tests can assert non-final rows are excluded."""

    def __init__(self) -> None:
        super().__init__(delay_sec=0)
        self.histories: list[list[str]] = []

    async def stream_chat(self, request: ChatRequest):
        self.histories.append([message["content"] for message in request.messages])
        async for chunk in super().stream_chat(request):
            yield chunk


@pytest.mark.asyncio
async def test_non_final_rows_expose_status_and_stay_out_of_provider_history(client: AsyncClient, monkeypatch):
    provider = _HistoryRecordingProvider()
    monkeypatch.setattr("app.conversations.service.get_model_provider", lambda: provider)

    user_id = f"nonfinal_{uuid.uuid4().hex[:8]}"
    async with async_session_maker() as session:
        session.add(User(id=user_id, email=f"{user_id}@example.com"))
        await session.commit()

    token, _ = create_access_token(user_id)
    headers = {"Authorization": f"Bearer {token}"}
    conversation_id = str(uuid.uuid4())
    await client.post("/v1/conversations", headers=headers, json={"conversation_id": conversation_id})

    first = await client.post(
        f"/v1/conversations/{conversation_id}/messages",
        headers=headers,
        json={"client_msg_id": f"nonfinal-first-{uuid.uuid4().hex}", "content": "First question"},
    )
    first_meta = next(data for event, data in _sse_events(first.text) if event == "meta")

    streaming_partial = f"NONFINAL-STREAMING-{uuid.uuid4().hex}"
    failed_partial = f"NONFINAL-FAILED-{uuid.uuid4().hex}"
    streaming_client_id = f"asst_crashed-{uuid.uuid4().hex}"
    failed_client_id = f"asst_failed-{uuid.uuid4().hex}"
    async with async_session_maker() as session:
        session.add_all(
            [
                Message(
                    conversation_id=conversation_id,
                    client_msg_id=streaming_client_id,
                    parent_message_id=first_meta["user_message_id"],
                    role="assistant",
                    content_md=streaming_partial,
                    status="streaming",
                ),
                Message(
                    conversation_id=conversation_id,
                    client_msg_id=failed_client_id,
                    parent_message_id=first_meta["user_message_id"],
                    role="assistant",
                    content_md=failed_partial,
                    status="failed",
                ),
            ]
        )
        await session.commit()

    listed = (await client.get(f"/v1/conversations/{conversation_id}/messages", headers=headers)).json()
    by_client_id = {row["client_msg_id"]: row for row in listed}
    assert by_client_id[streaming_client_id]["status"] == "streaming"
    assert by_client_id[streaming_client_id]["content_md"] == streaming_partial
    assert by_client_id[failed_client_id]["status"] == "failed"
    assert by_client_id[failed_client_id]["content_md"] == failed_partial

    second = await client.post(
        f"/v1/conversations/{conversation_id}/messages",
        headers=headers,
        json={"client_msg_id": f"nonfinal-second-{uuid.uuid4().hex}", "content": "Second question"},
    )
    assert "event: done" in second.text
    assert provider.histories
    history_contents = provider.histories[-1]
    assert all(streaming_partial not in content for content in history_contents)
    assert all(failed_partial not in content for content in history_contents)


class _SlowFirstChunkProvider(FakeProvider):
    """Delays before its first chunk so SSE status keep-alives are emitted."""

    async def stream_chat(self, request: ChatRequest):
        await asyncio.sleep(0.12)
        yield ChatChunk(text="Ready.", model_used="slow-model", fallback=False)
        yield ChatChunk(text="", finish_reason="stop", input_tokens=5, output_tokens=2, model_used="slow-model")


@pytest.mark.asyncio
async def test_sse_status_keepalive_emitted_while_waiting_and_never_after_done(client: AsyncClient, monkeypatch):
    monkeypatch.setattr("app.conversations.service.get_model_provider", lambda: _SlowFirstChunkProvider())
    monkeypatch.setattr("app.conversations.service.settings.SSE_KEEPALIVE_INTERVAL_SECONDS", 0.04)

    user_id = f"keepalive_{uuid.uuid4().hex[:8]}"
    async with async_session_maker() as session:
        session.add(User(id=user_id, email=f"{user_id}@example.com"))
        await session.commit()

    token, _ = create_access_token(user_id)
    headers = {"Authorization": f"Bearer {token}"}
    conversation_id = str(uuid.uuid4())
    await client.post("/v1/conversations", headers=headers, json={"conversation_id": conversation_id})

    resp = await client.post(
        f"/v1/conversations/{conversation_id}/messages",
        headers=headers,
        json={"client_msg_id": f"keepalive-{uuid.uuid4().hex}", "content": "Hello"},
    )
    assert resp.status_code == 200
    assert ": keep-alive\n\n" in resp.text
    events = _sse_events(resp.text)
    event_names = [name for name, _ in events]
    assert "status" in event_names
    done_index = event_names.index("done")
    assert all(name != "status" for name in event_names[done_index:])
    status_payload = next(data for name, data in events if name == "status")
    assert status_payload["state"] == "working"
    assert status_payload["assistant_message_id"]


@pytest.mark.asyncio
async def test_gemini_provider_fallback_on_503_uses_minimal_thinking(monkeypatch):
    monkeypatch.setattr("app.providers.gemini.settings.GEMINI_CHAT_MODEL", "gemini-3.5-flash-lite")
    monkeypatch.setattr("app.providers.gemini.settings.GEMINI_FALLBACK_MODEL", "gemini-3.5-flash")
    provider = GeminiProvider(api_key="test_api_key")
    calls: list[tuple[str, dict]] = []

    class MockStreamResponse:
        def __init__(self, status_code: int):
            self.status_code = status_code

        async def __aenter__(self):
            return self

        async def __aexit__(self, exc_type, exc_val, exc_tb):
            pass

        async def aiter_lines(self):
            yield f"data: {json.dumps({'candidates': [{'content': {'parts': [{'text': 'Fallback ok'}]}}]})}"
            yield f"data: {json.dumps({'candidates': [{'finishReason': 'STOP'}], 'usageMetadata': {'promptTokenCount': 3, 'candidatesTokenCount': 2}})}"

    class MockClient:
        async def __aenter__(self):
            return self

        async def __aexit__(self, exc_type, exc_val, exc_tb):
            pass

        def stream(self, method, url, **kwargs):
            calls.append((url, kwargs.get("json", {})))
            if "gemini-3.5-flash-lite" in url:
                return MockStreamResponse(503)
            return MockStreamResponse(200)

    import httpx

    monkeypatch.setattr(httpx, "AsyncClient", lambda **kwargs: MockClient())
    chunks = [chunk async for chunk in provider.stream_chat(ChatRequest(messages=[{"role": "user", "content": "Hi"}]))]

    assert any("gemini-3.5-flash-lite" in url for url, _ in calls)
    fallback_calls = [(url, payload) for url, payload in calls if "gemini-3.5-flash:" in url]
    assert len(fallback_calls) == 1
    assert fallback_calls[0][1]["generationConfig"]["thinkingConfig"] == {"thinkingLevel": "MINIMAL"}
    assert any(c.text == "Fallback ok" and c.fallback is True and c.model_used == "gemini-3.5-flash" for c in chunks)
