"""High-level MCP client wrapper."""

import asyncio
import logging
from dataclasses import dataclass
from typing import Any

import httpx
from mcp import McpError
from mcp.types import CallToolResult

from genie_agent.config.settings import Settings
from genie_agent.mcp.connection import MCPConnectionManager
from genie_agent.mcp.errors import (
    MCPAuthenticationError,
    MCPClientError,
    MCPConnectionError,
    MCPProtocolError,
    MCPTimeoutError,
    MCPToolError,
)
from genie_agent.mcp.tool_registry import MCPToolMetadata, MCPToolRegistry

logger = logging.getLogger(__name__)

_NON_IDEMPOTENT_TOOLS = {
    "add_to_cart",
    "preview_order",
    "place_order",
    "cancel_order",
    "update_preferences",
    "update_allergy_profile",
    "create_address",
    "update_address",
    "set_default_address",
}


@dataclass(slots=True)
class MCPToolCallResult:
    """Normalized tool call result."""

    name: str
    content: list[dict[str, Any]]
    structured_content: dict[str, Any] | None
    is_error: bool


class MCPClient:
    """Async MCP client with per-request authentication."""

    def __init__(
        self,
        settings: Settings,
        *,
        connection_manager: MCPConnectionManager | None = None,
        registry: MCPToolRegistry | None = None,
    ) -> None:
        self._settings = settings
        self._connections = connection_manager or MCPConnectionManager(settings)
        self._registry = registry or MCPToolRegistry()

    @property
    def registry(self) -> MCPToolRegistry:
        """Tool metadata registry."""
        return self._registry

    @property
    def server_url(self) -> str:
        """Configured MCP server URL."""
        return self._connections.server_url

    async def list_tools(self, *, auth_token: str | None) -> list[MCPToolMetadata]:
        """Discover tools from remote MCP server."""
        try:
            async with self._connections.session(auth_token) as session:
                result = await session.list_tools()
        except MCPClientError:
            raise
        except Exception as exc:  # noqa: BLE001 - boundary mapping
            raise _map_exception(exc) from exc

        tools = [
            MCPToolMetadata(
                name=tool.name,
                description=tool.description or "",
                input_schema=dict(tool.inputSchema or {}),
                output_schema=dict(tool.outputSchema) if tool.outputSchema else None,
            )
            for tool in result.tools
        ]
        self._registry.register_many(tools)
        logger.info("mcp_tools_discovered count=%s", len(tools))
        return tools

    async def call_tool(
        self,
        *,
        name: str,
        arguments: dict[str, Any] | None = None,
        auth_token: str | None,
    ) -> MCPToolCallResult:
        """Call a remote MCP tool."""
        if not name.strip():
            raise MCPToolError("Tool name is required", code="invalid_tool_name")
        args = arguments or {}

        try:
            async with self._connections.session(auth_token) as session:
                result = await session.call_tool(name=name, arguments=args)
        except MCPClientError:
            raise
        except Exception as exc:  # noqa: BLE001 - boundary mapping
            raise _map_exception(exc, tool_name=name) from exc

        return _normalize_call_result(name=name, result=result)

    @staticmethod
    def is_non_idempotent_tool(name: str) -> bool:
        """Return True for tools that must not be auto-retried."""
        return name in _NON_IDEMPOTENT_TOOLS


def _normalize_call_result(*, name: str, result: CallToolResult) -> MCPToolCallResult:
    content: list[dict[str, Any]] = []
    for item in result.content:
        if hasattr(item, "model_dump"):
            content.append(item.model_dump(mode="json"))
        else:
            content.append({"type": "unknown", "value": str(item)})

    structured = dict(result.structuredContent) if result.structuredContent else None
    normalized = MCPToolCallResult(
        name=name,
        content=content,
        structured_content=structured,
        is_error=bool(result.isError),
    )
    if normalized.is_error:
        message = _extract_error_message(normalized)
        lowered = message.lower()
        if (
            "authentication required" in lowered
            or "invalid authorization" in lowered
            or "authentication failed" in lowered
        ):
            raise MCPAuthenticationError(message, code="authentication_failed")
        raise MCPToolError(message, code="tool_error")
    return normalized


def _extract_error_message(result: MCPToolCallResult) -> str:
    if result.structured_content:
        for key in ("message", "error", "detail"):
            value = result.structured_content.get(key)
            if isinstance(value, str) and value.strip():
                return _sanitize_message(value)
    for item in result.content:
        text = item.get("text")
        if isinstance(text, str) and text.strip():
            return _sanitize_message(text)
    return f"MCP tool '{result.name}' failed"


def _map_exception(exc: Exception, *, tool_name: str | None = None) -> MCPClientError:
    if isinstance(exc, MCPClientError):
        return exc
    if isinstance(exc, (TimeoutError, asyncio.TimeoutError, httpx.TimeoutException)):
        name = f" for '{tool_name}'" if tool_name else ""
        return MCPTimeoutError(f"MCP request timed out{name}", code="timeout")
    if isinstance(exc, httpx.HTTPStatusError):
        status = exc.response.status_code
        if status in {401, 403}:
            return MCPAuthenticationError("MCP authentication failed", code="authentication_failed")
        return MCPProtocolError(f"MCP HTTP request failed with status {status}", code="http_error")
    if isinstance(exc, httpx.HTTPError):
        return MCPConnectionError("Unable to connect to MCP server", code="connection_error")
    if isinstance(exc, McpError):
        message = _sanitize_message(str(exc))
        lowered = message.lower()
        if "auth" in lowered or "unauthorized" in lowered or "forbidden" in lowered:
            return MCPAuthenticationError(message, code="authentication_failed")
        if "timeout" in lowered:
            return MCPTimeoutError(message, code="timeout")
        if "connect" in lowered:
            return MCPConnectionError(message, code="connection_error")
        return MCPToolError(message, code="mcp_tool_error")
    if isinstance(exc, (ConnectionError, OSError)):
        return MCPConnectionError("Unable to connect to MCP server", code="connection_error")
    return MCPProtocolError("Unexpected MCP client error", code="unexpected_error")


def _sanitize_message(message: str) -> str:
    # Avoid leaking bearer token values if upstream ever echoes them.
    compact = " ".join(message.split())
    lowered = compact.lower()
    if "bearer ey" in lowered or "authorization: bearer" in lowered:
        return "MCP request failed due to authentication or protocol error"
    return compact[:500]
