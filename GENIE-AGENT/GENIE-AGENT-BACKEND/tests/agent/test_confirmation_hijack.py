import pytest
from genie_agent.agent.nodes import understand
from genie_agent.agent.state import ConfirmationStatus
from genie_agent.schemas.agent import IntentExtraction, IntentName, ExtractedEntities


class FakeLLM:
    async def extract(self, *, schema, messages):
        return IntentExtraction(intent=IntentName.CLARIFY, confidence=0.4, entities=ExtractedEntities(), requires_clarification=True, clarification_question="Which city?")


@pytest.mark.asyncio
async def test_yes_does_not_confirm_stale_order_when_other_clarification_pending():
    out = await understand.run({
        "user_message": "Yes",
        "messages": [],
        "slots": {},
        "pending_clarification": "Which city or restaurant name should I search for?",
        "pending_confirmation": {"status": ConfirmationStatus.AWAITING_USER_CONFIRMATION.value, "confirmation_id": "c1", "address_id": "a1"},
    }, llm_service=FakeLLM())
    assert out.get("user_confirmed_order") is False
    assert not any(c.get("name") == "place_order" for c in (out.get("selected_tool_calls") or []))


@pytest.mark.asyncio
async def test_explicit_place_order_still_confirms_when_awaiting():
    out = await understand.run({
        "user_message": "yes place order",
        "messages": [],
        "slots": {},
        "pending_confirmation": {"status": ConfirmationStatus.AWAITING_USER_CONFIRMATION.value, "confirmation_id": "c1", "address_id": "a1"},
    }, llm_service=FakeLLM())
    assert out.get("user_confirmed_order") is True
    assert any(c.get("name") == "place_order" for c in (out.get("selected_tool_calls") or []))


@pytest.mark.asyncio
async def test_yes_confirms_pending_address_action_not_stale_order_confirmation():
    # Regression: address confirmation must win over unrelated awaiting order confirmation.
    out = await understand.run({
        "user_message": "YES",
        "messages": [],
        "slots": {},
        "pending_confirmation": {"status": ConfirmationStatus.AWAITING_USER_CONFIRMATION.value, "confirmation_id": "c1", "address_id": "a1"},
        "pending_address_action": {
            "action": "create_address",
            "args": {"line1": "12 MG Road", "city": "Bengaluru"},
            "summary": "Save address",
        },
    }, llm_service=FakeLLM())
    assert out.get("user_confirmed_address_action") is True
    assert any(c.get("name") == "create_address" for c in (out.get("selected_tool_calls") or []))
    assert not any(c.get("name") == "place_order" for c in (out.get("selected_tool_calls") or []))
    assert out.get("user_confirmed_order") is not True


@pytest.mark.asyncio
async def test_bare_yes_with_no_pending_action_does_not_guess():
    out = await understand.run({
        "user_message": "yes",
        "messages": [],
        "slots": {},
        "pending_confirmation": {"status": ConfirmationStatus.NONE.value},
    }, llm_service=FakeLLM())
    assert out.get("selected_tool_calls") == []
    assert "pending action" in (out.get("pending_clarification") or "").lower()
    assert out.get("user_confirmed_order") is not True
