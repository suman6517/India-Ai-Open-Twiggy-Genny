"""FastAPI dependencies (scaffold)."""

from genie_agent.config.settings import Settings, get_settings


def get_app_settings() -> Settings:
    """Provide application settings."""
    return get_settings()
