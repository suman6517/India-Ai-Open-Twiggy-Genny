"""Allergy workflow tests."""

from __future__ import annotations

from typing import Any
from unittest.mock import AsyncMock

import pytest

from genie_agent.agent.llm_service import LLMService
from genie_agent.agent.nodes import execute_tools, understand
from genie_agent.mcp.client import MCPClient, MCPToolCallResult
from genie_agent.mcp.tool_registry import MCPToolMetadata, MCPToolRegistry
from genie_agent.schemas.agent import ExtractedEntities, IntentExtraction, IntentName


class FakeService(LLMService):
    def __init__(self, extraction: IntentExtraction):
        super().__init__(model=object())  # type: ignore[arg-type]
        self._e = extraction

    async def extract(self, *, schema: type[Any], messages: list[Any]) -> Any:
        return self._e


def _reg() -> MCPToolRegistry:
    reg = MCPToolRegistry()
    reg.register_many(
        [
            MCPToolMetadata(
                name="get_allergy_profile",
                description="",
                input_schema={"type": "object", "properties": {}},
            ),
            MCPToolMetadata(
                name="update_allergy_profile",
                description="",
                input_schema={
                    "type": "object",
                    "properties": {
                        "allergens": {"type": "array"},
                        "confirmUpdate": {"type": "boolean"},
                    },
                    "required": ["allergens", "confirmUpdate"],
                },
            ),
            MCPToolMetadata(
                name="add_to_cart",
                description="",
                input_schema={
                    "type": "object",
                    "properties": {"dishId": {"type": "string"}, "quantity": {"type": "integer"}},
                    "required": ["dishId", "quantity"],
                },
            ),
        ]
    )
    return reg


def _client() -> MCPClient:
    c = AsyncMock(spec=MCPClient)
    c.registry = _reg()
    c.list_tools = AsyncMock(return_value=_reg().all_tools())
    c.is_non_idempotent_tool = MCPClient.is_non_idempotent_tool
    return c


def _cfg() -> dict[str, Any]:
    return {"configurable": {"auth_token": "t1"}}


@pytest.mark.asyncio
async def test_existing_peanut_allergy_blocks_dish() -> None:
    c = _client()
    c.call_tool = AsyncMock(
        return_value=MCPToolCallResult("get_allergy_profile", [], {"allergens": ["PEANUT"]}, False)
    )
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
                            "name": "Peanut Pizza",
                            "vegType": "VEG",
                            "allergensDeclared": True,
                            "allergens": ["PEANUT"],
                        }
                    ]
                },
            }
        ],
        "slots": {},
    }
    r = await execute_tools.run(state, mcp_client=c, config=_cfg())
    assert "peanut" in (r.get("response") or "").lower()
    assert all(call.kwargs["name"] != "add_to_cart" for call in c.call_tool.await_args_list)


@pytest.mark.asyncio
async def test_missing_allergy_info_triggers_clarification() -> None:
    c = _client()
    c.call_tool = AsyncMock(
        return_value=MCPToolCallResult("get_allergy_profile", [], {"allergens": []}, False)
    )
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
                            "name": "Peanut Pizza",
                            "vegType": "VEG",
                            "allergensDeclared": True,
                            "allergens": ["PEANUT"],
                        }
                    ]
                },
            }
        ],
        "slots": {},
    }
    r = await execute_tools.run(state, mcp_client=c, config=_cfg())
    assert "peanut" in (r.get("pending_clarification") or "").lower()
    assert "allergy" in (r.get("pending_clarification") or "").lower()


@pytest.mark.asyncio
async def test_yes_then_explicit_consent_updates_profile() -> None:
    svc = FakeService(
        IntentExtraction(intent=IntentName.CLARIFY, confidence=0.9, entities=ExtractedEntities())
    )
    s1 = await understand.run(
        {
            "user_message": "yes",
            "messages": [],
            "slots": {
                "pending_allergy_check": {"asked": True, "allergens": ["PEANUT"], "dish_id": "d1"}
            },
        },
        llm_service=svc,
    )
    assert "consent" in (s1.get("pending_clarification") or "").lower()
    s2 = await understand.run(
        {"user_message": "yes, save it", "messages": [], "slots": s1.get("slots", {})},
        llm_service=svc,
    )
    assert s2["selected_tool_calls"][0]["name"] == "update_allergy_profile"
    assert s2["selected_tool_calls"][0]["arguments"]["confirmUpdate"] is True


@pytest.mark.asyncio
async def test_no_does_not_save_profile() -> None:
    svc = FakeService(
        IntentExtraction(intent=IntentName.CLARIFY, confidence=0.9, entities=ExtractedEntities())
    )
    s1 = await understand.run(
        {
            "user_message": "no",
            "messages": [],
            "slots": {
                "pending_allergy_check": {"asked": True, "allergens": ["PEANUT"], "dish_id": "d1"}
            },
        },
        llm_service=svc,
    )
    assert s1.get("selected_tool_calls", []) == []
    assert s1["slots"]["pending_allergy_check"]["saved"] is False
