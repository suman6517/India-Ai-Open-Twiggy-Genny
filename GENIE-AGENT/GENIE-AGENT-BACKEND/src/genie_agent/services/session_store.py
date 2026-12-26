"""Server-side encrypted auth session store."""

from __future__ import annotations

from dataclasses import dataclass
from datetime import UTC, datetime, timedelta
from threading import RLock
from typing import Protocol
from uuid import uuid4

from genie_agent.services.session_crypto import SessionCrypto


@dataclass(slots=True)
class AuthSessionRecord:
    """Stored session metadata; tokens are encrypted."""

    session_id: str
    user_id: str | None
    session_type: str  # "customer" | "evaluation"
    access_token_enc: str
    refresh_token_enc: str | None
    access_expires_at: datetime | None
    refresh_expires_at: datetime | None
    created_at: datetime
    updated_at: datetime


class SessionStoreProtocol(Protocol):
    async def create(
        self,
        *,
        access_token: str,
        refresh_token: str | None,
        user_id: str | None,
        session_type: str,
        access_expires_at: datetime | None = None,
        refresh_expires_at: datetime | None = None,
    ) -> str: ...

    async def get(self, session_id: str) -> AuthSessionRecord | None: ...
    async def get_tokens(self, session_id: str) -> tuple[str, str | None] | None: ...
    async def rotate_tokens(
        self,
        session_id: str,
        *,
        access_token: str,
        refresh_token: str | None,
        access_expires_at: datetime | None = None,
        refresh_expires_at: datetime | None = None,
    ) -> bool: ...
    async def delete(self, session_id: str) -> None: ...


class AuthSessionStore:
    """In-memory encrypted session store with atomic updates."""

    def __init__(self, crypto: SessionCrypto, ttl_seconds: int = 86400) -> None:
        self._crypto = crypto
        self._ttl_seconds = ttl_seconds
        self._sessions: dict[str, AuthSessionRecord] = {}
        self._lock = RLock()

    async def create(
        self,
        *,
        access_token: str,
        refresh_token: str | None,
        user_id: str | None,
        session_type: str,
        access_expires_at: datetime | None = None,
        refresh_expires_at: datetime | None = None,
    ) -> str:
        now = datetime.now(UTC)
        session_id = str(uuid4())
        record = AuthSessionRecord(
            session_id=session_id,
            user_id=user_id,
            session_type=session_type,
            access_token_enc=self._crypto.encrypt(access_token),
            refresh_token_enc=self._crypto.encrypt(refresh_token) if refresh_token else None,
            access_expires_at=access_expires_at,
            refresh_expires_at=refresh_expires_at,
            created_at=now,
            updated_at=now,
        )
        with self._lock:
            self._sessions[session_id] = record
            self._purge_expired_locked(now)
        return session_id

    async def get(self, session_id: str) -> AuthSessionRecord | None:
        with self._lock:
            self._purge_expired_locked(datetime.now(UTC))
            rec = self._sessions.get(session_id)
            return rec

    async def get_tokens(self, session_id: str) -> tuple[str, str | None] | None:
        rec = await self.get(session_id)
        if rec is None:
            return None
        refresh = self._crypto.decrypt(rec.refresh_token_enc) if rec.refresh_token_enc else None
        return self._crypto.decrypt(rec.access_token_enc), refresh

    async def rotate_tokens(
        self,
        session_id: str,
        *,
        access_token: str,
        refresh_token: str | None,
        access_expires_at: datetime | None = None,
        refresh_expires_at: datetime | None = None,
    ) -> bool:
        now = datetime.now(UTC)
        with self._lock:
            rec = self._sessions.get(session_id)
            if rec is None:
                return False
            rec.access_token_enc = self._crypto.encrypt(access_token)
            rec.refresh_token_enc = (
                self._crypto.encrypt(refresh_token) if refresh_token else rec.refresh_token_enc
            )
            rec.access_expires_at = access_expires_at
            rec.refresh_expires_at = refresh_expires_at
            rec.updated_at = now
            self._sessions[session_id] = rec
            return True

    async def delete(self, session_id: str) -> None:
        with self._lock:
            self._sessions.pop(session_id, None)

    def _purge_expired_locked(self, now: datetime) -> None:
        cutoff = now - timedelta(seconds=self._ttl_seconds)
        stale = [sid for sid, rec in self._sessions.items() if rec.updated_at < cutoff]
        for sid in stale:
            self._sessions.pop(sid, None)
