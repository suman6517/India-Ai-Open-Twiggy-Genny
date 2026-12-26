"""MCP connection lifecycle and session creation."""

from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from typing import Any

from langchain_mcp_adapters.sessions import StreamableHttpConnection, create_session
from mcp import ClientSession

from genie_agent.config.settings import Settings
from genie_agent.mcp.errors import MCPAuthenticationError


class MCPConnectionManager:
    """Creates request-scoped MCP sessions.

    The manager stores only configuration. Authentication tokens are supplied per
    call and never stored as mutable shared state.
    """

    def __init__(self, settings: Settings) -> None:
        self._url = settings.mcp_server_url
        self._timeout_seconds = float(settings.mcp_timeout_seconds)
        self._connect_timeout_seconds = float(settings.mcp_connect_timeout_seconds)

    @property
    def server_url(self) -> str:
        """Configured MCP server URL."""
        return self._url

    def build_connection(self, auth_token: str | None) -> StreamableHttpConnection:
        """Build a per-request connection config with bearer auth."""
        token = (auth_token or "").strip()
        if not token:
            raise MCPAuthenticationError(
                "Missing bearer token for MCP request",
                code="missing_auth_token",
            )

        headers: dict[str, Any] = {"Authorization": f"Bearer {token}"}
        return {
            "transport": "streamable_http",
            "url": self._url,
            "headers": headers,
            "timeout": self._timeout_seconds,
            "sse_read_timeout": self._timeout_seconds,
        }

    @asynccontextmanager
    async def session(self, auth_token: str | None) -> AsyncIterator[ClientSession]:
        """Open and initialize an MCP session for the current request."""
        connection = self.build_connection(auth_token)
        async with create_session(connection) as session:
            await session.initialize()
            yield session
