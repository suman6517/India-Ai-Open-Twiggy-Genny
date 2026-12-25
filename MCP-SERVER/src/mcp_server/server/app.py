"""FastMCP server application factory."""

from __future__ import annotations

import logging
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastmcp import FastMCP

from mcp_server.config.settings import Settings

logger = logging.getLogger(__name__)

SERVER_NAME = "twiggy-genie-mcp"
SERVER_INSTRUCTIONS = (
    "Twiggy Genie MCP server foundation. Business tools are registered separately. "
    "Never expose credentials, JWTs, or Authorization headers in logs or tool output."
)


@asynccontextmanager
async def app_lifespan(_server: FastMCP) -> AsyncIterator[dict[str, object]]:
    """Manage application startup and shutdown resources."""

    logger.info("mcp_server_startup")
    try:
        yield {"status": "ready"}
    finally:
        logger.info("mcp_server_shutdown")


def create_mcp(settings: Settings) -> FastMCP:
    """Create and configure the FastMCP server instance.

    The settings argument is accepted for dependency injection and future
    server composition. Transport binding is configured by the CLI entrypoint.
    """

    _ = settings
    return FastMCP(
        name=SERVER_NAME,
        instructions=SERVER_INSTRUCTIONS,
        lifespan=app_lifespan,
    )
