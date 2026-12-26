"""LLM service wrapper."""

from __future__ import annotations

from typing import Any

from langchain_core.language_models import BaseChatModel
from langchain_core.messages import BaseMessage

from genie_agent.agent.llm import (
    LLMSettings,
    build_chat_model,
    invoke_structured,
    map_provider_error,
)
from genie_agent.config.settings import Settings


class LLMService:
    """Small DI-friendly LLM service."""

    def __init__(self, model: BaseChatModel) -> None:
        self._model = model

    @property
    def model(self) -> BaseChatModel:
        """Underlying chat model."""
        return self._model

    @classmethod
    def from_settings(cls, settings: Settings) -> LLMService:
        """Create service from application settings."""
        config = LLMSettings.from_settings(settings)
        return cls(build_chat_model(config))

    async def extract(self, *, schema: type[Any], messages: list[Any]) -> Any:
        """Run structured extraction."""
        return await invoke_structured(self._model, schema=schema, messages=messages)

    async def complete_text(self, messages: list[BaseMessage]) -> str:
        """Generate plain text response."""
        try:
            result = await self._model.ainvoke(messages)
        except Exception as exc:  # noqa: BLE001 - provider boundary
            raise map_provider_error(exc) from exc
        content = result.content
        if isinstance(content, str):
            return content.strip()
        if isinstance(content, list):
            parts = [
                str(item.get("text", "")) if isinstance(item, dict) else str(item)
                for item in content
            ]
            return "".join(parts).strip()
        return str(content).strip()
