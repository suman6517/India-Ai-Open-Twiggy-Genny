"""MCP integration errors."""


class MCPClientError(Exception):
    """Base error for MCP client failures."""

    def __init__(self, message: str, *, code: str = "mcp_error") -> None:
        super().__init__(message)
        self.message = message
        self.code = code


class MCPAuthenticationError(MCPClientError):
    """Missing or invalid authentication."""


class MCPConnectionError(MCPClientError):
    """MCP server unreachable or connection failed."""


class MCPTimeoutError(MCPClientError):
    """MCP request timed out."""


class MCPToolError(MCPClientError):
    """Tool execution failed on MCP/server side."""


class MCPProtocolError(MCPClientError):
    """Unexpected MCP protocol/response issue."""
