"""Durable PostgreSQL-backed encrypted auth session store."""
# ruff: noqa: E501

from __future__ import annotations

from datetime import UTC, datetime, timedelta
from uuid import UUID, uuid4

from psycopg_pool import AsyncConnectionPool

from genie_agent.db.repositories.auth_sessions import AuthSessionRepository, AuthSessionRow
from genie_agent.services.session_crypto import SessionCrypto
from genie_agent.services.session_store import AuthSessionRecord


class DBSessionStore:
    """DB-backed encrypted session store with atomic updates."""

    def __init__(
        self,
        *,
        pool: AsyncConnectionPool,
        schema: str,
        crypto: SessionCrypto,
        ttl_seconds: int = 86400,
        repository: AuthSessionRepository | None = None,
    ) -> None:
        self._pool = pool
        self._crypto = crypto
        self._ttl_seconds = ttl_seconds
        self._repo = repository or AuthSessionRepository(schema=schema)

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
        session_id = uuid4()
        row = AuthSessionRow(
            session_id=session_id,
            user_id=user_id,
            session_type=session_type,
            access_token_enc=self._crypto.encrypt(access_token),
            refresh_token_enc=self._crypto.encrypt(refresh_token) if refresh_token else None,
            access_expires_at=access_expires_at,
            refresh_expires_at=refresh_expires_at,
            created_at=now,
            updated_at=now,
            revoked_at=None,
        )
        await self._repo.create(self._pool, row)
        await self._purge_expired()
        return str(session_id)

    async def get(self, session_id: str) -> AuthSessionRecord | None:
        row = await self._get_row(session_id)
        if row is None:
            return None
        if self._is_expired(row.updated_at):
            await self.delete(session_id)
            return None
        return self._to_record(row)

    async def get_tokens(self, session_id: str) -> tuple[str, str | None] | None:
        row = await self._get_row(session_id)
        if row is None:
            return None
        if self._is_expired(row.updated_at):
            await self.delete(session_id)
            return None
        refresh = self._crypto.decrypt(row.refresh_token_enc) if row.refresh_token_enc else None
        return self._crypto.decrypt(row.access_token_enc), refresh

    async def rotate_tokens(
        self,
        session_id: str,
        *,
        access_token: str,
        refresh_token: str | None,
        access_expires_at: datetime | None = None,
        refresh_expires_at: datetime | None = None,
    ) -> bool:
        try:
            sid = UUID(session_id)
        except ValueError:
            return False
        now = datetime.now(UTC)
        return await self._repo.rotate_tokens(
            self._pool,
            session_id=sid,
            access_token_enc=self._crypto.encrypt(access_token),
            refresh_token_enc=self._crypto.encrypt(refresh_token) if refresh_token else None,
            access_expires_at=access_expires_at,
            refresh_expires_at=refresh_expires_at,
            updated_at=now,
        )

    async def delete(self, session_id: str) -> None:
        try:
            sid = UUID(session_id)
        except ValueError:
            return
        await self._repo.revoke(self._pool, sid, revoked_at=datetime.now(UTC))

    async def _get_row(self, session_id: str) -> AuthSessionRow | None:
        try:
            sid = UUID(session_id)
        except ValueError:
            return None
        return await self._repo.get_active(self._pool, sid)

    def _is_expired(self, updated_at: datetime) -> bool:
        return updated_at < (datetime.now(UTC) - timedelta(seconds=self._ttl_seconds))

    async def _purge_expired(self) -> None:
        cutoff = datetime.now(UTC) - timedelta(seconds=self._ttl_seconds)
        await self._repo.delete_expired(self._pool, cutoff=cutoff)

    def _to_record(self, row: AuthSessionRow) -> AuthSessionRecord:
        return AuthSessionRecord(
            session_id=str(row.session_id),
            user_id=row.user_id,
            session_type=row.session_type,
            access_token_enc=row.access_token_enc,
            refresh_token_enc=row.refresh_token_enc,
            access_expires_at=row.access_expires_at,
            refresh_expires_at=row.refresh_expires_at,
            created_at=row.created_at,
            updated_at=row.updated_at,
        )
