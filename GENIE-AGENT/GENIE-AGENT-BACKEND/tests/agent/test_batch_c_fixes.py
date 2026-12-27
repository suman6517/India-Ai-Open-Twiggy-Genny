import pytest
from unittest.mock import AsyncMock

from genie_agent.agent.nodes import execute_tools, understand
from genie_agent.mcp.client import MCPClient, MCPToolCallResult
from genie_agent.mcp.tool_registry import MCPToolMetadata, MCPToolRegistry
from genie_agent.mcp.errors import MCPClientError
from genie_agent.schemas.agent import IntentExtraction, IntentName


class FakeLLM:
    async def extract(self, *, schema, messages):
        return IntentExtraction(intent=IntentName.DISCOVER_RESTAURANTS, confidence=0.9)


def _registry(names):
    reg = MCPToolRegistry()
    reg.register_many([MCPToolMetadata(name=n, description=n, input_schema={"type":"object","properties":{}}) for n in names])
    return reg


def _client(reg, side_effect=None, result=None):
    c = AsyncMock(spec=MCPClient)
    c.registry = reg
    c.list_tools = AsyncMock(return_value=reg.all_tools())
    if side_effect is not None:
        c.call_tool = AsyncMock(side_effect=side_effect)
    else:
        c.call_tool = AsyncMock(return_value=result or MCPToolCallResult(name="x", content=[], structured_content={"ok": True}, is_error=False))
    c.is_non_idempotent_tool = MCPClient.is_non_idempotent_tool
    return c


@pytest.mark.asyncio
async def test_discover_restaurants_without_filters_asks_clarification():
    out = await understand.run({"user_message": "show me restaurants", "messages": [], "slots": {}}, llm_service=FakeLLM())
    assert out["selected_tool_calls"] == []
    assert "city or restaurant name" in (out.get("pending_clarification") or "").lower()


@pytest.mark.asyncio
async def test_list_addresses_failure_does_not_claim_empty():
    reg = _registry(["list_addresses"])
    client = _client(reg, side_effect=MCPClientError(code="BACKEND_ERROR", message="boom"))
    out = await execute_tools.run(
        {"selected_tool_calls":[{"name":"list_addresses","arguments":{}}], "slots":{}, "tool_results":[]},
        mcp_client=client,
        config={"configurable":{"auth_token":"t"}},
    )
    assert "can't confirm whether you have saved addresses" in (out.get("response") or "").lower()


@pytest.mark.asyncio
async def test_get_current_user_auth_failure_message():
    reg = _registry(["get_current_user"])
    client = _client(reg, side_effect=MCPClientError(code="AUTHENTICATION_REQUIRED", message="auth"))
    out = await execute_tools.run(
        {"selected_tool_calls":[{"name":"get_current_user","arguments":{}}], "slots":{}, "tool_results":[]},
        mcp_client=client,
        config={"configurable":{"auth_token":"t"}},
    )
    assert "not authenticated" in (out.get("response") or "").lower()


@pytest.mark.asyncio
async def test_update_preferences_requires_confirmation_then_executes():
    reg = _registry(["update_preferences"])
    result = MCPToolCallResult(name="update_preferences", content=[], structured_content={"data":{"dietType":"VEG"}}, is_error=False)
    client = _client(reg, result=result)
    # no confirmation
    out = await execute_tools.run(
        {"selected_tool_calls":[{"name":"update_preferences","arguments":{"dietType":"VEG"}}], "slots":{}, "tool_results":[]},
        mcp_client=client,
        config={"configurable":{"auth_token":"t"}},
    )
    assert out["tool_results"] == [] or out["tool_results"][0].get("blocked") is True
    assert "explicit confirmation" in ((out.get("pending_clarification") or "") + (out.get("response") or "")).lower()

    # confirmed
    out2 = await execute_tools.run(
        {"selected_tool_calls":[{"name":"update_preferences","arguments":{"dietType":"VEG"}}], "slots":{"pending_preference_update":{"confirmed":True,"args":{"dietType":"VEG"}}}, "tool_results":[]},
        mcp_client=client,
        config={"configurable":{"auth_token":"t"}},
    )
    assert out2["tool_results"][0]["name"] == "update_preferences"
    assert out2["tool_results"][0]["is_error"] is False
