from __future__ import annotations

import asyncio

import mcp.types as mt
import pytest
from fastmcp.exceptions import ToolError
from fastmcp.server.middleware import MiddlewareContext
from fastmcp.tools import ToolResult

from mcp_server.server.middleware import AuthContextMiddleware
from mcp_server.services.auth_context import get_current_bearer_token


def _make_context() -> MiddlewareContext[mt.CallToolRequestParams]:
    return MiddlewareContext(
        message=mt.CallToolRequestParams(name="noop", arguments={}),
        method="tools/call",
    )


async def _dummy_call_next(
    context: MiddlewareContext[mt.CallToolRequestParams],
) -> ToolResult:
    _ = context
    return ToolResult(content=[], structured_content={"ok": True})


def test_middleware_rejects_missing_authorization(monkeypatch: pytest.MonkeyPatch) -> None:
    middleware = AuthContextMiddleware()
    monkeypatch.setattr("mcp_server.server.middleware.get_http_headers", lambda include=None: {})

    with pytest.raises(ToolError, match="Authentication required"):
        asyncio.run(middleware.on_call_tool(_make_context(), _dummy_call_next))

    assert get_current_bearer_token() is None


def test_middleware_rejects_malformed_authorization(monkeypatch: pytest.MonkeyPatch) -> None:
    middleware = AuthContextMiddleware()
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Basic nope"},
    )

    with pytest.raises(ToolError, match="Invalid Authorization header"):
        asyncio.run(middleware.on_call_tool(_make_context(), _dummy_call_next))

    assert get_current_bearer_token() is None


def test_middleware_sets_and_cleans_context(monkeypatch: pytest.MonkeyPatch) -> None:
    middleware = AuthContextMiddleware()
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token-a"},
    )
    seen: dict[str, str | None] = {}

    async def _call_next(context: MiddlewareContext[mt.CallToolRequestParams]) -> ToolResult:
        _ = context
        seen["token"] = get_current_bearer_token()
        return ToolResult(content=[], structured_content={"ok": True})

    result = asyncio.run(middleware.on_call_tool(_make_context(), _call_next))

    assert seen["token"] == "token-a"
    assert result.structured_content == {"ok": True}
    assert get_current_bearer_token() is None


def test_middleware_cleans_context_on_tool_failure(monkeypatch: pytest.MonkeyPatch) -> None:
    middleware = AuthContextMiddleware()
    monkeypatch.setattr(
        "mcp_server.server.middleware.get_http_headers",
        lambda include=None: {"authorization": "Bearer token-a"},
    )

    async def _failing_call_next(
        context: MiddlewareContext[mt.CallToolRequestParams],
    ) -> ToolResult:
        _ = context
        assert get_current_bearer_token() == "token-a"
        raise RuntimeError("tool failed")

    with pytest.raises(RuntimeError, match="tool failed"):
        asyncio.run(middleware.on_call_tool(_make_context(), _failing_call_next))

    assert get_current_bearer_token() is None


def test_middleware_isolates_concurrent_users(monkeypatch: pytest.MonkeyPatch) -> None:
    middleware = AuthContextMiddleware()
    # Use a ContextVar to simulate per-request header source.
    from contextvars import ContextVar

    header_var: ContextVar[str] = ContextVar("test_auth_header")

    def _fake_get_http_headers(include: set[str] | None = None) -> dict[str, str]:
        _ = include
        return {"authorization": header_var.get()}

    monkeypatch.setattr("mcp_server.server.middleware.get_http_headers", _fake_get_http_headers)

    seen: dict[str, str | None] = {}
    release_first = asyncio.Event()
    first_started = asyncio.Event()

    async def _call_next(context: MiddlewareContext[mt.CallToolRequestParams]) -> ToolResult:
        name = str(context.message.name)
        seen[f"{name}:start"] = get_current_bearer_token()
        if name == "first":
            first_started.set()
            await release_first.wait()
        seen[f"{name}:end"] = get_current_bearer_token()
        return ToolResult(content=[], structured_content={"tool": name})

    async def _run_user(name: str, header: str) -> None:
        header_var.set(header)
        await middleware.on_call_tool(
            MiddlewareContext(
                message=mt.CallToolRequestParams(name=name, arguments={}),
                method="tools/call",
            ),
            _call_next,
        )

    async def _run() -> None:
        t1 = asyncio.create_task(_run_user("first", "Bearer token-first"))
        await first_started.wait()
        t2 = asyncio.create_task(_run_user("second", "Bearer token-second"))
        await t2
        release_first.set()
        await t1

    asyncio.run(_run())

    assert seen["first:start"] == "token-first"
    assert seen["first:end"] == "token-first"
    assert seen["second:start"] == "token-second"
    assert seen["second:end"] == "token-second"
    assert get_current_bearer_token() is None
