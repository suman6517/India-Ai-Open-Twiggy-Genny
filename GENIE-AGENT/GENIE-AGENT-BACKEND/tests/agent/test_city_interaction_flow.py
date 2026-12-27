from __future__ import annotations

from typing import Any

import pytest

from genie_agent.agent.llm_service import LLMService
from genie_agent.agent.nodes import understand
from genie_agent.schemas.agent import ExtractedEntities, IntentExtraction, IntentName


class FakeLLM(LLMService):
    def __init__(self, extraction: IntentExtraction) -> None:
        super().__init__(model=object())  # type: ignore[arg-type]
        self._extraction = extraction

    async def extract(self, *, schema: type[Any], messages: list[Any]) -> Any:
        return self._extraction


@pytest.mark.asyncio
async def test_unambiguous_city_misspelling_normalized_and_searched() -> None:
    llm = FakeLLM(IntentExtraction(
        intent=IntentName.DISCOVER_RESTAURANTS,
        confidence=0.9,
        entities=ExtractedEntities(city="Bangalor"),
    ))
    out = await understand.run({
        "user_message": "Find restaurants in Bangalor",
        "messages": [],
        "slots": {},
        "pending_action": None,
        "pending_order_confirmation": None,
        "user_confirmed_order": False,
        "last_tool_results": [],
    }, llm_service=llm)

    assert out.get("pending_interaction") is None
    assert out["slots"]["city"] == "Bengaluru"
    calls = out["selected_tool_calls"]
    assert len(calls) == 1
    assert calls[0]["name"] == "search_restaurants"
    assert calls[0]["arguments"]["city"] == "Bengaluru"


@pytest.mark.asyncio
async def test_ambiguous_city_misspelling_emits_selectable_interaction() -> None:
    # "Bengalorx" is close to Bengaluru but not an unambiguous alias; ask user to select.
    llm = FakeLLM(IntentExtraction(
        intent=IntentName.DISCOVER_RESTAURANTS,
        confidence=0.9,
        entities=ExtractedEntities(city="Bengaloru"),
    ))
    out = await understand.run({
        "user_message": "Find restaurants in Bengaloru",
        "messages": [],
        "slots": {},
        "pending_action": None,
        "pending_order_confirmation": None,
        "user_confirmed_order": False,
        "last_tool_results": [],
    }, llm_service=llm)

    assert out["selected_tool_calls"] == []
    assert "select a supported city" in (out.get("pending_clarification") or "").lower()
    inter = out.get("pending_interaction") or {}
    assert inter.get("kind") == "single_select"
    assert inter.get("context", {}).get("target") == "city"
    labels = [o.get("label") for o in inter.get("options", [])]
    assert "Bengaluru" in labels


@pytest.mark.asyncio
async def test_city_selection_resolves_to_search() -> None:
    interaction = {
        "interaction_id": "city-1",
        "kind": "single_select",
        "prompt": "Which city?",
        "options": [
            {"id": "bengaluru", "label": "Bengaluru", "value": "Bengaluru", "entity_id": "Bengaluru"},
            {"id": "chennai", "label": "Chennai", "value": "Chennai", "entity_id": "Chennai"},
        ],
        "context": {"target": "city", "intent": "discover_restaurants"},
        "allow_text_input": True,
        "expires_at": "2099-01-01T00:00:00+00:00",
    }
    out = await understand.run({
        "user_message": "Bengaluru",
        "messages": [],
        "slots": {},
        "pending_interaction": interaction,
        "interaction_response": {"interaction_id": "city-1", "selected_option_id": "bengaluru"},
        "pending_action": None,
        "pending_order_confirmation": None,
        "user_confirmed_order": False,
        "last_tool_results": [],
    }, llm_service=FakeLLM(IntentExtraction(intent=IntentName.UNKNOWN, confidence=0.1, entities=ExtractedEntities())))

    assert out["pending_interaction"] is None
    assert out["slots"]["city"] == "Bengaluru"
    calls = out["selected_tool_calls"]
    assert len(calls) == 1
    assert calls[0]["name"] == "search_restaurants"
    assert calls[0]["arguments"]["city"] == "Bengaluru"


@pytest.mark.asyncio
async def test_supported_city_normalized_no_false_clarification() -> None:
    llm = FakeLLM(IntentExtraction(
        intent=IntentName.DISCOVER_RESTAURANTS,
        confidence=0.9,
        entities=ExtractedEntities(city="Banglore"),
    ))
    out = await understand.run({
        "user_message": "Find restaurants in Banglore",
        "messages": [],
        "slots": {},
        "pending_action": None,
        "pending_order_confirmation": None,
        "user_confirmed_order": False,
        "last_tool_results": [],
    }, llm_service=llm)

    # Should normalize and proceed to search, not ask clarification
    assert out.get("pending_interaction") is None
    assert out["slots"]["city"] == "Bengaluru"
    calls = out["selected_tool_calls"]
    assert len(calls) == 1
    assert calls[0]["name"] == "search_restaurants"
    assert calls[0]["arguments"]["city"] == "Bengaluru"
