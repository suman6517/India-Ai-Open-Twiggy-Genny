"""MCP client wrapper (scaffold)."""


class MCPClient:
    """Placeholder MCP client."""

    async def list_tools(self) -> list[object]:
        """List tools from remote MCP server (not implemented)."""
        raise NotImplementedError

    async def call_tool(self, name: str, arguments: dict[str, object]) -> object:
        """Call a remote MCP tool (not implemented)."""
        raise NotImplementedError
