"""PostgreSQL pool and LangGraph checkpointer lifecycle."""

from __future__ import annotations

from dataclasses import dataclass
from typing import Any

from langgraph.checkpoint.postgres.aio import AsyncPostgresSaver
from psycopg import AsyncConnection, sql
from psycopg.rows import dict_row
from psycopg_pool import AsyncConnectionPool

from genie_agent.config.settings import Settings
from genie_agent.db.migrations import ensure_genie_schema_and_tables, validate_schema_name


@dataclass(slots=True)
class DatabaseResources:
    pool: AsyncConnectionPool[Any]
    checkpointer: AsyncPostgresSaver


async def create_database_resources(settings: Settings) -> DatabaseResources:
    """Create pool/checkpointer, run migrations/setup. Caller owns cleanup."""
    schema = validate_schema_name(settings.db_schema)

    # Ensure schema exists before pool connections set search_path.
    async with await AsyncConnection.connect(settings.database_url, autocommit=True) as conn:
        await conn.execute(sql.SQL("CREATE SCHEMA IF NOT EXISTS {}").format(sql.Identifier(schema)))

    pool: AsyncConnectionPool[Any] = AsyncConnectionPool(
        conninfo=settings.database_url,
        min_size=settings.db_pool_min_size,
        max_size=settings.db_pool_max_size,
        timeout=settings.db_pool_timeout_seconds,
        open=False,
        kwargs={
            "autocommit": True,
            "options": f"-csearch_path={schema}",
            "row_factory": dict_row,
        },
    )
    await pool.open()
    try:
        await ensure_genie_schema_and_tables(pool=pool, schema=schema)
        checkpointer = AsyncPostgresSaver(conn=pool)
        await checkpointer.setup()
    except Exception:
        await pool.close()
        raise
    return DatabaseResources(pool=pool, checkpointer=checkpointer)


async def close_database_resources(resources: DatabaseResources | None) -> None:
    if resources is None:
        return
    await resources.pool.close()


async def ping_database(pool: AsyncConnectionPool[Any]) -> bool:
    async with pool.connection() as conn:
        cur = await conn.execute("SELECT 1")
        row = await cur.fetchone()
    if row is None:
        return False
    if isinstance(row, dict):
        return bool(row.get("?column?") == 1)
    return bool(row[0] == 1)
