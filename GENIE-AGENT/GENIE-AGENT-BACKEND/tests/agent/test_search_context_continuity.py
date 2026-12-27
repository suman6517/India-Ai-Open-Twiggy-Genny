"""Graph-level regression tests for restaurant-search context continuity."""

from __future__ import annotations

from typing import Any
from unittest.mock import AsyncMock

import pytest
from langchain_core.messages import HumanMessage

from genie_agent.agent.graph import build_graph
from genie_agent.agent.llm_service import LLMService
from genie_agent.mcp.client import MCPClient
from genie_agent.mcp.client import MCPToolCallResult
from genie_agent.mcp.tool_registry import MCPToolMetadata, MCPToolRegistry
from genie_agent.schemas.agent import ExtractedEntities, IntentExtraction, IntentName


class FakeLLM(LLMService):
    def __init__(self, extractions: list[IntentExtraction]):
        super().__init__(model=object())  # type: ignore[arg-type]
        self._extractions = list(extractions)

    async def extract(self, *, schema: type[Any], messages: list[Any]) -> Any:
        if self._extractions:
            return self._extractions.pop(0)
        return IntentExtraction(intent=IntentName.UNKNOWN, confidence=0.4, entities=ExtractedEntities())


def _reg() -> MCPToolRegistry:
    reg = MCPToolRegistry()
    reg.register_many([
        MCPToolMetadata(name="search_restaurants", description="", input_schema={"type":"object","properties":{}}),
        MCPToolMetadata(name="get_menu", description="", input_schema={"type":"object","properties":{"restaurantId":{"type":"string"}},"required":["restaurantId"]}),
        MCPToolMetadata(name="list_addresses", description="", input_schema={"type":"object","properties":{}}),
        MCPToolMetadata(name="create_address", description="", input_schema={"type":"object","properties":{"line1":{"type":"string"},"city":{"type":"string"}},"required":["line1","city"]}),
        MCPToolMetadata(name="view_cart", description="", input_schema={"type":"object","properties":{}}),
    ])
    return reg


def _client(result: MCPToolCallResult | None = None) -> MCPClient:
    c = AsyncMock(spec=MCPClient)
    c.registry = _reg()
    c.list_tools = AsyncMock(return_value=_reg().all_tools())
    c.is_non_idempotent_tool = MCPClient.is_non_idempotent_tool
    c.call_tool = AsyncMock(return_value=result or MCPToolCallResult("search_restaurants", [], {"restaurants":[]}, False))
    return c


def _cfg() -> dict[str, Any]:
    return {"configurable": {"thread_id": "t1", "auth_token": "tok"}}


@pytest.mark.asyncio
async def test_search_refinement_keeps_active_city_and_replaces_on_explicit_change():
    # Turn 1: Bengaluru
    svc = FakeLLM([
        IntentExtraction(intent=IntentName.DISCOVER_RESTAURANTS, confidence=0.95, entities=ExtractedEntities(city="Bengaluru")),
        IntentExtraction(intent=IntentName.DISCOVER_RESTAURANTS, confidence=0.95, entities=ExtractedEntities()),
        IntentExtraction(intent=IntentName.DISCOVER_RESTAURANTS, confidence=0.95, entities=ExtractedEntities(city="Hyderabad")),
    ])
    client = _client(MCPToolCallResult("search_restaurants", [], {"restaurants":[]}, False))
    graph = build_graph(llm_service=svc, mcp_client=client)
    r1 = await graph.ainvoke({"user_message":"Search vegetarian restaurants in Bengaluru","messages":[HumanMessage(content="Search vegetarian restaurants in Bengaluru")],"slots":{}}, config=_cfg())
    # first tool call should include city Bengaluru
    args1 = client.call_tool.await_args_list[0].kwargs["arguments"]
    assert args1.get("city") == "Bengaluru"
    assert (r1.get("slots") or {}).get("active_restaurant_search", {}).get("city") == "Bengaluru"

    # Turn 2: refine with Chinese (no city) - should keep Bengaluru
    r2 = await graph.ainvoke({"user_message":"Show Chinese restaurants","messages":[HumanMessage(content="Show Chinese restaurants")],"slots":r1.get("slots",{})}, config=_cfg())
    args2 = client.call_tool.await_args_list[1].kwargs["arguments"]
    assert args2.get("city") == "Bengaluru"

    # Turn 3: explicit city change to Hyderabad
    r3 = await graph.ainvoke({"user_message":"Change city to Hyderabad","messages":[HumanMessage(content="Change city to Hyderabad")],"slots":r2.get("slots",{})}, config=_cfg())
    args3 = client.call_tool.await_args_list[2].kwargs["arguments"]
    assert args3.get("city") == "Hyderabad"
    assert (r3.get("slots") or {}).get("active_restaurant_search", {}).get("city") == "Hyderabad"


@pytest.mark.asyncio
async def test_address_update_does_not_inject_address_city_into_new_search():
    # Address update to Kolkata (no restaurant search) then new veg search with no city.
    svc = FakeLLM([
        IntentExtraction(intent=IntentName.DISCOVER_RESTAURANTS, confidence=0.95, entities=ExtractedEntities()),
    ])
    client = _client(MCPToolCallResult("search_restaurants", [], {"restaurants":[]}, False))
    graph = build_graph(llm_service=svc, mcp_client=client)
    # simulate post-address-update state where some city value may exist in slots/messages
    state = {
        "user_message":"Show vegetarian restaurants",
        "messages":[HumanMessage(content="Show vegetarian restaurants")],
        "slots":{"city":"Kolkata","active_restaurant_search":{}},
    }
    await graph.ainvoke(state, config=_cfg())
    args = client.call_tool.await_args.kwargs["arguments"]
    assert "city" not in args  # must not inherit Kolkata


@pytest.mark.asyncio
async def test_banglore_typo_normalized_for_search_arg():
    svc = FakeLLM([
        IntentExtraction(intent=IntentName.DISCOVER_RESTAURANTS, confidence=0.95, entities=ExtractedEntities(city="Banglore")),
    ])
    client = _client(MCPToolCallResult("search_restaurants", [], {"restaurants":[]}, False))
    graph = build_graph(llm_service=svc, mcp_client=client)
    await graph.ainvoke({"user_message":"Find veg restaurants in Banglore","messages":[HumanMessage(content="Find veg restaurants in Banglore")],"slots":{}}, config=_cfg())
    args = client.call_tool.await_args.kwargs["arguments"]
    assert args.get("city") == "Bengaluru"
