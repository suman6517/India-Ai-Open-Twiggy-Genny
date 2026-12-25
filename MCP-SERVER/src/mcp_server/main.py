"""CLI entrypoint for the Twiggy Genie MCP server."""

from __future__ import annotations

from mcp_server.config.settings import Settings, load_settings
from mcp_server.server.app import create_mcp
from mcp_server.utils.logging import configure_logging


def run(settings: Settings) -> None:
    """Run the MCP server with configured Streamable HTTP transport."""

    configure_logging(settings.log_level)
    mcp = create_mcp(settings)
    mcp.run(
        transport="http",
        host=settings.host,
        port=settings.port,
        path=settings.path,
        stateless_http=settings.stateless_http,
        json_response=settings.json_response,
    )


def main() -> None:
    """Load settings and start the server."""

    run(load_settings())


if __name__ == "__main__":
    main()
