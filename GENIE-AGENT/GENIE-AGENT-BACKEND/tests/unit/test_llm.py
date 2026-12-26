"""Milestone B tests: LLM integration."""

from __future__ import annotations

from typing import Any

import pytest
from langchain_core.messages import AIMessage
from pydantic import ValidationError

from genie_agent.agent.llm import (
    LLMConfigurationError,
    LLMProviderError,
    LLMSettings,
    invoke_structured,
    map_provider_error,
)
from genie_agent.agent.llm_service import LLMService
from genie_agent.config.settings import Settings
from genie_agent.schemas.agent import ExtractedEntities, IntentExtraction, IntentName


class FakeStructuredModel:
    """Deterministic fake model supporting structured output."""

    def __init__(self, result: Any = None, exc: Exception | None = None) -> None:
        self._result = result
        self._exc = exc
        self.calls: list[list[Any]] = []

    def with_structured_output(self, _schema: type[Any]) -> FakeStructuredModel:
        return self

    async def ainvoke(self, messages: list[Any]) -> Any:
        self.calls.append(messages)
        if self._exc:
            raise self._exc
        return self._result


def test_llm_settings_from_env(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("LLM_PROVIDER", "openai")
    monkeypatch.setenv("LLM_MODEL", "gpt-4o-mini")
    monkeypatch.setenv("LLM_API_KEY", "test-key")
    monkeypatch.setenv("LLM_TEMPERATURE", "0.2")
    monkeypatch.setenv("LLM_TIMEOUT_SECONDS", "15")
    monkeypatch.setenv("LLM_MAX_TOKENS", "256")

    cfg = LLMSettings.from_settings(Settings(_env_file=None))

    assert cfg.provider == "openai"
    assert cfg.model == "gpt-4o-mini"
    assert cfg.api_key == "test-key"
    assert cfg.temperature == 0.2
    assert cfg.timeout_seconds == 15
    assert cfg.max_tokens == 256


def test_missing_openai_api_key_rejected(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("LLM_PROVIDER", "openai")
    monkeypatch.setenv("LLM_API_KEY", "")
    with pytest.raises(LLMConfigurationError):
        LLMSettings.from_settings(Settings(_env_file=None))


def test_invalid_llm_config_rejected(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("LLM_TIMEOUT_SECONDS", "0")
    with pytest.raises(ValidationError):
        Settings(_env_file=None)


def test_structured_output_validation() -> None:
    extraction = IntentExtraction(
        intent=IntentName.DISCOVER_RESTAURANTS,
        confidence=0.9,
        entities=ExtractedEntities(city="Bangalore", dish_name="biryani"),
        missing_information=[],
        requires_clarification=False,
    )
    assert extraction.entities.city == "Bangalore"
    assert extraction.intent == IntentName.DISCOVER_RESTAURANTS


def test_structured_output_rejects_bad_confidence() -> None:
    with pytest.raises(ValidationError):
        IntentExtraction(intent=IntentName.UNKNOWN, confidence=2.0)


@pytest.mark.asyncio
async def test_mock_llm_structured_response() -> None:
    fake = FakeStructuredModel(
        result=IntentExtraction(
            intent=IntentName.VIEW_CART,
            confidence=0.99,
            entities=ExtractedEntities(),
        )
    )
    service = LLMService(model=fake)  # type: ignore[arg-type]
    result = await service.extract(
        schema=IntentExtraction,
        messages=[AIMessage(content="ignored")],
    )
    assert result.intent == IntentName.VIEW_CART
    assert len(fake.calls) == 1


@pytest.mark.asyncio
async def test_provider_timeout_mapped_safely() -> None:
    fake = FakeStructuredModel(exc=TimeoutError("request timed out"))
    with pytest.raises(LLMProviderError) as exc:
        await invoke_structured(fake, schema=IntentExtraction, messages=[])  # type: ignore[arg-type]
    assert "timed out" in str(exc.value).lower()


def test_provider_error_mapping_does_not_leak_secret() -> None:
    err = Exception("401 unauthorized api_key=sk-secret-value")
    mapped = map_provider_error(err)
    assert isinstance(mapped, LLMProviderError)
    assert "sk-secret-value" not in str(mapped)
    assert "authentication" in str(mapped).lower()
