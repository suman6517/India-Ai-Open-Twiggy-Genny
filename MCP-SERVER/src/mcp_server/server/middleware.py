"""Server middleware for request-scoped authentication context."""

from __future__ import annotations

from typing import TYPE_CHECKING

import mcp.types as mt
from fastmcp.server.dependencies import get_http_headers
from fastmcp.server.middleware import CallNext, Middleware, MiddlewareContext

from mcp_server.services.auth_context import (
    extract_bearer_token,
    reset_current_bearer_token,
    set_current_bearer_token,
)

if TYPE_CHECKING:
    from fastmcp.tools import ToolResult


class AuthContextMiddleware(Middleware):
    """Extract bearer auth from HTTP request and bind it to the request context."""

    async def on_call_tool(
        self,
        context: MiddlewareContext[mt.CallToolRequestParams],
        call_next: CallNext[mt.CallToolRequestParams, ToolResult],
    ) -> ToolResult:
        headers = get_http_headers(include={"authorization"})
        token = extract_bearer_token(headers)
        token_state = set_current_bearer_token(token)
        try:
            return await call_next(context)
        finally:
            reset_current_bearer_token(token_state)
