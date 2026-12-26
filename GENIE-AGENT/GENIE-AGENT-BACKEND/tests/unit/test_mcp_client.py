"""Unit tests for MCP client integration."""

from __future__ import annotations

import asyncio
from unittest.mock import AsyncMock, patch

import httpx
import pytest
from mcp.types import CallToolResult, ListToolsResult, TextContent, Tool

from genie_agent.config.settings import Settings
from genie_agent.mcp.client import MCPClient
from genie_agent.mcp.errors import (
    MCPAuthenticationError,
    MCPConnectionError,
    MCPTimeoutError,
    MCPToolError,
)


class _FakeSessionCM:
    def __init__(self, session: AsyncMock) -> None:
        self._session = session

    async def __aenter__(self) -> AsyncMock:
        return self._session

    async def __aexit__(self, exc_type, exc, tb) -> None:  # type: ignore[no-untyped-def]
        return None


def _make_session() -> AsyncMock:
    session = AsyncMock()
    session.initialize = AsyncMock()
    session.list_tools = AsyncMock()
    session.call_tool = AsyncMock()
    return session


@pytest.fixture
def settings() -> Settings:
    return Settings(_env_file=None, mcp_server_url="http://localhost:8000/mcp")


@pytest.mark.asyncio
async def test_list_tools_discovers_metadata_and_passes_auth(settings: Settings) -> None:
    session = _make_session()
    session.list_tools.return_value = ListToolsResult(
        tools=[
            Tool(
                name="search_restaurants",
                description="Search restaurants",
                inputSchema={"type": "object", "properties": {"city": {"type": "string"}}},
            )
        ]
    )
    client = MCPClient(settings)

    with patch("genie_agent.mcp.connection.create_session") as create_session:
        create_session.return_value = _FakeSessionCM(session)
        tools = await client.list_tools(auth_token="jwt-token")

    assert [t.name for t in tools] == ["search_restaurants"]
    assert tools[0].input_schema["properties"]["city"]["type"] == "string"
    conn = create_session.call_args.args[0]
    assert conn["url"] == "http://localhost:8000/mcp"
    assert conn["headers"]["Authorization"] == "Bearer jwt-token"
    session.initialize.assert_awaited_once()


@pytest.mark.asyncio
async def test_call_tool_returns_structured_result(settings: Settings) -> None:
    session = _make_session()
    session.call_tool.return_value = CallToolResult(
        content=[TextContent(type="text", text="ok")],
        structuredContent={"restaurants": []},
        isError=False,
    )
    client = MCPClient(settings)

    with patch("genie_agent.mcp.connection.create_session") as create_session:
        create_session.return_value = _FakeSessionCM(session)
        result = await client.call_tool(
            name="search_restaurants",
            arguments={"city": "Bangalore"},
            auth_token="jwt-token",
        )

    assert result.name == "search_restaurants"
    assert result.is_error is False
    assert result.structured_content == {"restaurants": []}
    session.call_tool.assert_awaited_once_with(
        name="search_restaurants", arguments={"city": "Bangalore"}
    )


@pytest.mark.asyncio
async def test_missing_auth_rejected_before_request(settings: Settings) -> None:
    client = MCPClient(settings)
    with (
        patch("genie_agent.mcp.connection.create_session") as create_session,
        pytest.raises(MCPAuthenticationError),
    ):
        await client.list_tools(auth_token=None)
    create_session.assert_not_called()


@pytest.mark.asyncio
async def test_invalid_auth_tool_error_mapped(settings: Settings) -> None:
    session = _make_session()
    session.call_tool.return_value = CallToolResult(
        content=[
            TextContent(type="text", text="Authentication required. Provide a valid Bearer token.")
        ],
        isError=True,
    )
    client = MCPClient(settings)

    with patch("genie_agent.mcp.connection.create_session") as create_session:
        create_session.return_value = _FakeSessionCM(session)
        with pytest.raises(MCPAuthenticationError):
            await client.call_tool(name="view_cart", arguments={}, auth_token="bad")


@pytest.mark.asyncio
async def test_connection_error_mapped(settings: Settings) -> None:
    client = MCPClient(settings)
    with patch("genie_agent.mcp.connection.create_session") as create_session:
        create_session.side_effect = httpx.ConnectError("boom")
        with pytest.raises(MCPConnectionError):
            await client.list_tools(auth_token="jwt-token")


@pytest.mark.asyncio
async def test_timeout_mapped(settings: Settings) -> None:
    client = MCPClient(settings)
    with patch("genie_agent.mcp.connection.create_session") as create_session:
        create_session.side_effect = httpx.ReadTimeout("timeout")
        with pytest.raises(MCPTimeoutError):
            await client.call_tool(name="search_restaurants", arguments={}, auth_token="jwt-token")


@pytest.mark.asyncio
async def test_tool_execution_error_mapped(settings: Settings) -> None:
    session = _make_session()
    session.call_tool.return_value = CallToolResult(
        content=[TextContent(type="text", text="Backend conflict")],
        structuredContent={"message": "Budget exceeded"},
        isError=True,
    )
    client = MCPClient(settings)

    with patch("genie_agent.mcp.connection.create_session") as create_session:
        create_session.return_value = _FakeSessionCM(session)
        with pytest.raises(MCPToolError) as exc:
            await client.call_tool(name="add_to_cart", arguments={"dishId": "1"}, auth_token="jwt")
    assert "Budget exceeded" in str(exc.value)


@pytest.mark.asyncio
async def test_non_idempotent_tool_marked() -> None:
    assert MCPClient.is_non_idempotent_tool("place_order") is True
    assert MCPClient.is_non_idempotent_tool("search_restaurants") is False


@pytest.mark.asyncio
async def test_no_token_leakage_in_sanitized_error(settings: Settings) -> None:
    session = _make_session()
    session.call_tool.return_value = CallToolResult(
        content=[TextContent(type="text", text="Authorization: Bearer eyJsecret.token")],
        isError=True,
    )
    client = MCPClient(settings)

    with patch("genie_agent.mcp.connection.create_session") as create_session:
        create_session.return_value = _FakeSessionCM(session)
        with pytest.raises(MCPToolError) as exc:
            await client.call_tool(name="view_cart", arguments={}, auth_token="jwt")
    assert "eyJsecret" not in str(exc.value)


@pytest.mark.asyncio
async def test_concurrent_requests_use_different_tokens(settings: Settings) -> None:
    tokens_seen: list[str] = []

    async def _list_tools(*_args, **_kwargs):  # type: ignore[no-untyped-def]
        # token is captured via create_session call args; return tools
        return ListToolsResult(tools=[])

    def _create_session(conn):  # type: ignore[no-untyped-def]
        tokens_seen.append(conn["headers"]["Authorization"])
        session = _make_session()
        session.list_tools.side_effect = _list_tools
        return _FakeSessionCM(session)

    client = MCPClient(settings)
    with patch("genie_agent.mcp.connection.create_session", side_effect=_create_session):
        await asyncio.gather(
            client.list_tools(auth_token="token-a"),
            client.list_tools(auth_token="token-b"),
        )

    assert sorted(tokens_seen) == ["Bearer token-a", "Bearer token-b"]


@pytest.mark.asyncio
async def test_call_tool_does_not_retry_non_idempotent_mutation(settings: Settings) -> None:
    session = _make_session()
    session.call_tool.side_effect = httpx.ReadTimeout("timeout")
    client = MCPClient(settings)

    with patch("genie_agent.mcp.connection.create_session") as create_session:
        create_session.return_value = _FakeSessionCM(session)
        with pytest.raises(MCPTimeoutError):
            await client.call_tool(
                name="place_order", arguments={"addressId": "a"}, auth_token="jwt"
            )

    assert session.call_tool.await_count == 1


@pytest.mark.asyncio
async def test_session_closed_after_call(settings: Settings) -> None:
    session = _make_session()
    session.call_tool.return_value = CallToolResult(
        content=[TextContent(type="text", text="ok")],
        structuredContent={"ok": True},
        isError=False,
    )
    events: list[str] = []

    class _CM:
        async def __aenter__(self) -> AsyncMock:
            events.append("enter")
            return session

        async def __aexit__(self, exc_type, exc, tb) -> None:  # type: ignore[no-untyped-def]
            events.append("exit")

    client = MCPClient(settings)
    with patch("genie_agent.mcp.connection.create_session", return_value=_CM()):
        await client.call_tool(name="view_cart", arguments={}, auth_token="jwt")

    assert events == ["enter", "exit"]
