"""Regression tests for multi-turn restaurant context resolution."""

from __future__ import annotations

from typing import Any
from unittest.mock import AsyncMock

import pytest
from langgraph.checkpoint.memory import MemorySaver

from genie_agent.agent.graph import build_graph
from genie_agent.agent.llm_service import LLMService
from genie_agent.mcp.client import MCPClient, MCPToolCallResult
from genie_agent.mcp.tool_registry import MCPToolMetadata, MCPToolRegistry
from genie_agent.schemas.agent import ExtractedEntities, IntentExtraction, IntentName


class FakeLLM(LLMService):
    def __init__(self, extraction: IntentExtraction):
        super().__init__(model=object())  # type: ignore[arg-type]
        self._e = extraction

    async def extract(self, *, schema: type[Any], messages: list[Any]) -> Any:
        return self._e

    async def complete(self, *, messages: list[Any], system: str | None = None) -> str:
        return "ok"


def _registry() -> MCPToolRegistry:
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
                name="get_menu",
                description="",
                input_schema={
                    "type": "object",
                    "properties": {"restaurantId": {"type": "string"}},
                    "required": ["restaurantId"],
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
        ]
    )
    return reg


def _client() -> MCPClient:
    c = AsyncMock(spec=MCPClient)
    c.registry = _registry()
    c.list_tools = AsyncMock(return_value=_registry().all_tools())
    c.is_non_idempotent_tool = MCPClient.is_non_idempotent_tool
    return c


def _search_result() -> dict[str, Any]:
    return {
        "restaurants": [
            {"id": "R001", "name": "Chaat Hub 1"},
            {"id": "R002", "name": "Dosa Corner"},
        ]
    }


@pytest.mark.asyncio
async def test_menu_by_name_after_search_uses_resolved_id() -> None:
    c = _client()
    c.call_tool = AsyncMock(
        side_effect=[
            MCPToolCallResult("search_restaurants", [], _search_result(), False),
            MCPToolCallResult("get_menu", [], {"items": [{"id": "D1", "name": "Samosa"}]}, False),
        ]
    )
    saver = MemorySaver()
    cfg = {"configurable": {"thread_id": "t1", "auth_token": "tok"}}
    g = build_graph(
        llm_service=FakeLLM(
            IntentExtraction(
                intent=IntentName.DISCOVER_RESTAURANTS,
                confidence=0.9,
                entities=ExtractedEntities(city="Bengaluru"),
            )
        ),
        mcp_client=c,
        checkpointer=saver,
    )
    await g.ainvoke(
        {
            "messages": [],
            "user_message": "Find vegetarian restaurants in Bengaluru",
            "conversation_id": "t1",
            "user_id": "u1",
        },
        config=cfg,
    )

    g = build_graph(
        llm_service=FakeLLM(
            IntentExtraction(
                intent=IntentName.VIEW_MENU,
                confidence=0.9,
                entities=ExtractedEntities(restaurant_name="Chaat Hub 1"),
            )
        ),
        mcp_client=c,
        checkpointer=saver,
    )
    await g.ainvoke(
        {
            "messages": [],
            "user_message": "Show me the menu of Chaat Hub 1",
            "conversation_id": "t1",
            "user_id": "u1",
        },
        config=cfg,
    )

    calls = [call.kwargs["name"] for call in c.call_tool.await_args_list]
    assert calls == ["search_restaurants", "get_menu"]
    assert c.call_tool.await_args_list[-1].kwargs["arguments"]["restaurantId"] == "R001"


@pytest.mark.asyncio
async def test_first_restaurant_menu_uses_candidate_order() -> None:
    c = _client()
    c.call_tool = AsyncMock(
        side_effect=[
            MCPToolCallResult("search_restaurants", [], _search_result(), False),
            MCPToolCallResult("get_menu", [], {"items": []}, False),
        ]
    )
    saver = MemorySaver()
    cfg = {"configurable": {"thread_id": "t2", "auth_token": "tok"}}
    g = build_graph(
        llm_service=FakeLLM(
            IntentExtraction(
                intent=IntentName.DISCOVER_RESTAURANTS,
                confidence=0.9,
                entities=ExtractedEntities(city="Bengaluru"),
            )
        ),
        mcp_client=c,
        checkpointer=saver,
    )
    await g.ainvoke(
        {
            "messages": [],
            "user_message": "Find restaurants",
            "conversation_id": "t2",
            "user_id": "u1",
        },
        config=cfg,
    )
    g = build_graph(
        llm_service=FakeLLM(
            IntentExtraction(
                intent=IntentName.VIEW_MENU, confidence=0.9, entities=ExtractedEntities()
            )
        ),
        mcp_client=c,
        checkpointer=saver,
    )
    await g.ainvoke(
        {
            "messages": [],
            "user_message": "Show me the menu of the first restaurant",
            "conversation_id": "t2",
            "user_id": "u1",
        },
        config=cfg,
    )
    assert c.call_tool.await_args_list[-1].kwargs["arguments"]["restaurantId"] == "R001"


@pytest.mark.asyncio
async def test_its_menu_uses_selected_restaurant() -> None:
    c = _client()
    c.call_tool = AsyncMock(
        side_effect=[
            MCPToolCallResult(
                "search_restaurants",
                [],
                {"restaurants": [{"id": "R001", "name": "Chaat Hub 1"}]},
                False,
            ),
            MCPToolCallResult("get_menu", [], {"items": []}, False),
        ]
    )
    saver = MemorySaver()
    cfg = {"configurable": {"thread_id": "t3", "auth_token": "tok"}}
    g = build_graph(
        llm_service=FakeLLM(
            IntentExtraction(
                intent=IntentName.DISCOVER_RESTAURANTS,
                confidence=0.9,
                entities=ExtractedEntities(city="Bengaluru"),
            )
        ),
        mcp_client=c,
        checkpointer=saver,
    )
    await g.ainvoke(
        {
            "messages": [],
            "user_message": "Find Chaat Hub 1",
            "conversation_id": "t3",
            "user_id": "u1",
        },
        config=cfg,
    )
    g = build_graph(
        llm_service=FakeLLM(
            IntentExtraction(
                intent=IntentName.VIEW_MENU, confidence=0.9, entities=ExtractedEntities()
            )
        ),
        mcp_client=c,
        checkpointer=saver,
    )
    await g.ainvoke(
        {
            "messages": [],
            "user_message": "Show me its menu",
            "conversation_id": "t3",
            "user_id": "u1",
        },
        config=cfg,
    )
    assert c.call_tool.await_args_list[-1].kwargs["name"] == "get_menu"
    assert c.call_tool.await_args_list[-1].kwargs["arguments"]["restaurantId"] == "R001"


@pytest.mark.asyncio
async def test_ambiguous_restaurant_name_asks_clarification() -> None:
    c = _client()
    c.call_tool = AsyncMock(
        side_effect=[
            MCPToolCallResult(
                "search_restaurants",
                [],
                {
                    "restaurants": [
                        {"id": "R001", "name": "Chaat Hub 1"},
                        {"id": "R002", "name": "Chaat Hub 2"},
                    ]
                },
                False,
            ),
        ]
    )
    saver = MemorySaver()
    cfg = {"configurable": {"thread_id": "t4", "auth_token": "tok"}}
    g = build_graph(
        llm_service=FakeLLM(
            IntentExtraction(
                intent=IntentName.DISCOVER_RESTAURANTS,
                confidence=0.9,
                entities=ExtractedEntities(city="Bengaluru"),
            )
        ),
        mcp_client=c,
        checkpointer=saver,
    )
    await g.ainvoke(
        {
            "messages": [],
            "user_message": "Find chaat hubs",
            "conversation_id": "t4",
            "user_id": "u1",
        },
        config=cfg,
    )
    g = build_graph(
        llm_service=FakeLLM(
            IntentExtraction(
                intent=IntentName.VIEW_MENU,
                confidence=0.9,
                entities=ExtractedEntities(restaurant_name="Chaat Hub"),
            )
        ),
        mcp_client=c,
        checkpointer=saver,
    )
    res = await g.ainvoke(
        {
            "messages": [],
            "user_message": "Show me the menu of Chaat Hub",
            "conversation_id": "t4",
            "user_id": "u1",
        },
        config=cfg,
    )
    # no second tool call
    assert [call.kwargs["name"] for call in c.call_tool.await_args_list] == ["search_restaurants"]
    assert (
        "which one" in str(res.get("response") or "").lower()
        or "multiple" in str(res.get("pending_clarification") or "").lower()
    )


@pytest.mark.asyncio
async def test_unknown_restaurant_name_falls_back_to_search() -> None:
    c = _client()
    c.call_tool = AsyncMock(
        side_effect=[
            MCPToolCallResult("search_restaurants", [], _search_result(), False),
            MCPToolCallResult("search_restaurants", [], {"restaurants": []}, False),
        ]
    )
    saver = MemorySaver()
    cfg = {"configurable": {"thread_id": "t5", "auth_token": "tok"}}
    g = build_graph(
        llm_service=FakeLLM(
            IntentExtraction(
                intent=IntentName.DISCOVER_RESTAURANTS,
                confidence=0.9,
                entities=ExtractedEntities(city="Bengaluru"),
            )
        ),
        mcp_client=c,
        checkpointer=saver,
    )
    await g.ainvoke(
        {
            "messages": [],
            "user_message": "Find restaurants",
            "conversation_id": "t5",
            "user_id": "u1",
        },
        config=cfg,
    )

    # asks for menu of unknown name; no unique candidate match -> existing behavior searches by name
    g = build_graph(
        llm_service=FakeLLM(
            IntentExtraction(
                intent=IntentName.VIEW_MENU,
                confidence=0.9,
                entities=ExtractedEntities(restaurant_name="Unknown Place"),
            )
        ),
        mcp_client=c,
        checkpointer=saver,
    )
    await g.ainvoke(
        {
            "messages": [],
            "user_message": "Show menu of Unknown Place",
            "conversation_id": "t5",
            "user_id": "u1",
        },
        config=cfg,
    )
    calls = [call.kwargs["name"] for call in c.call_tool.await_args_list]
    assert calls == ["search_restaurants", "search_restaurants"]
    assert c.call_tool.await_args_list[-1].kwargs["arguments"].get("name") == "Unknown Place"
