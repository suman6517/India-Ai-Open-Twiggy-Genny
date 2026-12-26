"""Settings tests."""

import pytest
from pydantic import ValidationError

from genie_agent.config.settings import Settings


def test_settings_defaults() -> None:
    settings = Settings(_env_file=None)
    assert settings.app_name == "genie-agent-backend"
    assert settings.app_port == 8001
    assert settings.mcp_server_url == "http://127.0.0.1:8000/mcp"
    assert settings.log_level == "INFO"


def test_settings_load_from_env(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("APP_NAME", "genie-test")
    monkeypatch.setenv("APP_PORT", "9000")
    monkeypatch.setenv("LOG_LEVEL", "debug")
    monkeypatch.setenv("MCP_SERVER_URL", "https://mcp.example.com/mcp")

    settings = Settings(_env_file=None)

    assert settings.app_name == "genie-test"
    assert settings.app_port == 9000
    assert settings.log_level == "DEBUG"
    assert settings.mcp_server_url == "https://mcp.example.com/mcp"


def test_settings_invalid_port_raises(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("APP_PORT", "99999")
    with pytest.raises(ValidationError):
        Settings(_env_file=None)


def test_settings_invalid_log_level_raises(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("LOG_LEVEL", "LOUD")
    with pytest.raises(ValidationError):
        Settings(_env_file=None)


def test_settings_invalid_mcp_url_raises(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("MCP_SERVER_URL", "ftp://bad.example/mcp")
    with pytest.raises(ValidationError):
        Settings(_env_file=None)


def test_settings_missing_required_value_raises(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("APP_NAME", "")
    with pytest.raises(ValidationError):
        Settings(_env_file=None)
