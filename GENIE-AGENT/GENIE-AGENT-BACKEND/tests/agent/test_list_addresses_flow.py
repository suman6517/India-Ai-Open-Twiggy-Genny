from __future__ import annotations

from typing import Any
from unittest.mock import AsyncMock

import pytest

from genie_agent.agent.nodes import execute_tools
from genie_agent.mcp.client import MCPClient, MCPToolCallResult
from genie_agent.mcp.errors import MCPToolError
from genie_agent.mcp.tool_registry import MCPToolMetadata, MCPToolRegistry


def _registry() -> MCPToolRegistry:
    reg = MCPToolRegistry()
    reg.register_many([MCPToolMetadata(name="list_addresses", description="", input_schema={"type": "object", "properties": {}})])
    return reg


def _client() -> MCPClient:
    c = AsyncMock(spec=MCPClient)
    c.registry = _registry()
    c.list_tools = AsyncMock(return_value=_registry().all_tools())
    c.is_non_idempotent_tool = MCPClient.is_non_idempotent_tool
    return c


def _cfg() -> dict[str, Any]:
    return {"configurable": {"auth_token": "t1"}}


def _state() -> dict[str, Any]:
    return {"selected_tool_calls": [{"name": "list_addresses", "arguments": {}}], "tool_iterations": 0, "tool_results": [], "slots": {}}


@pytest.mark.asyncio
async def test_list_addresses_empty_top_level() -> None:
    c = _client()
    c.call_tool = AsyncMock(return_value=MCPToolCallResult(name="list_addresses", content=[], structured_content={"addresses": [], "totalAddresses": 0}, is_error=False))
    out = await execute_tools.run(_state(), mcp_client=c, config=_cfg())
    assert out["slots"]["address_book"] == []
    assert out["response"] == "You don't have any saved addresses yet."


@pytest.mark.asyncio
async def test_list_addresses_one_address() -> None:
    c = _client()
    addr = {"id": "a1", "line1": "L1", "city": "Kolkata", "isDefault": True}
    c.call_tool = AsyncMock(return_value=MCPToolCallResult(name="list_addresses", content=[], structured_content={"addresses": [addr], "totalAddresses": 1}, is_error=False))
    out = await execute_tools.run(_state(), mcp_client=c, config=_cfg())
    assert out["slots"]["address_book"] == [addr]
    assert out.get("response") is None  # let normal rendering handle non-empty


@pytest.mark.asyncio
async def test_list_addresses_multiple_addresses() -> None:
    c = _client()
    addrs = [
        {"id": "a1", "line1": "L1", "city": "Kolkata", "isDefault": True},
        {"id": "a2", "line1": "L2", "city": "Delhi", "isDefault": False},
    ]
    c.call_tool = AsyncMock(return_value=MCPToolCallResult(name="list_addresses", content=[], structured_content={"addresses": addrs, "totalAddresses": 2}, is_error=False))
    out = await execute_tools.run(_state(), mcp_client=c, config=_cfg())
    assert len(out["slots"]["address_book"]) == 2
    assert out.get("response") is None


@pytest.mark.asyncio
async def test_list_addresses_mcp_error_does_not_claim_no_addresses() -> None:
    c = _client()
    c.call_tool = AsyncMock(side_effect=MCPToolError("boom", code="tool_error"))
    out = await execute_tools.run(_state(), mcp_client=c, config=_cfg())
    assert out["tool_results"][-1]["is_error"] is True
    assert "couldn't retrieve" in (out.get("response") or "").lower()
    assert "don't have any saved addresses" not in (out.get("response") or "").lower()
    assert "address_book" not in out.get("slots", {})


@pytest.mark.asyncio
async def test_list_addresses_invalid_shape_does_not_claim_no_addresses() -> None:
    c = _client()
    c.call_tool = AsyncMock(return_value=MCPToolCallResult(name="list_addresses", content=[], structured_content={"unexpected": "shape"}, is_error=False))
    out = await execute_tools.run(_state(), mcp_client=c, config=_cfg())
    assert "couldn't confirm" in (out.get("response") or "").lower()
    assert "don't have any saved addresses" not in (out.get("response") or "").lower()
    assert "address_book" not in out.get("slots", {})


@pytest.mark.asyncio
async def test_list_addresses_legacy_data_wrapper_supported() -> None:
    c = _client()
    addrs = [{"id": "a1", "line1": "L1", "city": "Kolkata", "isDefault": False}]
    c.call_tool = AsyncMock(
        return_value=MCPToolCallResult(
            name="list_addresses",
            content=[],
            structured_content={"data": {"addresses": addrs}},
            is_error=False,
        )
    )
    out = await execute_tools.run(_state(), mcp_client=c, config=_cfg())
    assert out["slots"]["address_book"] == addrs
