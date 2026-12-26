"""FastAPI dependencies."""

from __future__ import annotations

from functools import lru_cache

from fastapi import Header, HTTPException

from genie_agent.config.settings import Settings, get_settings
from genie_agent.services.auth_service import AuthService
from genie_agent.services.session_crypto import SessionCrypto
from genie_agent.services.session_store import AuthSessionStore
from genie_agent.services.spring_auth_client import SpringAuthClient


def get_app_settings() -> Settings:
    """Provide application settings."""
    return get_settings()


@lru_cache(maxsize=1)
def get_session_store() -> AuthSessionStore:
    settings = get_settings()
    if not settings.auth_session_encryption_key:
        raise RuntimeError(
            "GENIE_AUTH_SESSION_ENCRYPTION_KEY / auth_session_encryption_key must be set"
        )
    crypto = SessionCrypto(settings.auth_session_encryption_key)
    return AuthSessionStore(crypto=crypto, ttl_seconds=settings.auth_session_ttl_seconds)


@lru_cache(maxsize=1)
def get_spring_auth_client() -> SpringAuthClient:
    settings = get_settings()
    return SpringAuthClient(base_url=settings.spring_boot_base_url, timeout_seconds=10)


@lru_cache(maxsize=1)
def get_auth_service() -> AuthService:
    return AuthService(spring_client=get_spring_auth_client(), session_store=get_session_store())


async def get_current_session_id(
    authorization: str | None = Header(default=None),
) -> str:
    """Resolve Genie session token from Authorization: Bearer <session_token>."""
    if not authorization or not authorization.lower().startswith("bearer "):
        raise HTTPException(status_code=401, detail="Missing bearer session token")
    token = authorization.split(" ", 1)[1].strip()
    if not token:
        raise HTTPException(status_code=401, detail="Missing bearer session token")
    service = get_auth_service()
    session = service.get_session(token)
    if session is None:
        raise HTTPException(status_code=401, detail="Invalid or expired session")
    return token
