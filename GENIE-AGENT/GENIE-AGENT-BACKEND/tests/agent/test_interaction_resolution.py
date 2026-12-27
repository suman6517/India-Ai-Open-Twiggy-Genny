from __future__ import annotations

from typing import Any

import pytest

from genie_agent.agent.llm_service import LLMService
from genie_agent.agent.nodes import understand
from genie_agent.schemas.agent import ExtractedEntities, IntentExtraction, IntentName


class UnknownLLM(LLMService):
    def __init__(self) -> None:
        super().__init__(model=object())  # type: ignore[arg-type]

    async def extract(self, *, schema: type[Any], messages: list[Any]) -> Any:
        return IntentExtraction(intent=IntentName.UNKNOWN, confidence=0.2, entities=ExtractedEntities())


@pytest.mark.asyncio
async def test_expired_interaction_rejected() -> None:
    state = {
        "user_message": "yes",
        "messages": [],
        "slots": {},
        "pending_interaction": {
            "interaction_id": "i1",
            "kind": "confirmation",
            "prompt": "Confirm?",
            "options": [{"id": "confirm", "label": "Yes", "value": "yes"}],
            "fields": [],
            "pending_action": {"action": "create_address", "args": {"line1": "x", "city": "y"}},
            "context": {},
            "allow_text_input": True,
            "expires_at": "2000-01-01T00:00:00+00:00",
        },
    }
    out = await understand.run(state, llm_service=UnknownLLM())
    assert out["selected_tool_calls"] == []
    assert "expired" in (out.get("pending_clarification") or "").lower()
    assert out.get("pending_interaction") is None


@pytest.mark.asyncio
async def test_forged_interaction_id_rejected() -> None:
    state = {
        "user_message": "yes",
        "messages": [],
        "slots": {},
        "pending_interaction": {
            "interaction_id": "real-id",
            "kind": "confirmation",
            "prompt": "Confirm?",
            "options": [{"id": "confirm", "label": "Yes", "value": "yes"}],
            "fields": [],
            "pending_action": {"action": "create_address", "args": {"line1": "x", "city": "y"}},
            "context": {},
            "allow_text_input": True,
        },
        "interaction_response": {"interaction_id": "forged-id", "selected_option_id": "confirm", "selected_option_ids": [], "form_values": {}},
    }
    out = await understand.run(state, llm_service=UnknownLLM())
    assert out["selected_tool_calls"] == []
    assert "no longer matches" in (out.get("pending_clarification") or "").lower()


@pytest.mark.asyncio
async def test_generic_yes_without_pending_action_does_not_mutate() -> None:
    state = {"user_message": "yes", "messages": [], "slots": {}}
    out = await understand.run(state, llm_service=UnknownLLM())
    names = [c["name"] for c in out.get("selected_tool_calls", [])]
    assert "create_address" not in names
    assert "place_order" not in names
    assert "preview_order" not in names
    assert out.get("pending_clarification")


@pytest.mark.asyncio
async def test_text_confirmation_resolves_pending_interaction() -> None:
    state = {
        "user_message": "Yes",
        "messages": [],
        "slots": {},
        "pending_interaction": {
            "interaction_id": "i2",
            "kind": "confirmation",
            "prompt": "Confirm?",
            "options": [
                {"id": "confirm", "label": "Yes, save address", "value": "yes"},
                {"id": "cancel", "label": "No, cancel", "value": "no"},
            ],
            "fields": [],
            "pending_action": {"action": "create_address", "args": {"line1": "L1", "city": "Kolkata"}},
            "context": {"action_type": "create_address"},
            "allow_text_input": True,
        },
    }
    out = await understand.run(state, llm_service=UnknownLLM())
    assert out["selected_tool_calls"] == [{"name": "create_address", "arguments": {"line1": "L1", "city": "Kolkata"}}]
    assert out["pending_interaction"] is None


@pytest.mark.asyncio
async def test_replayed_interaction_after_resolution_is_rejected() -> None:
    # no active pending interaction, but client resubmits old interaction id
    state = {
        "user_message": "yes",
        "messages": [],
        "slots": {},
        "pending_interaction": None,
        "interaction_response": {"interaction_id": "old-id", "selected_option_id": "confirm", "selected_option_ids": [], "form_values": {}},
    }
    out = await understand.run(state, llm_service=UnknownLLM())
    assert out["selected_tool_calls"] == []
    assert "no longer active" in (out.get("pending_clarification") or "").lower()


@pytest.mark.asyncio
async def test_cross_conversation_interaction_submission_rejected() -> None:
    # conversation state has different active interaction than submitted id
    state = {
        "user_message": "yes",
        "messages": [],
        "slots": {},
        "pending_interaction": {
            "interaction_id": "conv-a-interaction",
            "kind": "confirmation",
            "prompt": "Confirm?",
            "options": [{"id": "confirm", "label": "Yes", "value": "yes"}],
            "fields": [],
            "pending_action": {"action": "create_address", "args": {"line1": "x", "city": "y"}},
            "context": {},
            "allow_text_input": True,
        },
        "interaction_response": {"interaction_id": "conv-b-interaction", "selected_option_id": "confirm", "selected_option_ids": [], "form_values": {}},
    }
    out = await understand.run(state, llm_service=UnknownLLM())
    assert out["selected_tool_calls"] == []
    assert "no longer matches" in (out.get("pending_clarification") or "").lower()


@pytest.mark.asyncio
async def test_forged_option_id_rejected() -> None:
    state = {
        "user_message": "yes",
        "messages": [],
        "slots": {},
        "pending_interaction": {
            "interaction_id": "i1",
            "kind": "confirmation",
            "prompt": "Confirm?",
            "options": [{"id": "confirm", "label": "Yes", "value": "yes"}],
            "fields": [],
            "pending_action": {"action": "create_address", "args": {"line1": "x", "city": "y"}},
            "context": {},
            "allow_text_input": True,
        },
        "interaction_response": {"interaction_id": "i1", "selected_option_id": "evil", "selected_option_ids": [], "form_values": {}},
    }
    out = await understand.run(state, llm_service=UnknownLLM())
    assert out["selected_tool_calls"] == []
    assert "not valid" in (out.get("pending_clarification") or "").lower()
