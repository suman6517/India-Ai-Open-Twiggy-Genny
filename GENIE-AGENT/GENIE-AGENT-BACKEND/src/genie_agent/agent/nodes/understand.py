"""Understand node: intent/entity extraction and tool proposal."""
# ruff: noqa: E501

from __future__ import annotations

from typing import Any

from langchain_core.messages import HumanMessage, SystemMessage

from genie_agent.agent.llm_service import LLMService
from genie_agent.agent.prompts.system import SYSTEM_PROMPT
from genie_agent.agent.state import AgentState, ConfirmationStatus, ConversationSlots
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


def _is_explicit_confirmation(text: str) -> bool:
    t = text.strip().lower()
    return t in {
        "yes",
        "yes please",
        "confirm",
        "confirm order",
        "place order",
        "i confirm",
        "yes, place it",
        "yes place it",
        "yes place the order",
    }


def _is_explicit_denial(text: str) -> bool:
    return text.strip().lower() in {"no", "nope", "cancel", "stop", "don't place", "do not place"}


def _resolve_restaurant_reference(user_message: str, slots: dict[str, Any]) -> dict[str, Any]:
    """Resolve restaurant name/ordinal/pronoun using stored candidates. No ID invention."""
    resolved = dict(slots)
    candidates = [
        c
        for c in (slots.get("restaurant_candidates") or [])
        if isinstance(c, dict) and c.get("id") and c.get("name")
    ]
    msg = (user_message or "").strip().lower()

    # Ordinal reference
    ordinals = {
        "first": 0,
        "1st": 0,
        "second": 1,
        "2nd": 1,
        "third": 2,
        "3rd": 2,
        "fourth": 3,
        "4th": 3,
        "fifth": 4,
        "5th": 4,
    }
    for word, idx in ordinals.items():
        if (
            word in msg
            and ("restaurant" in msg or "one" in msg or "option" in msg or "menu" in msg)
            and 0 <= idx < len(candidates)
        ):
            c = candidates[idx]
            resolved["selected_restaurant_id"] = str(c["id"])
            resolved["selected_restaurant_name"] = str(c["name"])
            resolved["restaurant_id"] = str(c["id"])
            resolved["restaurant_name"] = str(c["name"])
            return resolved

    # Explicit name match against candidates
    name_hint = str(slots.get("restaurant_name") or "").strip().lower()
    # also try to detect candidate name mentioned in message
    mentioned = []
    for c in candidates:
        cname = str(c["name"]).strip().lower()
        if cname and cname in msg:
            mentioned.append(c)
    if not mentioned and name_hint:
        mentioned = [c for c in candidates if str(c["name"]).strip().lower() == name_hint]
        if not mentioned:
            mentioned = [
                c
                for c in candidates
                if name_hint in str(c["name"]).strip().lower()
                or str(c["name"]).strip().lower() in name_hint
            ]
    if len(mentioned) == 1:
        c = mentioned[0]
        resolved["selected_restaurant_id"] = str(c["id"])
        resolved["selected_restaurant_name"] = str(c["name"])
        resolved["restaurant_id"] = str(c["id"])
        resolved["restaurant_name"] = str(c["name"])
        resolved.pop("_restaurant_ambiguous", None)
        return resolved
    if len(mentioned) > 1:
        resolved["_restaurant_ambiguous"] = [str(c["name"]) for c in mentioned[:5]]
        return resolved

    # Pronoun/reference to previously selected restaurant
    pronoun_patterns = [
        "its menu",
        "it's menu",
        "show me its",
        "their menu",
        "that restaurant",
        "this restaurant",
        "from there",
        "from it",
    ]
    if any(p in msg for p in pronoun_patterns):
        if resolved.get("selected_restaurant_id"):
            resolved["restaurant_id"] = resolved["selected_restaurant_id"]
            if resolved.get("selected_restaurant_name"):
                resolved["restaurant_name"] = resolved["selected_restaurant_name"]
            return resolved
        if len(candidates) == 1:
            c = candidates[0]
            resolved["selected_restaurant_id"] = str(c["id"])
            resolved["selected_restaurant_name"] = str(c["name"])
            resolved["restaurant_id"] = str(c["id"])
            resolved["restaurant_name"] = str(c["name"])
            return resolved

    # If slots already have selected restaurant and message refers to menu/order without naming another
    if resolved.get("selected_restaurant_id") and not name_hint and not candidates:
        resolved["restaurant_id"] = (
            resolved.get("restaurant_id") or resolved["selected_restaurant_id"]
        )
    return resolved


def _is_explicit_address_save_intent(message: str) -> bool:
    m = (message or "").lower()
    action = any(
        k in m
        for k in [
            "save address",
            "add address",
            "create address",
            "store address",
            "save my address",
            "add my address",
            "create my address",
        ]
    )
    # avoid accidental triggers like "what is my address"
    if "what" in m or "show" in m or "list" in m:
        # but allow "show? no" - only block pure query forms
        if not action:
            return False
        if m.strip().startswith(("show", "list", "what")):
            return False
    return action


def _extract_address_fields(message: str) -> dict[str, Any]:
    """Extract address fields only from explicit user-provided key:value patterns."""
    text = message or ""
    patterns = {
        "line1": r"(?:line1|address line 1|address1)\s*[:=]\s*([^,\n]+)",
        "line2": r"(?:line2|address line 2|address2)\s*[:=]\s*([^,\n]+)",
        "city": r"(?:city)\s*[:=]\s*([^,\n]+)",
        "state": r"(?:state)\s*[:=]\s*([^,\n]+)",
        "postalCode": r"(?:postal\s*code|pincode|zip)\s*[:=]\s*([^,\n]+)",
        "label": r"(?:label)\s*[:=]\s*([^,\n]+)",
        "contactPhone": r"(?:contact\s*phone|phone)\s*[:=]\s*([^,\n]+)",
    }
    import re

    out: dict[str, Any] = {}
    for key, pat in patterns.items():
        m = re.search(pat, text, flags=re.IGNORECASE)
        if m:
            val = m.group(1).strip().strip("\"'")
            if val:
                out[key] = val
    # default flag only when explicitly stated
    if re.search(
        r"\b(make\s+default|default\s+address|is\s*default\s*[:=]\s*true|set\s+as\s+default)\b",
        text,
        flags=re.IGNORECASE,
    ):
        out["isDefault"] = True
    return out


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
    merged_slots = _resolve_restaurant_reference(user_message, merged_slots)
    if merged_slots.get("_restaurant_ambiguous"):
        names = merged_slots.pop("_restaurant_ambiguous")
        return {
            "intent": extraction.intent.value,
            "slots": merged_slots,
            "pending_clarification": f"I found multiple matching restaurants ({', '.join(names)}). Which one do you mean?",
            "selected_tool_calls": [],
            "safety_blocks": [],
            "error": None,
        }

    # If user clearly asked for menu and we resolved a restaurant, prefer VIEW_MENU.
    msg_lower = user_message.lower()
    asks_menu = any(
        k in msg_lower for k in ["menu", "dishes", "what do they have", "what does", "show items"]
    )
    if (
        asks_menu
        and merged_slots.get("restaurant_id")
        and extraction.intent
        in {IntentName.DISCOVER_RESTAURANTS, IntentName.VIEW_MENU, IntentName.UNKNOWN}
    ):
        extraction = extraction.model_copy(
            update={
                "intent": IntentName.VIEW_MENU,
                "requires_clarification": False,
                "missing_information": [],
            }
        )
    pending_allergy = dict((merged_slots.get("pending_allergy_check") or {}) or {})
    if pending_allergy.get("asked") and not pending_allergy.get("resolved"):
        ans = user_message.strip().lower()
        if pending_allergy.get("needs_consent"):
            if ans in {"yes, save it", "yes save it", "i consent", "yes i consent", "confirm save"}:
                pending_allergy["consent_granted"] = True
                merged_slots["pending_allergy_check"] = pending_allergy
                allergens_to_save = list(
                    dict.fromkeys(
                        [
                            *(merged_slots.get("allergens") or []),
                            *(pending_allergy.get("allergens") or []),
                        ]
                    )
                )
                return {
                    "intent": "get_allergies",
                    "slots": merged_slots,
                    "pending_clarification": None,
                    "selected_tool_calls": [
                        {
                            "name": "update_allergy_profile",
                            "arguments": {"allergens": allergens_to_save, "confirmUpdate": True},
                        }
                    ],
                    "safety_blocks": [],
                    "error": None,
                }
            if ans in {"no", "nope", "no do not save it", "do not save", "don't save"}:
                merged_slots["pending_allergy_check"] = {"resolved": True, "saved": False}
                return {
                    "intent": "clarify",
                    "slots": merged_slots,
                    "pending_clarification": None,
                    "selected_tool_calls": [],
                    "safety_blocks": [],
                    "error": None,
                    "response": "Okay, I won't save that allergy information. I still can't add the dish because allergen safety is not confirmed.",
                }
            return {
                "intent": "clarify",
                "slots": merged_slots,
                "pending_clarification": "I need explicit consent to save your allergy profile. Please answer 'yes, save it' or 'no, do not save it'.",
                "selected_tool_calls": [],
                "safety_blocks": [],
                "error": None,
            }
        if ans in {"yes", "y", "yes i am", "i am allergic", "allergic"}:
            pending_allergy["needs_consent"] = True
            merged_slots["pending_allergy_check"] = pending_allergy
            asked = pending_allergy.get("allergens") or []
            return {
                "intent": "clarify",
                "slots": merged_slots,
                "pending_clarification": f"I can update your allergy profile to include {', '.join([str(a).lower() for a in asked])}. Do you explicitly consent to saving this allergy information? Please answer 'yes, save it' or 'no, do not save it'.",
                "selected_tool_calls": [],
                "safety_blocks": [],
                "error": None,
            }
        if ans in {"no", "n", "no i am not", "not allergic"}:
            merged_slots["pending_allergy_check"] = {
                "resolved": True,
                "saved": False,
                "declined_allergens": pending_allergy.get("allergens") or [],
            }
            return {
                "intent": "clarify",
                "slots": merged_slots,
                "pending_clarification": None,
                "selected_tool_calls": [],
                "safety_blocks": [],
                "error": None,
                "response": "Thanks for clarifying. I won't add that allergen to your profile. I still cannot treat undeclared dish allergen information as safe.",
            }
        # if unrelated answer, fall through to normal extraction
    # Explicit address save (non-idempotent mutation) - only on explicit user request.
    if _is_explicit_address_save_intent(user_message):
        addr_fields = _extract_address_fields(user_message)
        required_missing = [
            k for k in ("line1", "city") if not str(addr_fields.get(k) or "").strip()
        ]
        if required_missing:
            merged_slots["pending_address_save"] = {"intent": True, "fields": addr_fields}
            return {
                "intent": extraction.intent.value,
                "slots": merged_slots,
                "pending_clarification": (
                    "I can save that address, but I need the required field(s): "
                    + ", ".join(required_missing)
                    + ". Please provide them as 'line1: ... , city: ...' (optional: line2, state, postalCode, label, contactPhone)."
                ),
                "selected_tool_calls": [],
                "safety_blocks": [],
                "error": None,
            }
        merged_slots["pending_address_save"] = {
            "intent": True,
            "fields": addr_fields,
            "confirmed_intent": True,
        }
        return {
            "intent": extraction.intent.value,
            "slots": merged_slots,
            "pending_clarification": None,
            "selected_tool_calls": [{"name": "create_address", "arguments": addr_fields}],
            "safety_blocks": [],
            "error": None,
        }

    pending_raw = state.get("pending_confirmation") or {}
    pending_status = str((pending_raw or {}).get("status") or "")
    pending_cancel = state.get("pending_cancellation") or {}
    user_confirmed_order = False
    user_confirmed_cancellation = False
    if pending_cancel and pending_cancel.get("order_id"):
        if _is_explicit_confirmation(user_message) or user_message.strip().lower() in {
            "yes cancel",
            "confirm cancel",
            "yes cancel order",
        }:
            user_confirmed_cancellation = True
        elif _is_explicit_denial(user_message):
            return {
                "intent": "cancel_order",
                "slots": _merge_slots(existing_slots, {}),
                "pending_clarification": None,
                "selected_tool_calls": [],
                "safety_blocks": [],
                "error": None,
                "user_confirmed_cancellation": False,
                "pending_cancellation": {},
                "response": "Okay, I won't cancel the order.",
            }
        elif user_message.strip().lower() in {"ok", "okay", "sure", "fine", "yep", "yeah"}:
            return {
                "intent": "cancel_order",
                "slots": _merge_slots(existing_slots, {}),
                "pending_clarification": (
                    "I need explicit confirmation. Please reply with 'yes' to cancel that order, "
                    "or 'no' to keep it."
                ),
                "selected_tool_calls": [],
                "safety_blocks": [],
                "error": None,
                "user_confirmed_cancellation": False,
            }
    if pending_status == ConfirmationStatus.AWAITING_USER_CONFIRMATION.value:
        if _is_explicit_confirmation(user_message):
            user_confirmed_order = True
        elif _is_explicit_denial(user_message):
            return {
                "intent": extraction.intent.value,
                "slots": merged_slots,
                "pending_clarification": None,
                "selected_tool_calls": [],
                "safety_blocks": [],
                "error": None,
                "user_confirmed_order": False,
                "pending_confirmation": {
                    **pending_raw,
                    "status": ConfirmationStatus.REJECTED.value,
                },
                "response": "Okay, I won't place the order.",
            }
        elif user_message.strip().lower() in {"ok", "okay", "sure", "fine", "yep", "yeah"}:
            return {
                "intent": extraction.intent.value,
                "slots": merged_slots,
                "pending_clarification": (
                    "I need explicit confirmation. Please reply with 'yes' to place the order, "
                    "or 'no' to cancel."
                ),
                "selected_tool_calls": [],
                "safety_blocks": [],
                "error": None,
                "user_confirmed_order": False,
            }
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
    if user_confirmed_cancellation and pending_cancel.get("order_id"):
        tool_calls = [
            {"name": "cancel_order", "arguments": {"orderId": pending_cancel["order_id"]}}
        ]
        needs_clarification = False
        clarification = None
    elif user_confirmed_order:
        cid = (pending_raw or {}).get("confirmation_id")
        aid = (pending_raw or {}).get("address_id")
        if cid and aid:
            tool_calls = [
                {
                    "name": "place_order",
                    "arguments": {"confirmationId": cid, "addressId": aid, "confirm": True},
                }
            ]
            needs_clarification = False
            clarification = None
        else:
            needs_clarification = True
            clarification = "I need a valid preview confirmation before placing the order."
    elif not needs_clarification:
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
        "user_confirmed_order": user_confirmed_order,
        "user_confirmed_cancellation": user_confirmed_cancellation,
    }
