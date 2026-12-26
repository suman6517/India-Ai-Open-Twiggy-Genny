"""FastAPI application entry point."""

from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastapi import FastAPI

from genie_agent.api.errors import register_exception_handlers
from genie_agent.api.routes.auth import eval_router
from genie_agent.api.routes.auth import router as auth_router
from genie_agent.api.routes.chat import router as chat_router
from genie_agent.api.routes.health import router as health_router
from genie_agent.config.settings import Settings, get_settings
from genie_agent.utils.logging import configure_logging


@asynccontextmanager
async def lifespan(_app: FastAPI) -> AsyncIterator[None]:
    """Application lifespan scaffold."""
    settings = get_settings()
    import logging

    logger = logging.getLogger(__name__)
    logger.info("application_startup app_name=%s env=%s", settings.app_name, settings.app_env)
    yield
    logger.info("application_shutdown app_name=%s", settings.app_name)


def create_app(settings: Settings | None = None) -> FastAPI:
    """Create and configure the FastAPI app."""
    resolved = settings or get_settings()
    configure_logging(resolved.log_level)

    app = FastAPI(title="Genie Agent Backend", version="0.1.0", lifespan=lifespan)
    app.state.settings = resolved
    register_exception_handlers(app)
    app.include_router(health_router)
    app.include_router(auth_router, prefix="/api/v1")
    app.include_router(eval_router, prefix="/api")
    app.include_router(chat_router, prefix="/api/v1")
    return app


app = create_app()


def run() -> None:
    """Run dev server."""
    import uvicorn

    settings = get_settings()
    uvicorn.run(
        "genie_agent.main:app", host=settings.app_host, port=settings.app_port, reload=False
    )
