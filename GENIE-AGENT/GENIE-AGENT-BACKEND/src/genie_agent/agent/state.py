"""LangGraph agent state."""

from __future__ import annotations

from enum import StrEnum
from typing import Annotated, Any, TypedDict

from langchain_core.messages import AnyMessage
from langgraph.graph.message import add_messages
from pydantic import BaseModel, ConfigDict, Field


class ConfirmationStatus(StrEnum):
    """Deterministic order-confirmation state."""

    NONE = "none"
    PREVIEWED = "previewed"
    AWAITING_USER_CONFIRMATION = "awaiting_user_confirmation"
    CONFIRMED = "confirmed"
    ORDER_PLACED = "order_placed"
    EXPIRED = "expired"
    INVALIDATED = "invalidated"
    REJECTED = "rejected"


class PendingConfirmation(BaseModel):
    """Trusted confirmation snapshot derived from preview_order result."""

    model_config = ConfigDict(extra="forbid")

    status: ConfirmationStatus = ConfirmationStatus.NONE
    confirmation_id: str | None = None
    address_id: str | None = None
    cart_id: str | None = None
    cart_version: int | None = None
    item_total: float | None = None
    grand_total: float | None = None
    currency: str | None = None
    confirmation_required: bool | None = None
    expires_at: str | None = None
    preview_summary: str | None = None


class ConversationSlots(BaseModel):
    """Conversation memory slots extracted from turns/tool results."""

    model_config = ConfigDict(extra="forbid")

    selected_restaurant_id: str | None = None
    selected_restaurant_name: str | None = None
    restaurant_candidates: list[dict[str, str]] = Field(default_factory=list)
    pending_restaurant_details: dict[str, Any] | None = None
    selected_dish_ids: list[str] = Field(default_factory=list)
    selected_dish_names: list[str] = Field(default_factory=list)
    cart_item_ids: list[str] = Field(default_factory=list)
    selected_address_id: str | None = None
    last_order_id: str | None = None
    quantity: int | None = None
    budget_limit: float | None = None
    dietary_preference: str | None = None
    allergens: list[str] = Field(default_factory=list)
    allergy_profile_known: bool = False
    pending_allergy_check: dict[str, Any] | None = None
    pending_address_save: dict[str, Any] | None = None
    address_book: list[dict[str, Any]] = Field(default_factory=list)
    city: str | None = None


class AgentState(TypedDict, total=False):
    """Graph state. Must never contain raw JWTs or secrets."""

    messages: Annotated[list[AnyMessage], add_messages]
    conversation_id: str
    user_id: str
    user_message: str
    intent: str | None
    slots: dict[str, Any]
    pending_clarification: str | None
    pending_confirmation: dict[str, Any]
    pending_cancellation: dict[str, Any]
    pending_address_action: dict[str, Any]
    pending_interaction: dict[str, Any] | None
    interaction_response: dict[str, Any] | None
    user_confirmed_order: bool
    user_confirmed_cancellation: bool
    user_confirmed_address_action: bool
    selected_tool_calls: list[dict[str, Any]]
    tool_results: list[dict[str, Any]]
    tool_iterations: int
    safety_blocks: list[str]
    response: str
    error: str | None
