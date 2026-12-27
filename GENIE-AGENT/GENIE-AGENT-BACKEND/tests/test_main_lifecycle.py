from __future__ import annotations

from types import SimpleNamespace
from unittest.mock import AsyncMock

import pytest
from langgraph.checkpoint.memory import MemorySaver

from genie_agent import main


class DummyDB:
    def __init__(self) -> None:
        self.pool = object()
        self.checkpointer = object()


class DummyCrypto:
    def __init__(self, _key: str) -> None:
        pass


class DummySessionStore:
    def __init__(self, **kwargs):
        self.kwargs = kwargs


class DummyDBSessionStore:
    def __init__(self, **kwargs):
        self.kwargs = kwargs


class DummyAuthService:
    def __init__(self, *, spring_client, session_store):
        self.spring_client = spring_client
        self.session_store = session_store


@pytest.mark.asyncio
async def test_lifespan_db_disabled_uses_memory_and_inmemory_store(monkeypatch: pytest.MonkeyPatch) -> None:
    settings = SimpleNamespace(
        app_name="genie",
        app_env="test",
        spring_boot_base_url="http://localhost:8080",
        auth_session_encryption_key="test-key",
        auth_session_ttl_seconds=3600,
        db_init_on_startup=False,
        db_schema="genie_agent",
    )
    app = SimpleNamespace(state=SimpleNamespace(settings=settings))

    monkeypatch.setattr(main, "SpringAuthClient", lambda **kwargs: SimpleNamespace(**kwargs))
    monkeypatch.setattr(main, "SessionCrypto", DummyCrypto)
    monkeypatch.setattr(main, "AuthSessionStore", DummySessionStore)
    monkeypatch.setattr(main, "AuthService", DummyAuthService)
    create_db = AsyncMock()
    monkeypatch.setattr(main, "create_database_resources", create_db)
    close_db = AsyncMock()
    monkeypatch.setattr(main, "close_database_resources", close_db)

    async with main.lifespan(app):  # type: ignore[arg-type]
        assert isinstance(app.state.checkpointer, MemorySaver)
        assert isinstance(app.state.session_store, DummySessionStore)
        assert isinstance(app.state.auth_service, DummyAuthService)
        assert app.state.db_resources is None
        assert app.state.db_pool is None
    create_db.assert_not_awaited()
    close_db.assert_awaited_once_with(None)


@pytest.mark.asyncio
async def test_lifespan_db_enabled_success_uses_db_checkpointer_and_db_store(monkeypatch: pytest.MonkeyPatch) -> None:
    settings = SimpleNamespace(
        app_name="genie",
        app_env="test",
        spring_boot_base_url="http://localhost:8080",
        auth_session_encryption_key="test-key",
        auth_session_ttl_seconds=3600,
        db_init_on_startup=True,
        db_schema="genie_agent",
    )
    app = SimpleNamespace(state=SimpleNamespace(settings=settings))
    db = DummyDB()

    monkeypatch.setattr(main, "SpringAuthClient", lambda **kwargs: SimpleNamespace(**kwargs))
    monkeypatch.setattr(main, "SessionCrypto", DummyCrypto)
    monkeypatch.setattr(main, "AuthSessionStore", DummySessionStore)
    monkeypatch.setattr(main, "AuthService", DummyAuthService)
    monkeypatch.setattr(main, "create_database_resources", AsyncMock(return_value=db))
    close_db = AsyncMock()
    monkeypatch.setattr(main, "close_database_resources", close_db)

    # DBSessionStore/AuthSessionRepository are imported inside lifespan; patch via import hooks
    import genie_agent.db.repositories.auth_sessions as auth_sessions_mod
    import genie_agent.services.db_session_store as db_store_mod
    monkeypatch.setattr(auth_sessions_mod, "AuthSessionRepository", lambda **kwargs: SimpleNamespace(**kwargs))
    monkeypatch.setattr(db_store_mod, "DBSessionStore", DummyDBSessionStore)

    async with main.lifespan(app):  # type: ignore[arg-type]
        assert app.state.checkpointer is db.checkpointer
        assert isinstance(app.state.session_store, DummyDBSessionStore)
        assert app.state.session_store.kwargs["pool"] is db.pool
        assert app.state.db_pool is db.pool
    close_db.assert_awaited_once_with(db)


@pytest.mark.asyncio
async def test_lifespan_db_enabled_failure_falls_back_to_memory(monkeypatch: pytest.MonkeyPatch) -> None:
    settings = SimpleNamespace(
        app_name="genie",
        app_env="test",
        spring_boot_base_url="http://localhost:8080",
        auth_session_encryption_key="test-key",
        auth_session_ttl_seconds=3600,
        db_init_on_startup=True,
        db_schema="genie_agent",
    )
    app = SimpleNamespace(state=SimpleNamespace(settings=settings))

    monkeypatch.setattr(main, "SpringAuthClient", lambda **kwargs: SimpleNamespace(**kwargs))
    monkeypatch.setattr(main, "SessionCrypto", DummyCrypto)
    monkeypatch.setattr(main, "AuthSessionStore", DummySessionStore)
    monkeypatch.setattr(main, "AuthService", DummyAuthService)
    monkeypatch.setattr(main, "create_database_resources", AsyncMock(side_effect=RuntimeError("db down")))
    close_db = AsyncMock()
    monkeypatch.setattr(main, "close_database_resources", close_db)

    async with main.lifespan(app):  # type: ignore[arg-type]
        assert isinstance(app.state.checkpointer, MemorySaver)
        assert isinstance(app.state.session_store, DummySessionStore)
        assert app.state.db_resources is None
        assert app.state.db_pool is None
    close_db.assert_awaited_once_with(None)
