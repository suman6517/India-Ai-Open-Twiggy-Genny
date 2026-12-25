from __future__ import annotations

import asyncio

import pytest
from fastmcp import FastMCP

from mcp_server.clients.backend_client import BackendApiClient
from mcp_server.config.settings import Settings
from mcp_server.server.app import SERVER_INSTRUCTIONS, SERVER_NAME, app_lifespan, create_mcp


def test_create_mcp_returns_configured_server() -> None:
    settings = Settings(_env_file=None)

    mcp = create_mcp(settings)

    assert isinstance(mcp, FastMCP)
    assert mcp.name == SERVER_NAME
    assert mcp.instructions == SERVER_INSTRUCTIONS
    assert "untrusted" in SERVER_INSTRUCTIONS.lower()
    assert "dietary" in SERVER_INSTRUCTIONS.lower()


def test_app_lifespan_starts_and_closes_backend_client() -> None:
    backend_client = BackendApiClient(
        base_url="http://backend.test",
        timeout_seconds=1.0,
        max_connections=10,
        max_keepalive_connections=1,
    )

    async def _run() -> tuple[dict[str, object], bool]:
        async with app_lifespan(FastMCP("test"), backend_client=backend_client) as context:
            return context, backend_client.is_started

    context, started_inside = asyncio.run(_run())

    assert started_inside is True
    assert context["status"] == "ready"
    assert context["backend_client"] is backend_client
    assert backend_client.is_started is False


def test_run_configures_streamable_http_transport(monkeypatch: pytest.MonkeyPatch) -> None:
    import importlib

    main_module = importlib.import_module("mcp_server.main")

    settings = Settings(
        host="0.0.0.0",
        port=9123,
        path="/mcp",
        stateless_http=True,
        json_response=True,
        log_level="DEBUG",
        _env_file=None,
    )
    captured: dict[str, object] = {}

    class FakeServer:
        def run(self, **kwargs: object) -> None:
            captured.update(kwargs)

    monkeypatch.setattr(main_module, "create_mcp", lambda _: FakeServer())
    monkeypatch.setattr(
        main_module,
        "configure_logging",
        lambda level: captured.setdefault("log_level", level),
    )

    main_module.run(settings)

    assert captured == {
        "log_level": "DEBUG",
        "transport": "http",
        "host": "0.0.0.0",
        "port": 9123,
        "path": "/mcp",
        "stateless_http": True,
        "json_response": True,
    }


def test_app_lifespan_closes_client_when_startup_fails() -> None:
    class FailingClient(BackendApiClient):
        def __init__(self) -> None:
            super().__init__(
                base_url="http://backend.test",
                timeout_seconds=1.0,
                max_connections=1,
                max_keepalive_connections=1,
            )
            self.closed = False

        async def start(self) -> None:
            raise RuntimeError("startup failed")

        async def close(self) -> None:
            self.closed = True
            await super().close()

    client = FailingClient()

    async def _run() -> None:
        async with app_lifespan(FastMCP("test"), backend_client=client):
            pass

    with pytest.raises(RuntimeError, match="startup failed"):
        asyncio.run(_run())

    assert client.closed is True
