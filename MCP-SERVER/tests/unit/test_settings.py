from __future__ import annotations

import pytest
from pydantic import ValidationError

from mcp_server.config.settings import Settings, load_settings


def test_settings_defaults() -> None:
    settings = Settings(_env_file=None)

    assert settings.host == "127.0.0.1"
    assert settings.port == 8000
    assert settings.path == "/mcp"
    assert settings.stateless_http is False
    assert settings.json_response is False
    assert settings.log_level == "INFO"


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
