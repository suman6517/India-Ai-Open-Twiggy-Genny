"""Conversation metadata/history service."""

from __future__ import annotations

from datetime import UTC, datetime
from typing import Any
from uuid import UUID, uuid4

from psycopg_pool import AsyncConnectionPool

from genie_agent.db.repositories.conversations import (
    ConversationRepository,
    ConversationRow,
    MessageRow,
)


class ConversationNotFoundError(LookupError):
    pass


class ConversationService:
    def __init__(self, *, pool: AsyncConnectionPool, schema: str) -> None:
        self._pool = pool
        self._repo = ConversationRepository(schema=schema)

    async def create(
        self, *, user_id: str, auth_session_id: str | None, title: str | None = None
    ) -> ConversationRow:
        now = datetime.now(UTC)
        row = ConversationRow(
            conversation_id=uuid4(),
            user_id=user_id,
            auth_session_id=UUID(auth_session_id) if auth_session_id else None,
            title=title,
            status="active",
            created_at=now,
            updated_at=now,
            last_message_preview=None,
        )
        await self._repo.create(self._pool, row)
        return row

    async def get_owned(self, *, conversation_id: UUID, user_id: str) -> ConversationRow:
        row = await self._repo.get_owned(
            self._pool, conversation_id=conversation_id, user_id=user_id
        )
        if row is None:
            raise ConversationNotFoundError("Conversation not found")
        return row

    async def list_owned(self, *, user_id: str, limit: int = 50) -> list[ConversationRow]:
        return await self._repo.list_owned(self._pool, user_id=user_id, limit=limit)

    async def append_message(
        self,
        *,
        conversation_id: UUID,
        user_id: str,
        role: str,
        content: str,
        structured_blocks: list[dict[str, Any]] | None = None,
    ) -> None:
        await self._repo.append_message(
            self._pool,
            MessageRow(
                id=0,
                conversation_id=conversation_id,
                user_id=user_id,
                role=role,
                content=content,
                created_at=datetime.now(UTC),
                structured_blocks=structured_blocks,
            ),
        )
        await self._repo.touch(
            self._pool,
            conversation_id=conversation_id,
            user_id=user_id,
            updated_at=datetime.now(UTC),
            last_message_preview=content[:200],
        )

    async def list_messages(
        self, *, conversation_id: UUID, user_id: str, limit: int = 100
    ) -> list[MessageRow]:
        await self.get_owned(conversation_id=conversation_id, user_id=user_id)
        return await self._repo.list_messages(
            self._pool, conversation_id=conversation_id, user_id=user_id, limit=limit
        )

    async def delete_owned(self, *, conversation_id: UUID, user_id: str) -> None:
        owned = await self.get_owned(conversation_id=conversation_id, user_id=user_id)
        await self._repo.delete_messages(
            self._pool, conversation_id=owned.conversation_id, user_id=user_id
        )
        deleted = await self._repo.soft_delete(
            self._pool,
            conversation_id=owned.conversation_id,
            user_id=user_id,
            updated_at=datetime.now(UTC),
        )
        if not deleted:
            raise ConversationNotFoundError("Conversation not found")
