"""FastAPI application entry point."""

import logging
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from genie_agent.api.errors import register_exception_handlers
from genie_agent.api.routes.auth import eval_router
from genie_agent.api.routes.auth import router as auth_router
from genie_agent.api.routes.chat import router as chat_router
from genie_agent.api.routes.cart import router as cart_router
from genie_agent.api.routes.health import router as health_router
from genie_agent.config.settings import Settings, get_settings
from genie_agent.db.postgres import close_database_resources, create_database_resources
from genie_agent.services.auth_service import AuthService
from genie_agent.services.session_crypto import SessionCrypto
from genie_agent.services.session_store import AuthSessionStore
from genie_agent.services.spring_auth_client import SpringAuthClient
from genie_agent.utils.logging import configure_logging


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    """Application lifespan: settings/resources init and cleanup."""
    settings: Settings = app.state.settings
    logger = logging.getLogger(__name__)
    logger.info("application_startup app_name=%s env=%s", settings.app_name, settings.app_env)

    app.state.spring_auth_client = SpringAuthClient(
        base_url=settings.spring_boot_base_url, timeout_seconds=10
    )
    app.state.session_store = None
    app.state.auth_service = None
    app.state.db_resources = None
    app.state.db_pool = None
    app.state.checkpointer = None

    # Default safe in-memory session store (used when DB is disabled or unavailable).
    crypto = (
        SessionCrypto(settings.auth_session_encryption_key)
        if settings.auth_session_encryption_key
        else None
    )
    if crypto is not None:
        memory_store = AuthSessionStore(
            crypto=crypto, ttl_seconds=settings.auth_session_ttl_seconds
        )
        app.state.session_store = memory_store
        app.state.auth_service = AuthService(
            spring_client=app.state.spring_auth_client, session_store=memory_store
        )

    if settings.db_init_on_startup:
        try:
            db = await create_database_resources(settings)
            app.state.db_resources = db
            app.state.db_pool = db.pool
            app.state.checkpointer = db.checkpointer
            if crypto is not None:
                from genie_agent.db.repositories.auth_sessions import AuthSessionRepository
                from genie_agent.services.db_session_store import DBSessionStore

                db_store = DBSessionStore(
                    pool=db.pool,
                    schema=settings.db_schema,
                    crypto=crypto,
                    ttl_seconds=settings.auth_session_ttl_seconds,
                    repository=AuthSessionRepository(schema=settings.db_schema),
                )
                app.state.session_store = db_store
                app.state.auth_service = AuthService(
                    spring_client=app.state.spring_auth_client, session_store=db_store
                )
        except Exception:
            logger.exception("db_init_failed_falling_back_to_memory_checkpointer")
            from langgraph.checkpoint.memory import MemorySaver

            app.state.db_resources = None
            app.state.db_pool = None
            app.state.checkpointer = MemorySaver()
            # Keep valid in-memory session store/auth service (already configured above).
    else:
        # DB disabled: in-process checkpointer only; never reference db resources.
        from langgraph.checkpoint.memory import MemorySaver

        app.state.checkpointer = MemorySaver()

    try:
        yield
    finally:
        await close_database_resources(app.state.db_resources)
        logger.info("application_shutdown app_name=%s", settings.app_name)


def create_app(settings: Settings | None = None) -> FastAPI:
    """Create and configure the FastAPI app."""
    resolved = settings or get_settings()
    configure_logging(resolved.log_level)

    app = FastAPI(title="Genie Agent Backend", version="0.1.0", lifespan=lifespan)
    app.state.settings = resolved
    register_exception_handlers(app)

    origins = [o.strip() for o in resolved.cors_allow_origins.split(",") if o.strip()]
    if origins:
        app.add_middleware(
            CORSMiddleware,
            allow_origins=origins,
            allow_credentials=False,
            allow_methods=["GET", "POST", "DELETE", "OPTIONS"],
            allow_headers=["Authorization", "Content-Type", "Accept"],
        )

    app.include_router(health_router)
    app.include_router(auth_router, prefix="/api/v1")
    app.include_router(eval_router, prefix="/api")
    app.include_router(chat_router, prefix="/api/v1")
    app.include_router(cart_router, prefix="/api/v1")
    return app


app = create_app()


def run() -> None:
    """Run dev server."""
    import os

    import uvicorn

    settings = get_settings()
    port = int(os.environ.get("PORT", str(settings.app_port)))
    host = os.environ.get("APP_HOST", settings.app_host)
    uvicorn.run("genie_agent.main:app", host=host, port=port, reload=False)
