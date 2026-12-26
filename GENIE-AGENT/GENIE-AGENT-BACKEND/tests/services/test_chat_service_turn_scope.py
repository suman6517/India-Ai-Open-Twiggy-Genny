from __future__ import annotations

from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest

from genie_agent.services.chat_service import ChatService


@pytest.mark.asyncio
async def test_chat_service_scopes_tool_results_per_turn(monkeypatch: pytest.MonkeyPatch) -> None:
    captured = {}

    class FakeGraph:
        async def ainvoke(self, state, config):
            captured["state"] = state
            return {
                "response": "ok",
                "tool_results": [
                    {"name": "search_restaurants", "structured_content": {"restaurants": []}}
                ],
            }

    monkeypatch.setattr(
        "genie_agent.services.chat_service.build_graph", lambda **kwargs: FakeGraph()
    )
    monkeypatch.setattr("genie_agent.services.chat_service.create_chat_model", lambda s: object())
    monkeypatch.setattr("genie_agent.services.chat_service.LLMService", lambda model: object())
    monkeypatch.setattr("genie_agent.services.chat_service.MCPClient", lambda s: object())

    settings = SimpleNamespace()
    auth = AsyncMock()
    auth.get_access_token = AsyncMock(return_value="token")
    conv = AsyncMock()
    conv.get_owned = AsyncMock(return_value=None)
    conv.append_message = AsyncMock(return_value=None)
    svc = ChatService(
        settings=settings, auth_service=auth, conversation_service=conv, checkpointer=None
    )

    cid = uuid4()
    await svc.handle_message(session_id="s1", user_id="u1", message="hi", conversation_id=cid)

    assert captured["state"]["tool_results"] == []
    assert captured["state"]["selected_tool_calls"] == []
    assert captured["state"]["tool_iterations"] == 0
