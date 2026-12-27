"""Authentication/session routes (Genie-owned session, Spring Boot authority)."""

from __future__ import annotations

from typing import Annotated

from fastapi import APIRouter, Depends, HTTPException, Request

from genie_agent.api import dependencies
from genie_agent.api.dependencies import get_current_session_id
from genie_agent.schemas.auth import (
    EvalSessionResponse,
    EvalTokenRequest,
    LoginRequest,
    LoginResponse,
    LogoutRequest,
    RegisterRequest,
    RegisterResponse,
    SessionInfoResponse,
)
from genie_agent.services.auth_service import AuthService
from genie_agent.services.spring_auth_client import SpringAuthClientError


def _http_detail(exc: SpringAuthClientError) -> str | dict[str, object]:
    if exc.details:
        return {"message": exc.message, "details": exc.details}
    return exc.message


router = APIRouter(prefix="/auth", tags=["auth"])


def get_auth_service_dep(request: Request) -> AuthService:
    return dependencies.get_auth_service(request)


AuthSvc = Annotated[AuthService, Depends(get_auth_service_dep)]
SessionID = Annotated[str, Depends(get_current_session_id)]


@router.post("/register", response_model=RegisterResponse, status_code=201)
async def register(payload: RegisterRequest, svc: AuthSvc) -> RegisterResponse:
    try:
        data = await svc.register(payload.model_dump(exclude_none=True))
    except SpringAuthClientError as exc:
        status = exc.status_code or 400
        raise HTTPException(status_code=status, detail=_http_detail(exc)) from exc
    return RegisterResponse.model_validate(data)


@router.post("/login", response_model=LoginResponse)
async def login(payload: LoginRequest, svc: AuthSvc) -> LoginResponse:
    try:
        data = await svc.login(payload.model_dump())
    except SpringAuthClientError as exc:
        status = exc.status_code or 401
        raise HTTPException(status_code=status, detail=exc.message) from exc
    return LoginResponse.model_validate(data)


@router.post("/logout")
async def logout(
    session_id: SessionID,
    svc: AuthSvc,
    payload: LogoutRequest | None = None,
) -> dict[str, object]:
    # If body includes session_token different from bearer, ignore and use bearer (bound session).
    _ = payload
    await svc.logout(session_id)
    return {"success": True, "message": "Logged out"}


@router.get("/session", response_model=SessionInfoResponse)
async def session_info(session_id: SessionID, svc: AuthSvc) -> SessionInfoResponse:
    session = await svc.get_session(session_id)
    if session is None:
        raise HTTPException(status_code=401, detail="Invalid or expired session")
    user = await svc.get_session_user(session_id)
    return SessionInfoResponse(
        authenticated=True,
        session_id=session.session_id,
        user_id=session.user_id,
        session_type=session.session_type,
        user=user,
    )


eval_router = APIRouter(prefix="/eval", tags=["eval"])


@eval_router.post("/token", response_model=EvalSessionResponse)
async def eval_token(payload: EvalTokenRequest, svc: AuthSvc) -> EvalSessionResponse:
    try:
        data = await svc.create_eval_session(payload.model_dump())
    except SpringAuthClientError as exc:
        status = exc.status_code or 400
        raise HTTPException(status_code=status, detail=_http_detail(exc)) from exc
    return EvalSessionResponse.model_validate(data)


@eval_router.post("/session", response_model=EvalSessionResponse)
async def eval_session(payload: EvalTokenRequest, svc: AuthSvc) -> EvalSessionResponse:
    # Same handler; service prefers new Spring endpoint when available and falls back.
    try:
        data = await svc.create_eval_session(payload.model_dump())
    except SpringAuthClientError as exc:
        status = exc.status_code or 400
        raise HTTPException(status_code=status, detail=_http_detail(exc)) from exc
    return EvalSessionResponse.model_validate(data)
