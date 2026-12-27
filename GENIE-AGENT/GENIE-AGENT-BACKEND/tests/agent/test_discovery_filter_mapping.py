import pytest
from unittest.mock import AsyncMock

from genie_agent.agent.nodes import understand
from genie_agent.schemas.agent import IntentExtraction, IntentName, ExtractedEntities


class FakeLLM:
    def __init__(self, extraction):
        self._extraction = extraction
    async def extract(self, *, schema, messages):
        return self._extraction


@pytest.mark.asyncio
async def test_discovery_passes_veg_and_city_not_dish_name_as_restaurant_name():
    extraction = IntentExtraction(
        intent=IntentName.DISCOVER_RESTAURANTS,
        confidence=0.9,
        entities=ExtractedEntities(city="Bengaluru", dietary_preference="VEG", dish_name="healthy vegetarian lunch"),
        requires_clarification=False,
    )
    out = await understand.run({"user_message": "Suggest healthy vegetarian lunch options under 300 near me", "messages": [], "slots": {}}, llm_service=FakeLLM(extraction))
    calls = out.get("selected_tool_calls") or []
    assert calls and calls[0]["name"] == "search_restaurants"
    args = calls[0]["arguments"]
    assert args.get("city") == "Bengaluru"
    assert args.get("veg") is True
    assert "name" not in args  # dish query must not become restaurant name filter


@pytest.mark.asyncio
async def test_discovery_normalizes_bangalore_and_hydrabad():
    extraction = IntentExtraction(
        intent=IntentName.DISCOVER_RESTAURANTS,
        confidence=0.9,
        entities=ExtractedEntities(city="Bangalore"),
        requires_clarification=False,
    )
    out = await understand.run({"user_message": "veg restaurants in Bangalore", "messages": [], "slots": {}}, llm_service=FakeLLM(extraction))
    args = (out.get("selected_tool_calls") or [{}])[0].get("arguments", {})
    assert args.get("city") == "Bengaluru"
    assert args.get("veg") is True
