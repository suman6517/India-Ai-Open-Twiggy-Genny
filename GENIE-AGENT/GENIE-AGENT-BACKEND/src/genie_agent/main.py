"""FastAPI application entrypoint."""

import logging
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastapi import FastAPI

from genie_agent.api.errors import register_exception_handlers
from genie_agent.api.routes.health import router as health_router
from genie_agent.config.settings import Settings, get_settings
from genie_agent.utils.logging import configure_logging

logger = logging.getLogger(__name__)


@asynccontextmanager
async def app_lifespan(app: FastAPI) -> AsyncIterator[None]:
    """Manage application startup and shutdown."""
    settings: Settings = app.state.settings
    logger.info("app_startup app_name=%s env=%s", settings.app_name, settings.app_env)
    try:
        yield
    finally:
        logger.info("app_shutdown app_name=%s", settings.app_name)


def create_app(settings: Settings | None = None) -> FastAPI:
    """Create FastAPI app."""
    resolved = settings or get_settings()
    configure_logging(resolved.log_level)

    app = FastAPI(title=resolved.app_name, lifespan=app_lifespan)
    app.state.settings = resolved
    register_exception_handlers(app)
    app.include_router(health_router)
    return app


app = create_app()


def run() -> None:
    """Run development server."""
    import uvicorn

    settings = get_settings()
    uvicorn.run(
        "genie_agent.main:app",
        host=settings.app_host,
        port=settings.app_port,
        reload=False,
    )
