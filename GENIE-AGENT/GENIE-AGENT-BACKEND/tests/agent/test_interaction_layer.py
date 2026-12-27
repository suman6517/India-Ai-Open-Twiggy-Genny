from __future__ import annotations

from typing import Any

import pytest

from genie_agent.agent.llm_service import LLMService
from genie_agent.agent.nodes import understand
from genie_agent.schemas.agent import ExtractedEntities, IntentExtraction, IntentName


class FakeLLM(LLMService):
    def __init__(self) -> None:
        super().__init__(model=object())  # type: ignore[arg-type]

    async def extract(self, *, schema: type[Any], messages: list[Any]) -> Any:
        return IntentExtraction(
            intent=IntentName.DISCOVER_RESTAURANTS,
            confidence=0.9,
            entities=ExtractedEntities(city="Banglore"),
        )


@pytest.mark.asyncio
async def test_banglore_normalized_to_bengaluru() -> None:
    out = await understand.run({"user_message": "Find restaurants in Banglore", "messages": [], "slots": {}}, llm_service=FakeLLM())
    assert out["slots"]["city"] == "Bengaluru"
    calls = out.get("selected_tool_calls") or []
    assert calls[0]["name"] == "search_restaurants"
    assert calls[0]["arguments"]["city"] == "Bengaluru"


@pytest.mark.asyncio
async def test_address_confirmation_emits_interaction() -> None:
    class UnknownLLM(LLMService):
        def __init__(self) -> None:
            super().__init__(model=object())  # type: ignore[arg-type]
        async def extract(self, *, schema: type[Any], messages: list[Any]) -> Any:
            return IntentExtraction(intent=IntentName.UNKNOWN, confidence=0.4, entities=ExtractedEntities())

    msg = "My address is Flat 302, ABC Apartments, Salt Lake Sector V, Kolkata, West Bengal, 700091. Save this address."
    out = await understand.run({"user_message": msg, "messages": [], "slots": {}}, llm_service=UnknownLLM())
    interaction = out.get("pending_interaction")
    assert interaction is not None
    assert interaction["kind"] == "confirmation"
    assert interaction["pending_action"]["action"] == "create_address"
    assert interaction["allow_text_input"] is True
    assert any(o["value"] == "yes" for o in interaction["options"])


class KolkataLLM(LLMService):
    def __init__(self) -> None:
        super().__init__(model=object())  # type: ignore[arg-type]

    async def extract(self, *, schema: type[Any], messages: list[Any]) -> Any:
        return IntentExtraction(intent=IntentName.DISCOVER_RESTAURANTS, confidence=0.9, entities=ExtractedEntities(city="Kolkatta"))


@pytest.mark.asyncio
async def test_kolkatta_normalized_to_kolkata() -> None:
    out = await understand.run({"user_message": "Find restaurants in Kolkatta", "messages": [], "slots": {}}, llm_service=KolkataLLM())
    assert out["slots"]["city"] == "Kolkata"
