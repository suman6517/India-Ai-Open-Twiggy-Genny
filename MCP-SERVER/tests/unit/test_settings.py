from __future__ import annotations

import pytest
from pydantic import ValidationError

from mcp_server.config.settings import Settings, load_settings


def test_settings_defaults() -> None:
    settings = Settings(_env_file=None)

    assert settings.host == "0.0.0.0"
    assert settings.port == 8000
    assert settings.path == "/mcp"
    assert settings.stateless_http is False
    assert settings.json_response is False
    assert settings.log_level == "INFO"
    assert str(settings.backend_base_url) == "http://127.0.0.1:8080/"
    assert settings.backend_timeout_seconds == 10.0
    assert settings.backend_max_connections == 100
    assert settings.backend_max_keepalive_connections == 20


def test_settings_load_from_environment(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("MCP_HOST", "0.0.0.0")
    monkeypatch.setenv("MCP_PORT", "9001")
    monkeypatch.setenv("MCP_PATH", "mcp")
    monkeypatch.setenv("MCP_STATELESS_HTTP", "true")
    monkeypatch.setenv("MCP_JSON_RESPONSE", "1")
    monkeypatch.setenv("MCP_LOG_LEVEL", "debug")

    settings = load_settings()

    assert settings.host == "0.0.0.0"
    assert settings.port == 9001
    assert settings.path == "/mcp"
    assert settings.stateless_http is True
    assert settings.json_response is True
    assert settings.log_level == "DEBUG"


def test_settings_rejects_invalid_port(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("MCP_PORT", "70000")

    with pytest.raises(ValidationError):
        load_settings()


def test_settings_rejects_invalid_log_level(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("MCP_LOG_LEVEL", "verbose")

    with pytest.raises(ValidationError):
        load_settings()


def test_settings_load_backend_settings_from_environment(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("MCP_BACKEND_BASE_URL", "http://backend.local:9000")
    monkeypatch.setenv("MCP_BACKEND_TIMEOUT_SECONDS", "5.5")
    monkeypatch.setenv("MCP_BACKEND_MAX_CONNECTIONS", "50")
    monkeypatch.setenv("MCP_BACKEND_MAX_KEEPALIVE_CONNECTIONS", "10")

    settings = load_settings()

    assert str(settings.backend_base_url) == "http://backend.local:9000/"
    assert settings.backend_timeout_seconds == 5.5
    assert settings.backend_max_connections == 50
    assert settings.backend_max_keepalive_connections == 10


def test_settings_supports_render_port_env_alias(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.delenv("MCP_PORT", raising=False)
    monkeypatch.setenv("PORT", "10000")

    settings = load_settings()

    assert settings.port == 10000


def test_settings_supports_spring_boot_base_url_alias(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.delenv("MCP_BACKEND_BASE_URL", raising=False)
    monkeypatch.setenv("SPRING_BOOT_BASE_URL", "https://twiggy-backend.onrender.com")

    settings = load_settings()

    assert str(settings.backend_base_url) == "https://twiggy-backend.onrender.com/"
