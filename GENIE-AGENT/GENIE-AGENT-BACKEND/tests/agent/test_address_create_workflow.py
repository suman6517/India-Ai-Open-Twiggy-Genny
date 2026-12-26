"""Regression tests for explicit create_address workflow."""

from __future__ import annotations

from typing import Any
from unittest.mock import AsyncMock

import pytest

from genie_agent.agent.llm_service import LLMService
from genie_agent.agent.nodes import execute_tools, understand
from genie_agent.agent.tool_policy import is_tool_allowed
from genie_agent.mcp.client import MCPClient
from genie_agent.mcp.errors import MCPToolError
from genie_agent.mcp.tool_registry import MCPToolMetadata, MCPToolRegistry
from genie_agent.schemas.agent import ExtractedEntities, IntentExtraction, IntentName


class FakeLLM(LLMService):
    def __init__(self) -> None:
        super().__init__(model=object())  # type: ignore[arg-type]

    async def extract(self, *, schema: type[Any], messages: list[Any]) -> Any:
        return IntentExtraction(
            intent=IntentName.UNKNOWN, confidence=0.4, entities=ExtractedEntities()
        )


def _registry() -> MCPToolRegistry:
    reg = MCPToolRegistry()
    reg.register_many(
        [
            MCPToolMetadata(
                name="create_address",
                description="",
                input_schema={
                    "type": "object",
                    "properties": {"line1": {"type": "string"}, "city": {"type": "string"}},
                    "required": ["line1", "city"],
                },
            ),
            MCPToolMetadata(
                name="list_addresses",
                description="",
                input_schema={"type": "object", "properties": {}},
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


def _cfg() -> dict[str, Any]:
    return {"configurable": {"auth_token": "t1"}}


def test_tool_policy_allows_create_address_but_blocks_update_delete_like() -> None:
    assert is_tool_allowed("create_address") is True
    assert is_tool_allowed("update_address") is False
    assert is_tool_allowed("set_default_address") is False


@pytest.mark.asyncio
async def test_explicit_save_address_with_required_fields_proposes_tool() -> None:
    state = {
        "user_message": "save address line1: 12 MG Road, city: Bengaluru, label: home",
        "messages": [],
        "slots": {},
    }
    out = await understand.run(state, llm_service=FakeLLM())
    assert out["selected_tool_calls"][0]["name"] == "create_address"
    args = out["selected_tool_calls"][0]["arguments"]
    assert args["line1"] == "12 MG Road"
    assert args["city"] == "Bengaluru"


@pytest.mark.asyncio
async def test_explicit_save_address_missing_required_fields_asks_clarification() -> None:
    state = {"user_message": "save address line1: 12 MG Road", "messages": [], "slots": {}}
    out = await understand.run(state, llm_service=FakeLLM())
    assert out["selected_tool_calls"] == []
    assert "city" in (out.get("pending_clarification") or "").lower()


@pytest.mark.asyncio
async def test_ambiguous_address_message_does_not_propose_create_address() -> None:
    state = {"user_message": "I moved to a new address recently", "messages": [], "slots": {}}
    out = await understand.run(state, llm_service=FakeLLM())
    names = [c["name"] for c in out.get("selected_tool_calls", [])]
    assert "create_address" not in names


@pytest.mark.asyncio
async def test_execute_create_address_requires_explicit_intent_flag() -> None:
    c = _client()
    c.call_tool = AsyncMock()
    state = {
        "selected_tool_calls": [
            {"name": "create_address", "arguments": {"line1": "x", "city": "y"}}
        ],
        "tool_iterations": 0,
        "tool_results": [],
        "slots": {},
    }
    out = await execute_tools.run(state, mcp_client=c, config=_cfg())
    c.call_tool.assert_not_awaited()
    assert "explicitly" in (out.get("response") or "").lower()


@pytest.mark.asyncio
async def test_failed_create_address_does_not_retry() -> None:
    c = _client()
    c.call_tool = AsyncMock(side_effect=MCPToolError("boom", code="tool_error"))
    state = {
        "selected_tool_calls": [
            {"name": "create_address", "arguments": {"line1": "12 MG Road", "city": "Bengaluru"}}
        ],
        "tool_iterations": 0,
        "tool_results": [],
        "slots": {
            "pending_address_save": {
                "confirmed_intent": True,
                "fields": {"line1": "12 MG Road", "city": "Bengaluru"},
            }
        },
    }
    out = await execute_tools.run(state, mcp_client=c, config=_cfg())
    assert c.call_tool.await_count == 1
    assert out["tool_results"][-1]["is_error"] is True
