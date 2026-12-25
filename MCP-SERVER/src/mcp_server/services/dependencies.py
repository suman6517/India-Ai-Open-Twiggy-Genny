"""Dependency helpers for MCP tool execution."""

from __future__ import annotations

from fastmcp import Context

from mcp_server.clients.backend_client import BackendApiClient


def get_backend_client(ctx: Context) -> BackendApiClient:
    """Return the process-scoped backend client from the FastMCP lifespan context."""

    lifespan_context = ctx.lifespan_context
    if not isinstance(lifespan_context, dict):
        raise RuntimeError("MCP lifespan context is unavailable")

    client = lifespan_context.get("backend_client")
    if not isinstance(client, BackendApiClient):
        raise RuntimeError("Backend API client is not configured")
    return client
