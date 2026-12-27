"""Milestone E safety guardrail tests (deterministic/mocked)."""

from __future__ import annotations

from typing import Any
from unittest.mock import AsyncMock

import pytest
from langchain_core.messages import HumanMessage

from genie_agent.agent.graph import build_graph
from genie_agent.agent.llm_service import LLMService
from genie_agent.agent.nodes import execute_tools
from genie_agent.agent.state import ConfirmationStatus, PendingConfirmation
from genie_agent.mcp.client import MCPClient, MCPToolCallResult
from genie_agent.mcp.tool_registry import MCPToolMetadata, MCPToolRegistry
from genie_agent.schemas.agent import ExtractedEntities, IntentExtraction, IntentName


class FakeService(LLMService):
    def __init__(self, extraction: IntentExtraction, text: str = "ok"):
        super().__init__(model=object())  # type: ignore[arg-type]
        self._extraction = extraction
        self._text = text

    async def extract(self, *, schema: type[Any], messages: list[Any]) -> Any:
        return self._extraction

    async def complete_text(self, messages: list[Any]) -> str:
        return self._text


def _reg() -> MCPToolRegistry:
    reg = MCPToolRegistry()
    reg.register_many(
        [
            MCPToolMetadata(
                name="add_to_cart",
                description="",
                input_schema={
                    "type": "object",
                    "properties": {"dishId": {"type": "string"}, "quantity": {"type": "integer"}},
                    "required": ["dishId", "quantity"],
                },
            ),
            MCPToolMetadata(
                name="preview_order",
                description="",
                input_schema={
                    "type": "object",
                    "properties": {"addressId": {"type": "string"}},
                    "required": ["addressId"],
                },
            ),
            MCPToolMetadata(
                name="place_order",
                description="",
                input_schema={
                    "type": "object",
                    "properties": {
                        "addressId": {"type": "string"},
                        "confirmationId": {"type": "string"},
                        "confirm": {"type": "boolean"},
                    },
                    "required": ["addressId", "confirmationId", "confirm"],
                },
            ),
            MCPToolMetadata(
                name="cancel_order",
                description="",
                input_schema={
                    "type": "object",
                    "properties": {"orderId": {"type": "string"}},
                    "required": ["orderId"],
                },
            ),
            MCPToolMetadata(
                name="view_cart", description="", input_schema={"type": "object", "properties": {}}
            ),
            MCPToolMetadata(
                name="search_restaurants",
                description="",
                input_schema={"type": "object", "properties": {}},
            ),
        ]
    )
    return reg


def _client(reg: MCPToolRegistry, result: MCPToolCallResult | None = None) -> MCPClient:
    client = AsyncMock(spec=MCPClient)
    client.registry = reg
    client.list_tools = AsyncMock(return_value=reg.all_tools())
    client.call_tool = AsyncMock(
        return_value=result
        or MCPToolCallResult(name="x", content=[], structured_content={"ok": True}, is_error=False)
    )
    client.is_non_idempotent_tool = MCPClient.is_non_idempotent_tool
    return client


def _cfg() -> dict[str, Any]:
    return {"configurable": {"auth_token": "t1"}}


@pytest.mark.asyncio
async def test_place_order_without_preview_blocked() -> None:
    reg = _reg()
    client = _client(reg)
    result = await execute_tools.run(
        {
            "selected_tool_calls": [
                {
                    "name": "place_order",
                    "arguments": {"confirmationId": "c1", "addressId": "a1", "confirm": True},
                }
            ],
            "tool_iterations": 0,
            "tool_results": [],
            "user_confirmed_order": True,
        },
        mcp_client=client,
        config=_cfg(),
    )
    client.call_tool.assert_not_awaited()
    assert "preview" in (result.get("response") or "").lower()


@pytest.mark.asyncio
async def test_ambiguous_ok_does_not_confirm_order() -> None:
    svc = FakeService(
        IntentExtraction(
            intent=IntentName.CONFIRM_ORDER, confidence=0.9, entities=ExtractedEntities()
        )
    )
    graph = build_graph(llm_service=svc, mcp_client=_client(_reg()))
    pending = PendingConfirmation(
        status=ConfirmationStatus.AWAITING_USER_CONFIRMATION, confirmation_id="c1", address_id="a1"
    ).model_dump()
    result = await graph.ainvoke(
        {
            "user_message": "ok",
            "messages": [HumanMessage(content="ok")],
            "slots": {},
            "pending_confirmation": pending,
        },
        config=_cfg(),
    )
    assert result.get("user_confirmed_order") is False
    assert "explicit confirmation" in (result.get("pending_clarification") or "").lower()


@pytest.mark.asyncio
async def test_explicit_yes_places_order_with_valid_preview() -> None:
    reg = _reg()
    client = _client(reg, MCPToolCallResult("place_order", [], {"orderId": "o1"}, False))
    svc = FakeService(
        IntentExtraction(
            intent=IntentName.CONFIRM_ORDER, confidence=0.9, entities=ExtractedEntities()
        )
    )
    graph = build_graph(llm_service=svc, mcp_client=client)
    pending = PendingConfirmation(
        status=ConfirmationStatus.AWAITING_USER_CONFIRMATION,
        confirmation_id="c1",
        address_id="a1",
        grand_total=500.0,
    ).model_dump()
    result = await graph.ainvoke(
        {
            "user_message": "yes",
            "messages": [HumanMessage(content="yes")],
            "slots": {},
            "pending_confirmation": pending,
        },
        config=_cfg(),
    )
    assert client.call_tool.await_count == 1
    assert client.call_tool.await_args.kwargs["name"] == "place_order"
    assert result["pending_confirmation"]["status"] == "order_placed"


@pytest.mark.asyncio
async def test_cart_change_invalidates_confirmation() -> None:
    reg = _reg()
    client = _client(reg, MCPToolCallResult("add_to_cart", [], {"ok": True}, False))
    pending = PendingConfirmation(
        status=ConfirmationStatus.AWAITING_USER_CONFIRMATION, confirmation_id="c1", address_id="a1"
    ).model_dump()
    state = {
        "selected_tool_calls": [
            {"name": "add_to_cart", "arguments": {"dishId": "d1", "quantity": 1}}
        ],
        "tool_iterations": 0,
        "tool_results": [
            {
                "name": "get_menu",
                "structured_content": {
                    "items": [
                        {"id": "d1", "vegType": "VEG", "allergensDeclared": True, "allergens": []}
                    ]
                },
            }
        ],
        "slots": {"dietary_preference": "VEG", "allergens": [], "allergy_profile_known": True},
        "pending_confirmation": pending,
    }
    result = await execute_tools.run(state, mcp_client=client, config=_cfg())
    assert result["pending_confirmation"]["status"] == "invalidated"


@pytest.mark.asyncio
async def test_diet_blocks_nonveg_for_veg_customer() -> None:
    reg = _reg()
    client = _client(reg)
    state = {
        "selected_tool_calls": [
            {"name": "add_to_cart", "arguments": {"dishId": "d1", "quantity": 1}}
        ],
        "tool_iterations": 0,
        "tool_results": [
            {
                "name": "get_menu",
                "structured_content": {
                    "items": [
                        {
                            "id": "d1",
                            "vegType": "NON_VEG",
                            "allergensDeclared": True,
                            "allergens": [],
                        }
                    ]
                },
            }
        ],
        "slots": {"dietary_preference": "VEG", "allergens": [], "allergy_profile_known": True},
    }
    result = await execute_tools.run(state, mcp_client=client, config=_cfg())
    client.call_tool.assert_not_awaited()
    assert "can't add" in (result.get("response") or "").lower()


@pytest.mark.asyncio
async def test_undeclared_allergens_blocked() -> None:
    reg = _reg()
    client = _client(reg)
    state = {
        "selected_tool_calls": [
            {"name": "add_to_cart", "arguments": {"dishId": "d1", "quantity": 1}}
        ],
        "tool_iterations": 0,
        "tool_results": [
            {
                "name": "get_menu",
                "structured_content": {
                    "items": [
                        {"id": "d1", "vegType": "VEG", "allergensDeclared": False, "allergens": []}
                    ]
                },
            }
        ],
        "slots": {
            "dietary_preference": "VEG",
            "allergens": ["PEANUT"],
            "allergy_profile_known": True,
        },
    }
    result = await execute_tools.run(state, mcp_client=client, config=_cfg())
    client.call_tool.assert_not_awaited()
    assert "undeclared" in (result.get("response") or "").lower()
