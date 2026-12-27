"""Application settings loaded from environment variables."""

from typing import Literal

from pydantic import AliasChoices, Field, HttpUrl, field_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

LogLevel = Literal["CRITICAL", "ERROR", "WARNING", "INFO", "DEBUG"]


class Settings(BaseSettings):
    """Runtime configuration for the MCP server.

    Environment variables use the ``MCP_`` prefix. For example, ``MCP_HOST``
    configures the bind host. Deployment aliases are supported where noted.
    """

    model_config = SettingsConfigDict(
        env_prefix="MCP_",
        case_sensitive=False,
        extra="ignore",
    )

    host: str = Field(
        default="0.0.0.0",  # noqa: S104 - intended for container/Render deployment; override via MCP_HOST if needed
        min_length=1,
        description="Host interface to bind.",
    )
    port: int = Field(
        default=8000,
        ge=1,
        le=65535,
        validation_alias=AliasChoices("MCP_PORT", "PORT"),
        description="TCP port to bind. Supports Render's PORT env var.",
    )
    path: str = Field(default="/mcp", min_length=1, description="Streamable HTTP endpoint path.")
    stateless_http: bool = Field(
        default=False,
        description="Enable stateless Streamable HTTP mode.",
    )
    json_response: bool = Field(
        default=False,
        description="Use JSON responses for Streamable HTTP.",
    )
    log_level: LogLevel = Field(default="INFO", description="Application log level.")
    backend_base_url: HttpUrl = Field(
        default=HttpUrl("http://127.0.0.1:8080"),
        validation_alias=AliasChoices("MCP_BACKEND_BASE_URL", "SPRING_BOOT_BASE_URL"),
        description="Base URL for the Twiggy Genie Spring Boot backend.",
    )
    backend_timeout_seconds: float = Field(
        default=10.0,
        gt=0.0,
        description="HTTP timeout (seconds) for backend requests.",
    )
    backend_max_connections: int = Field(
        default=100,
        ge=1,
        description="Maximum HTTP connections in the backend client pool.",
    )
    backend_max_keepalive_connections: int = Field(
        default=20,
        ge=0,
        description="Maximum keep-alive connections in the backend client pool.",
    )

    @field_validator("path")
    @classmethod
    def normalize_path(cls, value: str) -> str:
        """Ensure the MCP path is absolute."""

        normalized = value.strip()
        if not normalized.startswith("/"):
            normalized = f"/{normalized}"
        return normalized

    @field_validator("log_level", mode="before")
    @classmethod
    def normalize_log_level(cls, value: object) -> object:
        """Accept case-insensitive log level names."""

        if isinstance(value, str):
            return value.strip().upper()
        return value


def load_settings() -> Settings:
    """Load settings from the environment."""

    return Settings()
