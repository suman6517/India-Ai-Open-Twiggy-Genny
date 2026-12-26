"""Milestone F persistence tests (uses configured local Postgres if available)."""

from __future__ import annotations

import os
from datetime import UTC, datetime, timedelta
from uuid import uuid4

import pytest
from langgraph.checkpoint.postgres.aio import AsyncPostgresSaver
from langgraph.graph import END, START, StateGraph

from genie_agent.config.settings import Settings
from genie_agent.db.postgres import close_database_resources, create_database_resources
from genie_agent.db.repositories.auth_sessions import AuthSessionRepository
from genie_agent.db.repositories.conversations import ConversationRepository, ConversationRow
from genie_agent.services.db_session_store import DBSessionStore
from genie_agent.services.session_crypto import SessionCrypto


def _db_settings() -> Settings:
    url = os.environ.get("DATABASE_URL")
    if not url:
        s = Settings()
        url = s.database_url
    return Settings(
        _env_file=None,
        database_url=url,
        db_schema="genie_agent_test",
        db_init_on_startup=True,
        auth_session_encryption_key="test-encryption-key-12345",
        llm_api_key="test",
    )


async def _make_resources():
    settings = _db_settings()
    try:
        res = await create_database_resources(settings)
    except Exception as exc:
        pytest.skip(f"Postgres not available: {exc}")
    return settings, res


@pytest.mark.asyncio
async def test_db_connectivity_and_migrations() -> None:
    settings, res = await _make_resources()
    try:
        async with res.pool.connection() as conn:
            cur = await conn.execute("SELECT 1")
            row = await cur.fetchone()
            assert row is not None
            cur = await conn.execute(
                "SELECT table_name FROM information_schema.tables WHERE table_schema=%s",
                (settings.db_schema,),
            )
            names = {r["table_name"] for r in await cur.fetchall()}
        assert "auth_sessions" in names
        assert "conversations" in names
        assert "conversation_messages" in names
        # LangGraph saver creates these (unprefixed names) in schema
        assert "checkpoints" in names
        assert "checkpoint_migrations" in names
    finally:
        await close_database_resources(res)


@pytest.mark.asyncio
async def test_auth_session_persistence_and_rotation() -> None:
    settings, res = await _make_resources()
    try:
        store = DBSessionStore(
            pool=res.pool,
            schema=settings.db_schema,
            crypto=SessionCrypto(settings.auth_session_encryption_key),
            ttl_seconds=3600,
            repository=AuthSessionRepository(schema=settings.db_schema),
        )
        sid = await store.create(
            access_token="acc1",
            refresh_token="ref1",
            user_id="u1",
            session_type="customer",
            access_expires_at=datetime.now(UTC) + timedelta(minutes=30),
        )
        tokens = await store.get_tokens(sid)
        assert tokens == ("acc1", "ref1")

        ok = await store.rotate_tokens(
            sid,
            access_token="acc2",
            refresh_token="ref2",
            access_expires_at=datetime.now(UTC) + timedelta(minutes=30),
            refresh_expires_at=None,
        )
        assert ok is True
        assert await store.get_tokens(sid) == ("acc2", "ref2")

        # simulate restart by new store instance
        store2 = DBSessionStore(
            pool=res.pool,
            schema=settings.db_schema,
            crypto=SessionCrypto(settings.auth_session_encryption_key),
            ttl_seconds=3600,
            repository=AuthSessionRepository(schema=settings.db_schema),
        )
        assert await store2.get_tokens(sid) == ("acc2", "ref2")
        await store2.delete(sid)
        assert await store2.get(sid) is None
    finally:
        await close_database_resources(res)


@pytest.mark.asyncio
async def test_conversation_ownership_and_isolation() -> None:
    settings, res = await _make_resources()
    try:
        repo = ConversationRepository(schema=settings.db_schema)
        now = datetime.now(UTC)
        cid = uuid4()
        await repo.create(
            res.pool, ConversationRow(cid, "user-a", None, "t", "active", now, now, None)
        )
        got = await repo.get_owned(res.pool, conversation_id=cid, user_id="user-a")
        assert got is not None
        assert await repo.get_owned(res.pool, conversation_id=cid, user_id="user-b") is None
        listed_b = await repo.list_owned(res.pool, user_id="user-b")
        assert all(r.conversation_id != cid for r in listed_b)
    finally:
        await close_database_resources(res)


@pytest.mark.asyncio
async def test_checkpoint_persistence_resume_and_delete_thread() -> None:
    _, res = await _make_resources()
    try:
        # Tiny graph to validate real checkpointer behavior.
        def add(state: dict) -> dict:
            return {"n": int(state.get("n", 0)) + 1}

        g = StateGraph(dict)
        g.add_node("add", add)
        g.add_edge(START, "add")
        g.add_edge("add", END)
        graph = g.compile(checkpointer=res.checkpointer)

        thread_id = str(uuid4())
        config = {"configurable": {"thread_id": thread_id}}
        out1 = await graph.ainvoke({"n": 0}, config=config)
        assert out1["n"] == 1

        # "restart" with a new saver on same pool
        cp2 = AsyncPostgresSaver(conn=res.pool)
        got = await cp2.aget_tuple(config)
        assert got is not None
        assert got.config["configurable"]["thread_id"] == thread_id

        graph2 = g.compile(checkpointer=cp2)
        out2 = await graph2.ainvoke({"n": 1}, config=config)
        assert out2["n"] == 2

        await cp2.adelete_thread(thread_id)
        got2 = await cp2.aget_tuple(config)
        assert got2 is None
    finally:
        await close_database_resources(res)
