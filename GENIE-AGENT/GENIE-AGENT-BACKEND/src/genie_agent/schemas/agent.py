"""Internal agent schemas."""

from enum import StrEnum

from pydantic import BaseModel, ConfigDict, Field


class IntentName(StrEnum):
    """Supported high-level user intents."""

    DISCOVER_RESTAURANTS = "discover_restaurants"
    GET_RESTAURANT_DETAILS = "get_restaurant_details"
    VIEW_MENU = "view_menu"
    ADD_TO_CART = "add_to_cart"
    VIEW_CART = "view_cart"
    PREVIEW_ORDER = "preview_order"
    CONFIRM_ORDER = "confirm_order"
    TRACK_ORDER = "track_order"
    CANCEL_ORDER = "cancel_order"
    GET_PROFILE = "get_profile"
    GET_ALLERGIES = "get_allergies"
    LIST_ADDRESSES = "list_addresses"
    LIST_ORDERS = "list_orders"
    GET_ORDER_DETAILS = "get_order_details"
    CLARIFY = "clarify"
    GREETING = "greeting"
    UNKNOWN = "unknown"


class ExtractedEntities(BaseModel):
    """Entities/constraints extracted from a user message."""

    model_config = ConfigDict(extra="forbid")

    city: str | None = None
    restaurant_name: str | None = None
    restaurant_id: str | None = None
    dish_name: str | None = None
    dish_id: str | None = None
    quantity: int | None = Field(default=None, ge=1, le=99)
    budget_limit: float | None = Field(default=None, ge=0)
    dietary_preference: str | None = None
    allergens: list[str] = Field(default_factory=list)
    address_id: str | None = None
    order_id: str | None = None
    confirmation: bool | None = None
    free_text: str | None = None


class IntentExtraction(BaseModel):
    """Structured LLM output for intent/entity extraction."""

    model_config = ConfigDict(extra="forbid")

    intent: IntentName
    confidence: float = Field(ge=0.0, le=1.0)
    entities: ExtractedEntities = Field(default_factory=ExtractedEntities)
    missing_information: list[str] = Field(default_factory=list)
    requires_clarification: bool = False
    clarification_question: str | None = None
    safety_notes: list[str] = Field(default_factory=list)


class PlannedToolCall(BaseModel):
    """A proposed MCP tool call."""

    model_config = ConfigDict(extra="forbid")

    name: str = Field(min_length=1)
    arguments: dict[str, object] = Field(default_factory=dict)
    reason: str | None = None


class ToolPlan(BaseModel):
    """LLM-proposed tool plan."""

    model_config = ConfigDict(extra="forbid")

    tool_calls: list[PlannedToolCall] = Field(default_factory=list)
    requires_clarification: bool = False
    clarification_question: str | None = None
