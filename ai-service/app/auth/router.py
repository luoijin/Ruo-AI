from fastapi import APIRouter, Depends, Request
from sqlalchemy.ext.asyncio import AsyncSession

from app.auth.schemas import (
    AuthResponse,
    EmailOtpRequest,
    EmailOtpVerifyRequest,
    GoogleAuthRequest,
    MeUpdateRequest,
    RefreshTokenRequest,
    TokenResponse,
    UserResponse,
)
from app.auth.service import (
    delete_user_account,
    get_user_profile,
    request_email_otp,
    rotate_refresh_token,
    update_user_profile,
    verify_email_otp,
    verify_google_token_and_auth,
)
from app.conversations.service import get_current_user_id
from app.core.database import get_db_session

router = APIRouter(prefix="/auth", tags=["auth"])
me_router = APIRouter(prefix="/me", tags=["me"])


@me_router.get("", response_model=UserResponse)
async def get_me(request: Request, session: AsyncSession = Depends(get_db_session)):
    user_id = await get_current_user_id(request)
    return await get_user_profile(session, user_id)


@me_router.patch("", response_model=UserResponse)
async def patch_me(request: Request, req: MeUpdateRequest, session: AsyncSession = Depends(get_db_session)):
    user_id = await get_current_user_id(request)
    return await update_user_profile(session, user_id, req)


@me_router.delete("")
async def delete_me(request: Request, session: AsyncSession = Depends(get_db_session)):
    user_id = await get_current_user_id(request)
    await delete_user_account(session, user_id)
    return {"status": "ok"}


@router.post("/google", response_model=AuthResponse)
async def auth_google(req: GoogleAuthRequest, session: AsyncSession = Depends(get_db_session)):
    return await verify_google_token_and_auth(session, req.id_token, req.invite_code)


@router.post("/email/request")
async def email_request_otp(req: EmailOtpRequest, session: AsyncSession = Depends(get_db_session)):
    await request_email_otp(session, req.email, req.invite_code)
    return {"status": "ok", "message": "Verification code sent"}


@router.post("/email/verify", response_model=AuthResponse)
async def email_verify_otp(req: EmailOtpVerifyRequest, session: AsyncSession = Depends(get_db_session)):
    return await verify_email_otp(session, req.email, req.code)


@router.post("/refresh", response_model=TokenResponse)
async def refresh_tokens(req: RefreshTokenRequest, session: AsyncSession = Depends(get_db_session)):
    return await rotate_refresh_token(session, req.refresh_token)
