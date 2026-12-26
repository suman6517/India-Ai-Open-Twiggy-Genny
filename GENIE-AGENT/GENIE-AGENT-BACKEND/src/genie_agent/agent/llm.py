"""LLM configuration and factory."""

from __future__ import annotations

import logging
from dataclasses import dataclass
from typing import Any, cast

from langchain.chat_models import init_chat_model
from langchain_core.language_models import BaseChatModel

from genie_agent.config.settings import Settings

logger = logging.getLogger(__name__)


class LLMConfigurationError(ValueError):
    """Raised when LLM configuration is invalid."""


class LLMProviderError(RuntimeError):
    """Raised when the LLM provider call fails safely."""


@dataclass(slots=True)
class LLMSettings:
    """Resolved LLM settings for model creation."""

    provider: str
    model: str
    api_key: str
    base_url: str | None
    temperature: float
    timeout_seconds: int
    max_tokens: int

    @classmethod
    def from_settings(cls, settings: Settings) -> LLMSettings:
        """Build LLM settings from app settings."""
        provider = settings.llm_provider.strip().lower()
        model = settings.llm_model.strip()
        api_key = settings.llm_api_key.strip()
        base_url = (settings.llm_api_base_url or "").strip() or None
        if not provider:
            raise LLMConfigurationError("LLM provider is required")
        if not model:
            raise LLMConfigurationError("LLM model is required")
        if provider == "openai" and not api_key:
            raise LLMConfigurationError("LLM API key is required for OpenAI")
        if settings.llm_timeout_seconds <= 0:
            raise LLMConfigurationError("LLM timeout must be positive")
        if settings.llm_max_tokens <= 0:
            raise LLMConfigurationError("LLM max tokens must be positive")
        return cls(
            provider=provider,
            model=model,
            api_key=api_key,
            base_url=base_url,
            temperature=settings.llm_temperature,
            timeout_seconds=settings.llm_timeout_seconds,
            max_tokens=settings.llm_max_tokens,
        )


def build_chat_model(config: LLMSettings) -> BaseChatModel:
    """Create a chat model from configuration."""
    kwargs: dict[str, Any] = {
        "model": config.model,
        "model_provider": config.provider,
        "temperature": config.temperature,
        "timeout": config.timeout_seconds,
        "max_tokens": config.max_tokens,
    }
    if config.api_key:
        kwargs["api_key"] = config.api_key
    if config.base_url:
        kwargs["base_url"] = config.base_url
    logger.info("llm_model_configured provider=%s model=%s", config.provider, config.model)
    return cast(BaseChatModel, init_chat_model(**kwargs))


def create_chat_model(settings: Settings) -> BaseChatModel:
    """Convenience factory from app settings."""
    return build_chat_model(LLMSettings.from_settings(settings))


def map_provider_error(exc: Exception) -> LLMProviderError:
    """Map provider SDK errors to safe errors without leaking secrets."""
    name = exc.__class__.__name__.lower()
    message = str(exc).lower()
    if "timeout" in name or "timeout" in message:
        return LLMProviderError("LLM request timed out")
    if "ratelimit" in name or "rate limit" in message or "429" in message:
        return LLMProviderError("LLM rate limit exceeded")
    if "auth" in name or "unauthorized" in message or "401" in message or "api key" in message:
        return LLMProviderError("LLM authentication failed")
    if "connection" in name or "connect" in message:
        return LLMProviderError("LLM connection failed")
    return LLMProviderError("LLM provider request failed")


async def invoke_structured(
    model: BaseChatModel,
    *,
    schema: type[Any],
    messages: list[Any],
) -> Any:
    """Invoke model and return validated structured output."""
    structured = model.with_structured_output(schema)
    try:
        return await structured.ainvoke(messages)
    except Exception as exc:  # noqa: BLE001 - provider boundary
        raise map_provider_error(exc) from exc
