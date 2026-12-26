from __future__ import annotations

from typing import Any
from unittest.mock import AsyncMock

import pytest

from genie_agent.agent.llm_service import LLMService
from genie_agent.agent.nodes import execute_tools, understand
from genie_agent.mcp.client import MCPClient, MCPToolCallResult
from genie_agent.mcp.tool_registry import MCPToolMetadata, MCPToolRegistry
from genie_agent.schemas.agent import ExtractedEntities, IntentExtraction, IntentName


class FakeLLM(LLMService):
    def __init__(
        self,
        intent: IntentName = IntentName.UNKNOWN,
        restaurant_name: str | None = None,
        city: str | None = None,
    ):
        super().__init__(model=object())  # type: ignore[arg-type]
        self._intent = intent
        self._name = restaurant_name
        self._city = city

    async def extract(self, *, schema: type[Any], messages: list[Any]) -> Any:
        return IntentExtraction(
            intent=self._intent,
            confidence=0.9 if self._intent != IntentName.UNKNOWN else 0.4,
            entities=ExtractedEntities(restaurant_name=self._name, city=self._city),
        )


def _client() -> MCPClient:
    reg = MCPToolRegistry()
    reg.register_many(
        [
            MCPToolMetadata(
                name="search_restaurants",
                description="",
                input_schema={
                    "type": "object",
                    "properties": {"name": {"type": "string"}, "city": {"type": "string"}},
                },
            ),
            MCPToolMetadata(
                name="get_restaurant_details",
                description="",
                input_schema={
                    "type": "object",
                    "properties": {"restaurantId": {"type": "string"}},
                    "required": ["restaurantId"],
                },
            ),
            MCPToolMetadata(
                name="get_menu",
                description="",
                input_schema={
                    "type": "object",
                    "properties": {"restaurantId": {"type": "string"}},
                    "required": ["restaurantId"],
                },
            ),
        ]
    )
    c = AsyncMock(spec=MCPClient)
    c.registry = reg
    c.list_tools = AsyncMock(return_value=reg.all_tools())
    c.is_non_idempotent_tool = MCPClient.is_non_idempotent_tool
    return c


def _cfg() -> dict[str, Any]:
    return {"configurable": {"auth_token": "t1"}}


@pytest.mark.asyncio
async def test_restaurant_details_intent_by_name_proposes_search_then_followup() -> None:
    llm = FakeLLM(IntentName.UNKNOWN, restaurant_name="Chaat Hub 1", city="Bengaluru")
    out = await understand.run(
        {
            "user_message": "Give me the exact address of Chaat Hub 1 in Bengaluru",
            "messages": [],
            "slots": {},
        },
        llm_service=llm,
    )
    assert out["intent"] == "get_restaurant_details"
    assert out["selected_tool_calls"][0]["name"] == "search_restaurants"
    assert out["selected_tool_calls"][0]["arguments"]["name"] == "Chaat Hub 1"

    c = _client()
    c.call_tool = AsyncMock(
        side_effect=[
            MCPToolCallResult(
                name="search_restaurants",
                content=[],
                structured_content={
                    "restaurants": [{"id": "r1", "name": "Chaat Hub 1", "city": "Bengaluru"}]
                },
                is_error=False,
            ),
            MCPToolCallResult(
                name="get_restaurant_details",
                content=[],
                structured_content={
                    "restaurant": {"id": "r1", "name": "Chaat Hub 1", "city": "Bengaluru"}
                },
                is_error=False,
            ),
        ]
    )
    state = {
        "user_message": "Give me the exact address of Chaat Hub 1 in Bengaluru",
        "selected_tool_calls": out["selected_tool_calls"],
        "tool_iterations": 0,
        "tool_results": [],
        "slots": {**out.get("slots", {}), "pending_restaurant_details": {"requested": True}},
    }
    res = await execute_tools.run(state, mcp_client=c, config=_cfg())
    names = [r["name"] for r in res["tool_results"]]
    assert names == ["search_restaurants", "get_restaurant_details"]
    assert res["slots"]["selected_restaurant_id"] == "r1"
    assert "does not currently provide exact street address" in (res.get("response") or "")


@pytest.mark.asyncio
async def test_first_restaurant_details_uses_candidate() -> None:
    llm = FakeLLM(IntentName.UNKNOWN)
    slots = {"restaurant_candidates": [{"id": "r1", "name": "A"}, {"id": "r2", "name": "B"}]}
    out = await understand.run(
        {
            "user_message": "Show me the details of the first restaurant",
            "messages": [],
            "slots": slots,
        },
        llm_service=llm,
    )
    assert out["intent"] == "get_restaurant_details"
    assert out["selected_tool_calls"][0]["name"] == "get_restaurant_details"
    assert out["selected_tool_calls"][0]["arguments"] == {"restaurantId": "r1"}


@pytest.mark.asyncio
async def test_second_restaurant_details_uses_candidate() -> None:
    llm = FakeLLM(IntentName.UNKNOWN)
    slots = {"restaurant_candidates": [{"id": "r1", "name": "A"}, {"id": "r2", "name": "B"}]}
    out = await understand.run(
        {"user_message": "Show details of the second restaurant", "messages": [], "slots": slots},
        llm_service=llm,
    )
    assert out["selected_tool_calls"][0]["arguments"]["restaurantId"] == "r2"


@pytest.mark.asyncio
async def test_menu_regression_still_works() -> None:
    llm = FakeLLM(IntentName.VIEW_MENU)
    slots = {"selected_restaurant_id": "r1", "selected_restaurant_name": "Chaat Hub 1"}
    out = await understand.run(
        {"user_message": "Show me the menu of Chaat Hub 1", "messages": [], "slots": slots},
        llm_service=llm,
    )
    assert out["intent"] == "view_menu"
    assert out["selected_tool_calls"][0]["name"] == "get_menu"


@pytest.mark.asyncio
async def test_discovery_regression_still_works() -> None:
    llm = FakeLLM(IntentName.DISCOVER_RESTAURANTS, city="Bengaluru")
    out = await understand.run(
        {"user_message": "Find vegetarian restaurants in Bengaluru", "messages": [], "slots": {}},
        llm_service=llm,
    )
    assert out["selected_tool_calls"][0]["name"] == "search_restaurants"
    assert out["selected_tool_calls"][0]["arguments"]["city"] == "Bengaluru"


@pytest.mark.asyncio
async def test_no_invented_id_when_name_unresolved() -> None:
    llm = FakeLLM(IntentName.UNKNOWN, restaurant_name="Unknown Place", city="Bengaluru")
    out = await understand.run(
        {
            "user_message": "Give me details of Unknown Place in Bengaluru",
            "messages": [],
            "slots": {},
        },
        llm_service=llm,
    )
    assert out["intent"] == "get_restaurant_details"
    # no id known -> search, not get_restaurant_details with invented id
    assert out["selected_tool_calls"][0]["name"] == "search_restaurants"
