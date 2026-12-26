"""Milestone A tests: agent state and schemas."""

import pytest
from pydantic import ValidationError

from genie_agent.agent.state import (
    AgentState,
    ConfirmationStatus,
    ConversationSlots,
    PendingConfirmation,
)
from genie_agent.schemas.chat import ChatRequest, ChatResponse
from genie_agent.schemas.conversation import ConversationDetail, ConversationSummary


def test_chat_request_validates_message() -> None:
    req = ChatRequest(message="I want biryani")
    assert req.message == "I want biryani"
    assert req.conversation_id is None


def test_chat_request_rejects_empty_message() -> None:
    with pytest.raises(ValidationError):
        ChatRequest(message="")


def test_chat_request_forbids_extra_fields() -> None:
    with pytest.raises(ValidationError):
        ChatRequest(message="hi", jwt="secret")  # type: ignore[call-arg]


def test_chat_response_shape() -> None:
    res = ChatResponse(conversation_id="c1", message="ok")
    assert res.status == "completed"


def test_conversation_schemas() -> None:
    summary = ConversationSummary(conversation_id="c1", title="Order")
    detail = ConversationDetail(conversation_id="c1", messages=[])
    assert summary.conversation_id == detail.conversation_id


def test_pending_confirmation_defaults() -> None:
    pending = PendingConfirmation()
    assert pending.status == ConfirmationStatus.NONE
    assert pending.confirmation_id is None
    assert pending.address_id is None


def test_pending_confirmation_forbids_extra_fields() -> None:
    with pytest.raises(ValidationError):
        PendingConfirmation(jwt="x")  # type: ignore[call-arg]


def test_slots_defaults_are_isolated() -> None:
    a = ConversationSlots()
    b = ConversationSlots()
    a.selected_dish_ids.append("d1")
    assert b.selected_dish_ids == []


def test_agent_state_typing_keys() -> None:
    # TypedDict runtime check: allowed keys can be used in dict construction
    state: AgentState = {
        "conversation_id": "c1",
        "user_id": "u1",
        "user_message": "hi",
        "messages": [],
        "slots": ConversationSlots().model_dump(),
        "pending_confirmation": PendingConfirmation().model_dump(),
    }
    assert state["user_id"] == "u1"
    assert "jwt" not in state
    assert "auth_token" not in state
