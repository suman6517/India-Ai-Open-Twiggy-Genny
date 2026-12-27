"""Application settings."""

from functools import lru_cache
from typing import Literal

from pydantic import Field, field_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

LogLevel = Literal["CRITICAL", "ERROR", "WARNING", "INFO", "DEBUG"]


class Settings(BaseSettings):
    """Runtime configuration loaded from environment variables."""

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
        case_sensitive=False,
    )

    app_env: str = Field(default="development", min_length=1)
    app_name: str = Field(default="genie-agent-backend", min_length=1)
    app_host: str = Field(default="127.0.0.1", min_length=1)
    app_port: int = Field(default=8001, ge=1, le=65535)
    log_level: LogLevel = Field(default="INFO")
    cors_allow_origins: str = Field(
        default="http://localhost:3000,http://127.0.0.1:3000,http://localhost:5173,http://127.0.0.1:5173",
        min_length=0,
    )

    llm_provider: str = Field(default="openai", min_length=1)
    llm_model: str = Field(default="gpt-4o-mini", min_length=1)
    llm_api_key: str = Field(default="", repr=False)
    llm_api_base_url: str | None = Field(default=None)
    llm_temperature: float = Field(default=0.0, ge=0.0, le=2.0)
    llm_timeout_seconds: int = Field(default=30, gt=0)
    llm_max_tokens: int = Field(default=800, gt=0)

    mcp_server_url: str = Field(default="http://127.0.0.1:8000/mcp", min_length=1)
    mcp_transport: str = Field(default="streamable_http", min_length=1)
    mcp_timeout_seconds: int = Field(default=30, gt=0)
    mcp_connect_timeout_seconds: int = Field(default=10, gt=0)

    spring_boot_base_url: str = Field(default="http://127.0.0.1:8080", min_length=1)
    auth_session_encryption_key: str = Field(default="", repr=False)
    auth_session_ttl_seconds: int = Field(default=86400, gt=0)

    database_url: str = Field(
        default="postgresql://genie_agent:replace-me@127.0.0.1:5432/genie_agent_state",
        min_length=1,
    )
    db_schema: str = Field(default="genie_agent", min_length=1)
    db_pool_min_size: int = Field(default=1, ge=1)
    db_pool_max_size: int = Field(default=10, ge=1)
    db_pool_timeout_seconds: int = Field(default=10, gt=0)
    db_init_on_startup: bool = Field(default=False)
    # LangGraph PostgresSaver (installed) does not support custom table prefix; compat only.
    langgraph_checkpoint_schema: str = Field(default="genie_agent", min_length=1)
    langgraph_checkpoint_table_prefix: str = Field(default="genie_agent", min_length=1)

    conversation_history_max_messages: int = Field(default=20, gt=0)
    request_timeout_seconds: int = Field(default=60, gt=0)
    order_confirmation_threshold_inr: int = Field(default=2000, ge=0)

    @field_validator("log_level", mode="before")
    @classmethod
    def normalize_log_level(cls, value: object) -> object:
        """Accept case-insensitive log level names."""
        if isinstance(value, str):
            return value.strip().upper()
        return value

    @field_validator("mcp_server_url")
    @classmethod
    def validate_mcp_server_url(cls, value: str) -> str:
        """Ensure MCP server URL is an HTTP(S) URL."""
        normalized = value.strip()
        if not normalized.startswith(("http://", "https://")):
            raise ValueError("mcp_server_url must start with http:// or https://")
        return normalized


@lru_cache(maxsize=1)
def get_settings() -> Settings:
    """Load and cache settings."""
    return Settings()


def clear_settings_cache() -> None:
    """Clear cached settings (used by tests)."""
    get_settings.cache_clear()
