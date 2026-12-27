"""Regression tests for address workflow (create/update/default/delete)."""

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
                name="update_address",
                description="",
                input_schema={
                    "type": "object",
                    "properties": {
                        "addressId": {"type": "string"},
                        "line1": {"type": "string"},
                        "city": {"type": "string"},
                    },
                    "required": ["addressId", "line1", "city"],
                },
            ),
            MCPToolMetadata(
                name="set_default_address",
                description="",
                input_schema={
                    "type": "object",
                    "properties": {"addressId": {"type": "string"}},
                    "required": ["addressId"],
                },
            ),
            MCPToolMetadata(
                name="delete_address",
                description="",
                input_schema={
                    "type": "object",
                    "properties": {"addressId": {"type": "string"}},
                    "required": ["addressId"],
                },
            ),
            MCPToolMetadata(
                name="list_addresses",
                description="",
                input_schema={"type": "object", "properties": {}},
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


def test_tool_policy_allows_supported_address_tools() -> None:
    assert is_tool_allowed("create_address") is True
    assert is_tool_allowed("update_address") is True
    assert is_tool_allowed("set_default_address") is True
    assert is_tool_allowed("delete_address") is True


@pytest.mark.asyncio
async def test_create_address_requires_confirmation() -> None:
    state = {
        "user_message": "save address line1: 12 MG Road, city: Bengaluru, label: home",
        "messages": [],
        "slots": {},
    }
    out = await understand.run(state, llm_service=FakeLLM())
    assert out["selected_tool_calls"] == []
    assert out["pending_address_action"]["action"] == "create_address"
    assert "yes" in (out.get("pending_clarification") or "").lower()


@pytest.mark.asyncio
async def test_create_address_missing_required_fields_asks_clarification() -> None:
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
    assert out.get("pending_address_action") in (None, {})


@pytest.mark.asyncio
async def test_confirm_pending_address_action_proposes_tool() -> None:
    pending = {
        "action": "create_address",
        "args": {"line1": "12 MG Road", "city": "Bengaluru"},
        "summary": "x",
    }
    state = {"user_message": "yes", "messages": [], "slots": {}, "pending_address_action": pending}
    out = await understand.run(state, llm_service=FakeLLM())
    assert out["selected_tool_calls"][0]["name"] == "create_address"
    assert out["user_confirmed_address_action"] is True


@pytest.mark.asyncio
async def test_cancel_pending_address_action_clears() -> None:
    pending = {
        "action": "delete_address",
        "args": {"addressId": "11111111-1111-1111-1111-111111111111"},
        "summary": "x",
    }
    state = {"user_message": "no", "messages": [], "slots": {}, "pending_address_action": pending}
    out = await understand.run(state, llm_service=FakeLLM())
    assert out["selected_tool_calls"] == []
    assert out["pending_address_action"] == {}


@pytest.mark.asyncio
async def test_execute_create_address_requires_explicit_confirmation() -> None:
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
    assert (
        "confirm"
        in ((out.get("pending_clarification") or "") + (out.get("response") or "")).lower()
    )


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
        "slots": {},
        "pending_address_action": {
            "action": "create_address",
            "args": {"line1": "12 MG Road", "city": "Bengaluru"},
        },
        "user_confirmed_address_action": True,
    }
    out = await execute_tools.run(state, mcp_client=c, config=_cfg())
    assert c.call_tool.await_count == 1
    assert out["tool_results"][-1]["is_error"] is True
    assert out["pending_address_action"] is None


@pytest.mark.asyncio
async def test_delete_requires_confirmation_and_address_id() -> None:
    state = {
        "user_message": "delete address 11111111-1111-1111-1111-111111111111",
        "messages": [],
        "slots": {},
    }
    out = await understand.run(state, llm_service=FakeLLM())
    assert out["pending_address_action"]["action"] == "delete_address"
    assert (
        out["pending_address_action"]["args"]["addressId"] == "11111111-1111-1111-1111-111111111111"
    )


@pytest.mark.asyncio
async def test_set_default_requires_confirmation() -> None:
    state = {
        "user_message": "set default address 11111111-1111-1111-1111-111111111111",
        "messages": [],
        "slots": {},
    }
    out = await understand.run(state, llm_service=FakeLLM())
    assert out["pending_address_action"]["action"] == "set_default_address"


@pytest.mark.asyncio
async def test_update_requires_full_fields() -> None:
    state = {
        "user_message": "update address 11111111-1111-1111-1111-111111111111 line1: 1 Main St",
        "messages": [],
        "slots": {},
    }
    out = await understand.run(state, llm_service=FakeLLM())
    assert out.get("pending_address_action") in (None, {})
    assert "city" in (out.get("pending_clarification") or "").lower()



@pytest.mark.asyncio
async def test_natural_language_save_address_then_yes_creates_pending_action() -> None:
    """Regression: reported bug where 'Save this address' + 'Yes' routed to cart."""
    state = {
        "user_message": (
            "My address is Flat 302, ABC Apartments, Salt Lake Sector V, "
            "Kolkata, West Bengal, 700091. Save this address."
        ),
        "messages": [],
        "slots": {},
    }
    out = await understand.run(state, llm_service=FakeLLM())
    assert out.get("pending_address_action", {}).get("action") == "create_address"
    args = out["pending_address_action"]["args"]
    assert args["city"] == "Kolkata"
    assert args["state"] == "West Bengal"
    assert args["postalCode"] == "700091"
    assert "Flat 302" in args["line1"]
    assert "yes" in (out.get("pending_clarification") or "").lower()
    assert out.get("selected_tool_calls") == []

    state2 = {
        "user_message": "Yes",
        "messages": [],
        "slots": out.get("slots", {}),
        "pending_address_action": out.get("pending_address_action"),
    }
    out2 = await understand.run(state2, llm_service=FakeLLM())
    assert out2.get("selected_tool_calls") == [
        {"name": "create_address", "arguments": out["pending_address_action"]["args"]}
    ]
    assert out2.get("user_confirmed_address_action") is True
    names = [c["name"] for c in out2.get("selected_tool_calls", [])]
    assert "preview_order" not in names
    assert "view_cart" not in names


@pytest.mark.asyncio
async def test_natural_language_save_address_confirmation_executes_create_tool() -> None:
    c = _client()
    from genie_agent.mcp.client import MCPToolCallResult
    c.call_tool = AsyncMock(
        return_value=MCPToolCallResult(
            name="create_address",
            content=[],
            structured_content={"id": "a1", "line1": "Flat 302", "city": "Kolkata"},
            is_error=False,
        )
    )
    pending = {
        "action": "create_address",
        "args": {
            "line1": "Flat 302, ABC Apartments, Salt Lake Sector V, Kolkata, West Bengal, 700091",
            "city": "Kolkata",
            "state": "West Bengal",
            "postalCode": "700091",
        },
        "summary": "Save address",
    }
    state = {
        "selected_tool_calls": [{"name": "create_address", "arguments": pending["args"]}],
        "tool_iterations": 0,
        "tool_results": [],
        "slots": {},
        "pending_address_action": pending,
        "user_confirmed_address_action": True,
    }
    out = await execute_tools.run(state, mcp_client=c, config=_cfg())
    c.call_tool.assert_awaited_once()
    assert out["tool_results"][-1]["name"] == "create_address"
    assert out["tool_results"][-1].get("is_error") is not True
    assert out["pending_address_action"] is None


@pytest.mark.asyncio
async def test_use_default_address_for_preview() -> None:
    slots = {
        "address_book": [
            {
                "id": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                "isDefault": True,
                "line1": "x",
                "city": "B",
            }
        ]
    }
    state = {"user_message": "use default address for preview", "messages": [], "slots": slots}
    out = await understand.run(state, llm_service=FakeLLM())
    assert out["selected_tool_calls"][0]["name"] == "preview_order"
    assert (
        out["selected_tool_calls"][0]["arguments"]["addressId"]
        == "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
    )
