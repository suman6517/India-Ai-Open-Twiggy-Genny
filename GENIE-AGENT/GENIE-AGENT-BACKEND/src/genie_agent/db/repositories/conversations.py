"""Conversation metadata/message repository (Genie-owned)."""
# ruff: noqa: E501

from __future__ import annotations

import json
from dataclasses import dataclass
from datetime import datetime
from typing import Any
from uuid import UUID

from psycopg import sql
from psycopg_pool import AsyncConnectionPool

from genie_agent.db.migrations import validate_schema_name


@dataclass(slots=True)
class ConversationRow:
    conversation_id: UUID
    user_id: str
    auth_session_id: UUID | None
    title: str | None
    status: str
    created_at: datetime
    updated_at: datetime
    last_message_preview: str | None


@dataclass(slots=True)
class MessageRow:
    id: int
    conversation_id: UUID
    user_id: str
    role: str
    content: str
    created_at: datetime
    structured_blocks: list[dict[str, Any]] | None = None


class ConversationRepository:
    def __init__(self, *, schema: str) -> None:
        self._schema = validate_schema_name(schema)

    def _t(self, name: str) -> sql.Composed:
        return sql.SQL("{}.{}").format(sql.Identifier(self._schema), sql.Identifier(name))

    async def create(self, pool: AsyncConnectionPool, row: ConversationRow) -> None:
        q = sql.SQL(
            """
            INSERT INTO {} (conversation_id, user_id, auth_session_id, title, status, created_at, updated_at, last_message_preview)
            VALUES (%s,%s,%s,%s,%s,%s,%s,%s)
            """
        ).format(self._t("conversations"))
        async with pool.connection() as conn:
            await conn.execute(
                q,
                (
                    row.conversation_id,
                    row.user_id,
                    row.auth_session_id,
                    row.title,
                    row.status,
                    row.created_at,
                    row.updated_at,
                    row.last_message_preview,
                ),
            )

    async def get_owned(
        self, pool: AsyncConnectionPool, *, conversation_id: UUID, user_id: str
    ) -> ConversationRow | None:
        q = sql.SQL(
            "SELECT conversation_id,user_id,auth_session_id,title,status,created_at,updated_at,last_message_preview FROM {} WHERE conversation_id=%s AND user_id=%s AND status='active'"
        ).format(self._t("conversations"))
        async with pool.connection() as conn:
            cur = await conn.execute(q, (conversation_id, user_id))
            rec = await cur.fetchone()
        return self._conv_row(rec) if rec else None

    async def list_owned(
        self, pool: AsyncConnectionPool, *, user_id: str, limit: int = 50
    ) -> list[ConversationRow]:
        q = sql.SQL(
            "SELECT conversation_id,user_id,auth_session_id,title,status,created_at,updated_at,last_message_preview FROM {} WHERE user_id=%s AND status='active' ORDER BY updated_at DESC LIMIT %s"
        ).format(self._t("conversations"))
        async with pool.connection() as conn:
            cur = await conn.execute(q, (user_id, limit))
            rows = await cur.fetchall()
        return [self._conv_row(r) for r in rows]

    async def touch(
        self,
        pool: AsyncConnectionPool,
        *,
        conversation_id: UUID,
        user_id: str,
        updated_at: datetime,
        last_message_preview: str | None,
    ) -> None:
        q = sql.SQL(
            "UPDATE {} SET updated_at=%s, last_message_preview=%s WHERE conversation_id=%s AND user_id=%s AND status='active'"
        ).format(self._t("conversations"))
        async with pool.connection() as conn:
            await conn.execute(q, (updated_at, last_message_preview, conversation_id, user_id))

    async def soft_delete(
        self,
        pool: AsyncConnectionPool,
        *,
        conversation_id: UUID,
        user_id: str,
        updated_at: datetime,
    ) -> bool:
        q = sql.SQL(
            "UPDATE {} SET status='deleted', updated_at=%s WHERE conversation_id=%s AND user_id=%s AND status='active'"
        ).format(self._t("conversations"))
        async with pool.connection() as conn:
            cur = await conn.execute(q, (updated_at, conversation_id, user_id))
            return (cur.rowcount or 0) == 1

    async def append_message(self, pool: AsyncConnectionPool, row: MessageRow) -> None:
        q = sql.SQL(
            "INSERT INTO {} (conversation_id, user_id, role, content, created_at, structured_blocks) VALUES (%s,%s,%s,%s,%s,%s)"
        ).format(self._t("conversation_messages"))
        blocks_json = (
            json.dumps(row.structured_blocks) if row.structured_blocks is not None else None
        )
        async with pool.connection() as conn:
            await conn.execute(
                q,
                (
                    row.conversation_id,
                    row.user_id,
                    row.role,
                    row.content,
                    row.created_at,
                    blocks_json,
                ),
            )

    async def list_messages(
        self, pool: AsyncConnectionPool, *, conversation_id: UUID, user_id: str, limit: int = 100
    ) -> list[MessageRow]:
        q = sql.SQL(
            "SELECT id, conversation_id, user_id, role, content, created_at, structured_blocks FROM {} WHERE conversation_id=%s AND user_id=%s ORDER BY created_at ASC, id ASC LIMIT %s"
        ).format(self._t("conversation_messages"))
        async with pool.connection() as conn:
            cur = await conn.execute(q, (conversation_id, user_id, limit))
            rows = await cur.fetchall()
        return [self._msg_row(r) for r in rows]

    async def delete_messages(
        self, pool: AsyncConnectionPool, *, conversation_id: UUID, user_id: str
    ) -> None:
        q = sql.SQL("DELETE FROM {} WHERE conversation_id=%s AND user_id=%s").format(
            self._t("conversation_messages")
        )
        async with pool.connection() as conn:
            await conn.execute(q, (conversation_id, user_id))

    def _conv_row(self, rec: Any) -> ConversationRow:
        if isinstance(rec, dict):
            return ConversationRow(**rec)
        return ConversationRow(*rec)

    def _msg_row(self, rec: Any) -> MessageRow:
        if isinstance(rec, dict):
            blocks = rec.get("structured_blocks")
            if isinstance(blocks, str):
                try:
                    blocks = json.loads(blocks)
                except Exception:
                    blocks = None
            return MessageRow(
                id=rec["id"],
                conversation_id=rec["conversation_id"],
                user_id=rec["user_id"],
                role=rec["role"],
                content=rec["content"],
                created_at=rec["created_at"],
                structured_blocks=blocks if isinstance(blocks, list) else None,
            )
        # tuple fallback
        if len(rec) >= 7:
            blocks = rec[6]
            if isinstance(blocks, str):
                try:
                    blocks = json.loads(blocks)
                except Exception:
                    blocks = None
            return MessageRow(
                rec[0],
                rec[1],
                rec[2],
                rec[3],
                rec[4],
                rec[5],
                blocks if isinstance(blocks, list) else None,
            )
        return MessageRow(rec[0], rec[1], rec[2], rec[3], rec[4], rec[5], None)
