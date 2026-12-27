from __future__ import annotations

from typing import Any
from unittest.mock import AsyncMock

import pytest
from langchain_core.messages import AIMessage

from genie_agent.agent.graph import build_graph
from genie_agent.agent.llm_service import LLMService
from genie_agent.mcp.client import MCPClient, MCPToolCallResult
from genie_agent.mcp.tool_registry import MCPToolMetadata, MCPToolRegistry
from genie_agent.schemas.agent import ExtractedEntities, IntentExtraction, IntentName


class CaptureLLM(LLMService):
    def __init__(self) -> None:
        super().__init__(model=object())  # type: ignore[arg-type]
        self.prompts: list[str] = []

    async def extract(self, *, schema: type[Any], messages: list[Any]) -> Any:
        return IntentExtraction(intent=IntentName.GET_PROFILE, confidence=0.9, entities=ExtractedEntities())

    async def complete_text(self, messages: list[Any]) -> str:
        for m in messages:
            self.prompts.append(str(getattr(m, "content", "")))
        return "Your budget limit is not configured."


def _registry() -> MCPToolRegistry:
    reg = MCPToolRegistry()
    reg.register_many([MCPToolMetadata(name="get_current_user", description="", input_schema={"type": "object", "properties": {}})])
    return reg


def _client() -> MCPClient:
    c = AsyncMock(spec=MCPClient)
    c.registry = _registry()
    c.list_tools = AsyncMock(return_value=_registry().all_tools())
    c.is_non_idempotent_tool = MCPClient.is_non_idempotent_tool
    c.call_tool = AsyncMock(return_value=MCPToolCallResult(
        name="get_current_user",
        content=[],
        structured_content={"id":"u1","email":"a@b.com","displayName":"Suman","dietType":"VEG","city":"Bengaluru","budgetLimit":None,"confirmationThreshold":2000},
        is_error=False,
    ))
    return c


@pytest.mark.asyncio
async def test_profile_graph_uses_tool_result_and_preserves_null_budget() -> None:
    llm = CaptureLLM()
    client = _client()
    graph = build_graph(llm_service=llm, mcp_client=client)
    result = await graph.ainvoke(
        {"user_message": "Show my profile", "messages": [], "slots": {}},
        config={"configurable": {"thread_id": "t1", "auth_token": "tok"}},
    )
    # tool was called
    client.call_tool.assert_awaited()
    assert result["tool_results"][0]["name"] == "get_current_user"
    # prompt context contains actual budgetLimit null, not invented 500
    joined = "\n".join(llm.prompts)
    assert "budgetLimit" in joined
    assert "null" in joined.lower()
    assert "500" not in joined
    assert "passwordHash" not in joined


class AllergyLLM(LLMService):
    def __init__(self) -> None:
        super().__init__(model=object())  # type: ignore[arg-type]
        self.prompts: list[str] = []

    async def extract(self, *, schema: type[Any], messages: list[Any]) -> Any:
        return IntentExtraction(intent=IntentName.GET_ALLERGIES, confidence=0.9, entities=ExtractedEntities())

    async def complete_text(self, messages: list[Any]) -> str:
        for m in messages:
            self.prompts.append(str(getattr(m, "content", "")))
        return "You have peanut allergy saved."


@pytest.mark.asyncio
async def test_allergy_profile_graph_reaches_agent() -> None:
    reg = MCPToolRegistry()
    reg.register_many([MCPToolMetadata(name="get_allergy_profile", description="", input_schema={"type": "object", "properties": {}})])
    c = AsyncMock(spec=MCPClient)
    c.registry = reg
    c.list_tools = AsyncMock(return_value=reg.all_tools())
    c.is_non_idempotent_tool = MCPClient.is_non_idempotent_tool
    c.call_tool = AsyncMock(return_value=MCPToolCallResult(name="get_allergy_profile", content=[], structured_content={"allergens":["peanut"],"supportedAllergens":["PEANUT"]}, is_error=False))
    llm = AllergyLLM()
    graph = build_graph(llm_service=llm, mcp_client=c)
    result = await graph.ainvoke({"user_message":"Show my allergies","messages":[],"slots":{}}, config={"configurable":{"thread_id":"t2","auth_token":"tok"}})
    c.call_tool.assert_awaited()
    assert result["tool_results"][0]["name"] == "get_allergy_profile"
    assert result["tool_results"][0]["structured_content"]["allergens"] == ["peanut"]
