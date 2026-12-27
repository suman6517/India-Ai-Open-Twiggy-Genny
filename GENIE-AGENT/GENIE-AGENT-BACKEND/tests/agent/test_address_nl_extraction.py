"""Regression tests for natural-language address extraction/confirmation."""

from __future__ import annotations

from typing import Any
from unittest.mock import AsyncMock

import pytest

from genie_agent.agent.llm_service import LLMService
from genie_agent.agent.nodes import execute_tools, understand
from genie_agent.mcp.client import MCPClient
from genie_agent.mcp.tool_registry import MCPToolMetadata, MCPToolRegistry
from genie_agent.schemas.agent import ExtractedEntities, IntentExtraction, IntentName


class FakeLLM(LLMService):
    def __init__(self) -> None:
        super().__init__(model=object())  # type: ignore[arg-type]

    async def extract(self, *, schema: type[Any], messages: list[Any]) -> Any:
        return IntentExtraction(intent=IntentName.UNKNOWN, confidence=0.4, entities=ExtractedEntities())


def _registry() -> MCPToolRegistry:
    reg = MCPToolRegistry()
    reg.register_many([
        MCPToolMetadata(name="create_address", description="", input_schema={"type":"object","properties":{"line1":{"type":"string"},"city":{"type":"string"}},"required":["line1","city"]}),
        MCPToolMetadata(name="list_addresses", description="", input_schema={"type":"object","properties":{}}),
    ])
    return reg


def _client() -> MCPClient:
    c = AsyncMock(spec=MCPClient)
    c.registry = _registry()
    c.list_tools = AsyncMock(return_value=_registry().all_tools())
    c.is_non_idempotent_tool = MCPClient.is_non_idempotent_tool
    return c


def _cfg() -> dict[str, Any]:
    return {"configurable": {"auth_token": "t1"}}


@pytest.mark.asyncio
async def test_exact_repro_natural_language_address_extracts_and_asks_confirmation():
    state = {
        "user_message": "My address is Flat 302, ABC Apartments, Salt Lake Sector V, Kolkata, West Bengal, 700091. Save this address.",
        "messages": [],
        "slots": {},
    }
    out = await understand.run(state, llm_service=FakeLLM())
    assert out["selected_tool_calls"] == []
    action = out.get("pending_address_action") or {}
    assert action.get("action") == "create_address"
    args = action.get("args") or {}
    assert args.get("line1") == "Flat 302, ABC Apartments"
    assert args.get("line2") == "Salt Lake Sector V"
    assert args.get("city") == "Kolkata"
    assert args.get("state") == "West Bengal"
    assert args.get("postalCode") == "700091"
    assert "yes" in (out.get("pending_clarification") or "").lower()


@pytest.mark.asyncio
async def test_natural_address_missing_city_asks_only_for_city():
    state = {
        "user_message": "My address is Flat 302, ABC Apartments, Salt Lake Sector V, West Bengal, 700091. Save this address.",
        "messages": [],
        "slots": {},
    }
    out = await understand.run(state, llm_service=FakeLLM())
    # city missing/unparsed -> should ask for missing field; should not ask for line1 if extracted
    assert out.get("pending_address_action") in (None, {})
    clarification = (out.get("pending_clarification") or "").lower()
    assert "city" in clarification
    # line1 should be preserved in draft
    draft = (out.get("slots") or {}).get("pending_address_draft") or {}
    assert "line1" in draft


@pytest.mark.asyncio
async def test_address_split_across_turns_preserves_fields():
    # Turn 1: partial
    s1 = await understand.run({
        "user_message": "save address line1: 12 MG Road",
        "messages": [],
        "slots": {},
    }, llm_service=FakeLLM())
    draft = (s1.get("slots") or {}).get("pending_address_draft") or {}
    assert draft.get("line1") == "12 MG Road"
    # Turn 2: provide city
    s2 = await understand.run({
        "user_message": "city: Bengaluru",
        "messages": [],
        "slots": s1.get("slots") or {},
    }, llm_service=FakeLLM())
    action = s2.get("pending_address_action") or {}
    assert action.get("action") == "create_address"
    assert (action.get("args") or {}).get("line1") == "12 MG Road"
    assert (action.get("args") or {}).get("city") == "Bengaluru"


@pytest.mark.asyncio
async def test_confirmed_natural_address_calls_create_address_and_returns_factual_response():
    pending = {
        "action": "create_address",
        "args": {"line1": "Flat 302, ABC Apartments", "line2": "Salt Lake Sector V", "city": "Kolkata", "state": "West Bengal", "postalCode": "700091"},
        "summary": "Save address",
    }
    c = _client()
    c.call_tool = AsyncMock(return_value=type("R", (), {
        "name": "create_address",
        "content": [],
        "structured_content": {"data": {"address": {"id": "addr-1", "label": "HOME", "line1": "Flat 302, ABC Apartments", "city": "Kolkata"}}},
        "is_error": False,
    })())
    out = await execute_tools.run({
        "selected_tool_calls": [{"name": "create_address", "arguments": pending["args"]}],
        "tool_iterations": 0,
        "tool_results": [],
        "slots": {},
        "pending_address_action": pending,
        "user_confirmed_address_action": True,
    }, mcp_client=c, config=_cfg())
    c.call_tool.assert_awaited_once()
    call = c.call_tool.await_args
    assert call.kwargs["name"] == "create_address"
    assert call.kwargs["arguments"]["line1"] == "Flat 302, ABC Apartments"
    assert call.kwargs["arguments"]["city"] == "Kolkata"
    assert "saved address" in (out.get("response") or "").lower()
    assert out.get("pending_address_action") is None


@pytest.mark.asyncio
async def test_unrelated_yes_does_not_trigger_address_action_without_pending_action():
    # no pending action - bare yes should not guess
    out = await understand.run({"user_message": "YES", "messages": [], "slots": {}}, llm_service=FakeLLM())
    assert out.get("selected_tool_calls") == []
    assert not any((c or {}).get("name") == "create_address" for c in (out.get("selected_tool_calls") or []))
