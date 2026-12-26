"""Idempotent Genie-owned schema/table bootstrap (no destructive changes)."""
# ruff: noqa: E501

from __future__ import annotations

import re

from psycopg import sql
from psycopg_pool import AsyncConnectionPool

_SCHEMA_RE = re.compile(r"^[A-Za-z_][A-Za-z0-9_]*$")


def validate_schema_name(schema: str) -> str:
    if not _SCHEMA_RE.fullmatch(schema):
        raise ValueError("db_schema must be a simple SQL identifier")
    return schema


async def ensure_genie_schema_and_tables(*, pool: AsyncConnectionPool, schema: str) -> None:
    schema = validate_schema_name(schema)
    s = sql.Identifier(schema)
    stmts = [
        sql.SQL("CREATE SCHEMA IF NOT EXISTS {}").format(s),
        sql.SQL(
            """
            CREATE TABLE IF NOT EXISTS {}.schema_migrations (
                version TEXT PRIMARY KEY,
                applied_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
            )
            """
        ).format(s),
        sql.SQL(
            """
            CREATE TABLE IF NOT EXISTS {}.auth_sessions (
                session_id UUID PRIMARY KEY,
                user_id TEXT NULL,
                session_type TEXT NOT NULL,
                access_token_enc TEXT NOT NULL,
                refresh_token_enc TEXT NULL,
                access_expires_at TIMESTAMPTZ NULL,
                refresh_expires_at TIMESTAMPTZ NULL,
                created_at TIMESTAMPTZ NOT NULL,
                updated_at TIMESTAMPTZ NOT NULL,
                revoked_at TIMESTAMPTZ NULL
            )
            """
        ).format(s),
        sql.SQL(
            "CREATE INDEX IF NOT EXISTS auth_sessions_user_updated_idx ON {}.auth_sessions (user_id, updated_at DESC)"
        ).format(s),
        sql.SQL(
            """
            CREATE TABLE IF NOT EXISTS {}.conversations (
                conversation_id UUID PRIMARY KEY,
                user_id TEXT NOT NULL,
                auth_session_id UUID NULL,
                title TEXT NULL,
                status TEXT NOT NULL DEFAULT 'active',
                created_at TIMESTAMPTZ NOT NULL,
                updated_at TIMESTAMPTZ NOT NULL,
                last_message_preview TEXT NULL
            )
            """
        ).format(s),
        sql.SQL(
            "CREATE INDEX IF NOT EXISTS conversations_user_updated_idx ON {}.conversations (user_id, updated_at DESC)"
        ).format(s),
        sql.SQL(
            """
            CREATE TABLE IF NOT EXISTS {}.conversation_messages (
                id BIGSERIAL PRIMARY KEY,
                conversation_id UUID NOT NULL REFERENCES {}.conversations(conversation_id) ON DELETE CASCADE,
                user_id TEXT NOT NULL,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                created_at TIMESTAMPTZ NOT NULL
            )
            """
        ).format(s, s),
        sql.SQL(
            "CREATE INDEX IF NOT EXISTS conversation_messages_conv_created_idx ON {}.conversation_messages (conversation_id, created_at, id)"
        ).format(s),
        sql.SQL(
            "ALTER TABLE {}.conversation_messages ADD COLUMN IF NOT EXISTS structured_blocks JSONB"
        ).format(s),
        sql.SQL(
            "INSERT INTO {}.schema_migrations (version) VALUES ('001_genie_core') ON CONFLICT (version) DO NOTHING"
        ).format(s),
        sql.SQL(
            "INSERT INTO {}.schema_migrations (version) VALUES ('002_message_structured_blocks') ON CONFLICT (version) DO NOTHING"
        ).format(s),
    ]
    async with pool.connection() as conn, conn.transaction():
        for stmt in stmts:
            await conn.execute(stmt)
