"""LLM service wrapper."""

from __future__ import annotations

from typing import Any

from langchain_core.language_models import BaseChatModel

from genie_agent.agent.llm import LLMSettings, build_chat_model, invoke_structured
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
