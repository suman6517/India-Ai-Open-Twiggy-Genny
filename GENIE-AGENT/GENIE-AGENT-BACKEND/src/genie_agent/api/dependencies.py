"""FastAPI dependencies."""

from __future__ import annotations

from fastapi import Header, HTTPException, Request

from genie_agent.config.settings import Settings, get_settings
from genie_agent.services.auth_service import AuthService, AuthSessionView
from genie_agent.services.session_crypto import SessionCrypto
from genie_agent.services.session_store import AuthSessionStore, SessionStoreProtocol
from genie_agent.services.spring_auth_client import SpringAuthClient


def get_app_settings(request: Request | None = None) -> Settings:
    """Provide application settings from app state."""
    if request is not None:
        settings = getattr(request.app.state, "settings", None)
        if isinstance(settings, Settings):
            return settings
    return get_settings()


def get_spring_auth_client(request: Request | None = None) -> SpringAuthClient:
    if request is not None:
        client = getattr(request.app.state, "spring_auth_client", None)
        if isinstance(client, SpringAuthClient):
            return client
    settings = get_app_settings(request)
    return SpringAuthClient(base_url=settings.spring_boot_base_url, timeout_seconds=10)


def get_session_store(request: Request | None = None) -> SessionStoreProtocol:
    if request is not None:
        store = getattr(request.app.state, "session_store", None)
        if store is not None:
            return store  # type: ignore[no-any-return]
    settings = get_app_settings(request)
    if not settings.auth_session_encryption_key:
        raise RuntimeError(
            "auth_session_encryption_key must be set (AUTH_SESSION_ENCRYPTION_KEY env var)"
        )
    crypto = SessionCrypto(settings.auth_session_encryption_key)
    return AuthSessionStore(crypto=crypto, ttl_seconds=settings.auth_session_ttl_seconds)


def get_auth_service(request: Request | None = None) -> AuthService:
    if request is not None:
        svc = getattr(request.app.state, "auth_service", None)
        if isinstance(svc, AuthService):
            return svc
    return AuthService(
        spring_client=get_spring_auth_client(request), session_store=get_session_store(request)
    )


async def get_current_session_id(
    request: Request, authorization: str | None = Header(default=None)
) -> str:
    """Resolve Genie session token from Authorization: Bearer <session_token>."""
    session = await get_authenticated_session(request, authorization)
    return session.session_id


async def get_authenticated_session(
    request: Request, authorization: str | None = Header(default=None)
) -> AuthSessionView:
    """Resolve authenticated Genie session (server-side)."""
    if not authorization or not authorization.lower().startswith("bearer "):
        raise HTTPException(status_code=401, detail="Missing bearer session token")
    token = authorization.split(" ", 1)[1].strip()
    if not token:
        raise HTTPException(status_code=401, detail="Missing bearer session token")
    service = get_auth_service(request)
    session = await service.get_session(token)
    if session is None:
        raise HTTPException(status_code=401, detail="Invalid or expired session")
    return session
