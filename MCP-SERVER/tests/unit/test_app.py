from __future__ import annotations

import asyncio

import pytest
from fastmcp import FastMCP

from mcp_server.config.settings import Settings
from mcp_server.server.app import SERVER_INSTRUCTIONS, SERVER_NAME, app_lifespan, create_mcp


def test_create_mcp_returns_configured_server() -> None:
    settings = Settings(_env_file=None)

    mcp = create_mcp(settings)

    assert isinstance(mcp, FastMCP)
    assert mcp.name == SERVER_NAME
    assert mcp.instructions == SERVER_INSTRUCTIONS


def test_app_lifespan_yields_resource_context() -> None:
    async def _run() -> dict[str, object]:
        async with app_lifespan(FastMCP("test")) as context:
            return context

    context = asyncio.run(_run())

    assert context == {"status": "ready"}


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
