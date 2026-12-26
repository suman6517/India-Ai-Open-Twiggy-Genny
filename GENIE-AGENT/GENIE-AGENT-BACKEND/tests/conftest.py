"""Test fixtures."""

import pytest
from fastapi.testclient import TestClient

from genie_agent.config.settings import Settings, clear_settings_cache
from genie_agent.main import create_app


@pytest.fixture(autouse=True)
def _clear_settings_cache() -> None:
    clear_settings_cache()
    yield
    clear_settings_cache()


@pytest.fixture
def settings() -> Settings:
    """Provide default settings for tests."""
    return Settings(_env_file=None)


@pytest.fixture
def client(settings: Settings) -> TestClient:
    """Provide test client with explicit settings."""
    return TestClient(create_app(settings))
