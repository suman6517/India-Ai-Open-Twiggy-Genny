"""Understand node: intent/entity extraction and tool proposal."""

from __future__ import annotations

from typing import Any

from langchain_core.messages import HumanMessage, SystemMessage

from genie_agent.agent.llm_service import LLMService
from genie_agent.agent.prompts.system import SYSTEM_PROMPT
from genie_agent.agent.state import AgentState, ConversationSlots
from genie_agent.schemas.agent import IntentExtraction, IntentName, PlannedToolCall


def _merge_slots(existing: dict[str, Any], extracted: dict[str, Any]) -> dict[str, Any]:
    merged = {**ConversationSlots().model_dump(), **existing}
    for key, value in extracted.items():
        if value is None:
            continue
        if isinstance(value, list):
            if value:
                merged[key] = value
            continue
        if isinstance(value, str) and not value.strip():
            continue
        merged[key] = value
    return merged


def _propose_tool_calls(
    intent: str, slots: dict[str, Any]
) -> tuple[list[dict[str, Any]], str | None]:
    """Deterministically propose tool calls from LLM-extracted intent/slots."""
    calls: list[PlannedToolCall] = []
    clarification: str | None = None
    s = slots

    if intent == IntentName.DISCOVER_RESTAURANTS.value:
        args: dict[str, Any] = {}
        if s.get("city"):
            args["city"] = s["city"]
        if s.get("dish_name"):
            args["name"] = s["dish_name"]
        elif s.get("restaurant_name"):
            args["name"] = s["restaurant_name"]
        calls = [PlannedToolCall(name="search_restaurants", arguments=args)]
    elif intent == IntentName.VIEW_MENU.value:
        if s.get("restaurant_id"):
            calls = [
                PlannedToolCall(name="get_menu", arguments={"restaurantId": s["restaurant_id"]})
            ]
        elif s.get("restaurant_name"):
            calls = [
                PlannedToolCall(name="search_restaurants", arguments={"name": s["restaurant_name"]})
            ]
        else:
            clarification = "Which restaurant's menu would you like to see?"
    elif intent == IntentName.ADD_TO_CART.value:
        dish_id = s.get("dish_id")
        qty = s.get("quantity") or 1
        if dish_id:
            calls = [
                PlannedToolCall(
                    name="add_to_cart", arguments={"dishId": dish_id, "quantity": int(qty)}
                )
            ]
        else:
            clarification = "Which dish would you like to add to cart? Please specify the dish."
    elif intent == IntentName.VIEW_CART.value:
        calls = [PlannedToolCall(name="view_cart", arguments={})]
    elif intent == IntentName.PREVIEW_ORDER.value:
        if s.get("address_id"):
            calls = [
                PlannedToolCall(name="preview_order", arguments={"addressId": s["address_id"]})
            ]
        else:
            calls = [PlannedToolCall(name="list_addresses", arguments={})]
    elif intent == IntentName.TRACK_ORDER.value:
        if s.get("order_id"):
            calls = [PlannedToolCall(name="track_order", arguments={"orderId": s["order_id"]})]
        else:
            calls = [PlannedToolCall(name="list_orders", arguments={})]
    elif intent == IntentName.CANCEL_ORDER.value:
        if s.get("order_id"):
            calls = [PlannedToolCall(name="cancel_order", arguments={"orderId": s["order_id"]})]
        else:
            clarification = "Which order would you like to cancel? Please provide the order ID."
    elif intent == IntentName.GET_PROFILE.value:
        calls = [PlannedToolCall(name="get_current_user", arguments={})]
    elif intent == IntentName.GET_ALLERGIES.value:
        calls = [PlannedToolCall(name="get_allergy_profile", arguments={})]
    elif intent == IntentName.LIST_ADDRESSES.value:
        calls = [PlannedToolCall(name="list_addresses", arguments={})]
    elif intent == IntentName.LIST_ORDERS.value:
        calls = [PlannedToolCall(name="list_orders", arguments={})]
    elif intent == IntentName.GET_ORDER_DETAILS.value:
        if s.get("order_id"):
            calls = [
                PlannedToolCall(name="get_order_details", arguments={"orderId": s["order_id"]})
            ]
        else:
            calls = [PlannedToolCall(name="list_orders", arguments={})]

    return [c.model_dump() for c in calls], clarification


async def run(state: AgentState, *, llm_service: LLMService) -> dict[str, Any]:
    """Extract intent/entities and propose safe tool calls."""
    user_message = str(state.get("user_message") or "").strip()
    if not user_message:
        messages = state.get("messages") or []
        for msg in reversed(messages):
            if isinstance(msg, HumanMessage):
                user_message = str(msg.content).strip()
                break

    existing_slots = dict(state.get("slots") or {})
    prompt = (
        "Extract the user's intent and entities for a food-ordering assistant. "
        "Return only structured data. Do not invent missing information.\n\n"
        f"Known slots: {existing_slots}\n"
        f"User message: {user_message}"
    )
    try:
        extraction = await llm_service.extract(
            schema=IntentExtraction,
            messages=[SystemMessage(content=SYSTEM_PROMPT), HumanMessage(content=prompt)],
        )
    except Exception:
        return {
            "intent": IntentName.UNKNOWN.value,
            "slots": {**ConversationSlots().model_dump(), **existing_slots},
            "pending_clarification": None,
            "selected_tool_calls": [],
            "safety_blocks": [],
            "error": "llm_failure",
            "response": "I'm having trouble understanding right now. Please try again.",
        }
    if not isinstance(extraction, IntentExtraction):
        extraction = IntentExtraction.model_validate(extraction)

    merged_slots = _merge_slots(existing_slots, extraction.entities.model_dump())
    clarification = extraction.clarification_question
    if extraction.requires_clarification and not clarification:
        if extraction.missing_information:
            clarification = (
                f"Could you please provide: {', '.join(extraction.missing_information)}?"
            )
        else:
            clarification = "Could you clarify your request?"

    low_confidence = extraction.confidence < 0.55 or extraction.intent == IntentName.UNKNOWN
    needs_clarification = bool(extraction.requires_clarification or low_confidence)
    if low_confidence and not clarification:
        clarification = (
            "I didn't fully understand that. Could you rephrase what you need help with?"
        )

    tool_calls: list[dict[str, Any]] = []
    if not needs_clarification:
        tool_calls, tool_clarification = _propose_tool_calls(extraction.intent.value, merged_slots)
        if tool_clarification:
            clarification = tool_clarification
            needs_clarification = True

    return {
        "intent": extraction.intent.value,
        "slots": merged_slots,
        "pending_clarification": clarification if needs_clarification else None,
        "selected_tool_calls": tool_calls,
        "safety_blocks": list(extraction.safety_notes),
        "error": None,
    }
