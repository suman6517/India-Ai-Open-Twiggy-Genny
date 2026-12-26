"""Live MCP integration tests (skipped when MCP server is unavailable)."""

from __future__ import annotations

import os
import socket

import pytest

from genie_agent.config.settings import Settings
from genie_agent.mcp.client import MCPClient


def _server_reachable(url: str) -> bool:
    # quick TCP probe
    try:
        from urllib.parse import urlparse

        parsed = urlparse(url)
        host = parsed.hostname or "127.0.0.1"
        port = parsed.port or (443 if parsed.scheme == "https" else 80)
        with socket.create_connection((host, port), timeout=1):
            return True
    except OSError:
        return False


@pytest.mark.asyncio
async def test_live_mcp_tool_discovery() -> None:
    url = os.getenv("MCP_SERVER_URL", "http://127.0.0.1:8000/mcp")
    if not _server_reachable(url):
        pytest.skip(f"MCP server not reachable at {url}")

    settings = Settings(_env_file=None, mcp_server_url=url)
    client = MCPClient(settings)
    # MCP server currently enforces auth on tool calls, not list_tools; token is
    # still propagated by our client as required.
    tools = await client.list_tools(auth_token="phase2-live-discovery-token")
    names = {t.name for t in tools}

    expected = {
        "search_restaurants",
        "get_menu",
        "add_to_cart",
        "view_cart",
        "preview_order",
        "place_order",
        "track_order",
        "cancel_order",
    }
    assert expected.issubset(names)
    assert len(names) >= len(expected)
