"""Auth session persistence repository (Genie-owned)."""
# ruff: noqa: E501

from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime
from typing import Any
from uuid import UUID

from psycopg import sql
from psycopg_pool import AsyncConnectionPool

from genie_agent.db.migrations import validate_schema_name


@dataclass(slots=True)
class AuthSessionRow:
    session_id: UUID
    user_id: str | None
    session_type: str
    access_token_enc: str
    refresh_token_enc: str | None
    access_expires_at: datetime | None
    refresh_expires_at: datetime | None
    created_at: datetime
    updated_at: datetime
    revoked_at: datetime | None


class AuthSessionRepository:
    def __init__(self, *, schema: str) -> None:
        self._schema = validate_schema_name(schema)

    def _t(self, name: str) -> sql.Composed:
        return sql.SQL("{}.{}").format(sql.Identifier(self._schema), sql.Identifier(name))

    async def create(self, pool: AsyncConnectionPool, row: AuthSessionRow) -> None:
        q = sql.SQL(
            """
            INSERT INTO {} (
                session_id, user_id, session_type, access_token_enc, refresh_token_enc,
                access_expires_at, refresh_expires_at, created_at, updated_at, revoked_at
            ) VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)
            """
        ).format(self._t("auth_sessions"))
        async with pool.connection() as conn:
            await conn.execute(
                q,
                (
                    row.session_id,
                    row.user_id,
                    row.session_type,
                    row.access_token_enc,
                    row.refresh_token_enc,
                    row.access_expires_at,
                    row.refresh_expires_at,
                    row.created_at,
                    row.updated_at,
                    row.revoked_at,
                ),
            )

    async def get_active(
        self, pool: AsyncConnectionPool, session_id: UUID
    ) -> AuthSessionRow | None:
        q = sql.SQL(
            """
            SELECT session_id, user_id, session_type, access_token_enc, refresh_token_enc,
                   access_expires_at, refresh_expires_at, created_at, updated_at, revoked_at
            FROM {} WHERE session_id=%s AND revoked_at IS NULL
            """
        ).format(self._t("auth_sessions"))
        async with pool.connection() as conn:
            cur = await conn.execute(q, (session_id,))
            rec = await cur.fetchone()
        if not rec:
            return None
        return self._row(rec)

    async def rotate_tokens(
        self,
        pool: AsyncConnectionPool,
        *,
        session_id: UUID,
        access_token_enc: str,
        refresh_token_enc: str | None,
        access_expires_at: datetime | None,
        refresh_expires_at: datetime | None,
        updated_at: datetime,
    ) -> bool:
        q = sql.SQL(
            """
            UPDATE {} SET access_token_enc=%s, refresh_token_enc=COALESCE(%s, refresh_token_enc),
                access_expires_at=%s, refresh_expires_at=%s, updated_at=%s
            WHERE session_id=%s AND revoked_at IS NULL
            """
        ).format(self._t("auth_sessions"))
        async with pool.connection() as conn:
            cur = await conn.execute(
                q,
                (
                    access_token_enc,
                    refresh_token_enc,
                    access_expires_at,
                    refresh_expires_at,
                    updated_at,
                    session_id,
                ),
            )
            return cur.rowcount == 1

    async def revoke(
        self, pool: AsyncConnectionPool, session_id: UUID, *, revoked_at: datetime
    ) -> None:
        q = sql.SQL(
            "UPDATE {} SET revoked_at=%s, updated_at=%s WHERE session_id=%s AND revoked_at IS NULL"
        ).format(self._t("auth_sessions"))
        async with pool.connection() as conn:
            await conn.execute(q, (revoked_at, revoked_at, session_id))

    async def delete_expired(self, pool: AsyncConnectionPool, *, cutoff: datetime) -> int:
        q = sql.SQL("DELETE FROM {} WHERE updated_at < %s").format(self._t("auth_sessions"))
        async with pool.connection() as conn:
            cur = await conn.execute(q, (cutoff,))
            return cur.rowcount or 0

    def _row(self, rec: Any) -> AuthSessionRow:
        # psycopg with dict_row returns dict; otherwise tuple
        if isinstance(rec, dict):
            return AuthSessionRow(**rec)
        return AuthSessionRow(
            session_id=rec[0],
            user_id=rec[1],
            session_type=rec[2],
            access_token_enc=rec[3],
            refresh_token_enc=rec[4],
            access_expires_at=rec[5],
            refresh_expires_at=rec[6],
            created_at=rec[7],
            updated_at=rec[8],
            revoked_at=rec[9],
        )
