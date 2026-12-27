"""Execute MCP tools node with deterministic guardrails."""
# ruff: noqa: E501

from __future__ import annotations

import re

from typing import Any

from langchain_core.runnables import RunnableConfig

from genie_agent.agent.state import AgentState, ConfirmationStatus, PendingConfirmation
from genie_agent.agent.tool_policy import is_mutation_tool, is_tool_allowed
from genie_agent.guardrails import allergens, budget, confirmation, diet
from genie_agent.mcp.client import MCPClient
from genie_agent.mcp.errors import MCPClientError

_CART_MUTATIONS = {"add_to_cart", "update_cart_item", "remove_cart_item"}


def _get_auth_token(config: RunnableConfig | None) -> str | None:
    configurable = (config or {}).get("configurable") or {}
    token = configurable.get("auth_token")
    if isinstance(token, str) and token.strip():
        return token.strip()
    return None


def _pending(state: AgentState) -> PendingConfirmation:
    raw = state.get("pending_confirmation") or {}
    if isinstance(raw, PendingConfirmation):
        return raw
    if isinstance(raw, dict):
        try:
            return PendingConfirmation.model_validate(raw)
        except Exception:
            return PendingConfirmation()
    return PendingConfirmation()


def _find_dish(state: AgentState, dish_id: str | None) -> dict[str, Any] | None:
    if not dish_id:
        return None
    for result in reversed(list(state.get("tool_results") or [])):
        sc = result.get("structured_content") if isinstance(result, dict) else None
        if not isinstance(sc, dict):
            continue
        candidates: list[Any] = []
        for key in ("items", "dishes", "restaurants"):
            if isinstance(sc.get(key), list):
                candidates.extend(sc[key])
        data = sc.get("data")
        if isinstance(data, dict):
            for key in ("items", "dishes", "content"):
                if isinstance(data.get(key), list):
                    candidates.extend(data[key])
        if isinstance(data, list):
            candidates.extend(data)
        for item in candidates:
            if not isinstance(item, dict):
                continue
            item_id = str(item.get("id") or item.get("dishId") or item.get("dish_id") or "")
            if dish_id and item_id == dish_id:
                return item
    slots = state.get("slots") or {}
    # Use active menu candidates persisted in slots (survives turn-to-turn state).
    for item in (slots.get("menu_dishes") or []):
        if isinstance(item, dict) and str(item.get("id") or item.get("dishId") or item.get("dish_id") or "") == dish_id:
            return item
    if slots.get("dish_id") == dish_id and slots.get("dish_details"):
        details = slots.get("dish_details")
        if isinstance(details, dict):
            return details
    return None


async def _fetch_allergy_profile(
    mcp_client: MCPClient, auth_token: str
) -> tuple[list[str] | None, str | None]:
    try:
        result = await mcp_client.call_tool(
            name="get_allergy_profile", arguments={}, auth_token=auth_token
        )
    except MCPClientError as exc:
        return None, exc.message
    if result.is_error:
        return None, "Allergy profile lookup failed."
    sc = result.structured_content or {}
    data = sc.get("data") if isinstance(sc.get("data"), dict) else sc
    if not isinstance(data, dict) or "allergens" not in data:
        return None, "Allergy profile response was malformed."
    raw = data.get("allergens")
    if raw is None:
        return [], None  # explicit empty/none
    if not isinstance(raw, list):
        return None, "Allergy profile response was malformed."
    if not all(isinstance(x, (str, int, float)) for x in raw):
        return None, "Allergy profile response was malformed."
    return [str(x) for x in raw], None


async def run(
    state: AgentState,
    *,
    mcp_client: MCPClient,
    config: RunnableConfig | None = None,
    max_iterations: int = 4,
) -> dict[str, Any]:
    """Execute selected tool calls via MCP client."""
    selected = list(state.get("selected_tool_calls") or [])
    if not selected:
        return {"selected_tool_calls": []}

    iterations = int(state.get("tool_iterations") or 0)
    if iterations >= max_iterations:
        return {
            "selected_tool_calls": [],
            "error": "tool_iteration_limit",
            "safety_blocks": [*(state.get("safety_blocks") or []), "Tool iteration limit reached."],
        }

    auth_token = _get_auth_token(config)
    if not auth_token:
        return {
            "selected_tool_calls": [],
            "error": "missing_auth_token",
            "response": "Authentication is required to perform this action.",
        }

    if not mcp_client.registry.names():
        try:
            await mcp_client.list_tools(auth_token=auth_token)
        except MCPClientError as exc:
            return {
                "selected_tool_calls": [],
                "error": exc.code,
                "response": f"I couldn't access tools right now: {exc.message}",
            }

    known_tools = set(mcp_client.registry.names())
    results = list(state.get("tool_results") or [])
    safety_blocks = list(state.get("safety_blocks") or [])
    pending = _pending(state)
    slots = dict(state.get("slots") or {})

    for call in selected:
        name = str(call.get("name") or "").strip()
        args = call.get("arguments") or {}
        if not isinstance(args, dict):
            args = {}
        if not name:
            safety_blocks.append("Skipped invalid empty tool name.")
            continue
        if name not in known_tools:
            safety_blocks.append(f"Tool '{name}' is not available.")
            continue
        if not is_tool_allowed(name):
            # Exception: update_preferences is allowed only through deterministic
            # explicit-confirmation flow (MCP also requires confirmUpdate=true).
            pending_pref = slots.get("pending_preference_update") or {}
            if name == "update_preferences" and pending_pref.get("confirmed"):
                pass
            elif name == "update_preferences":
                safety_blocks.append("Preference updates require explicit user confirmation.")
                results.append({"name": name, "blocked": True, "reason": "confirmation_required"})
                return {
                    "selected_tool_calls": [],
                    "tool_results": results,
                    "safety_blocks": safety_blocks,
                    "slots": slots,
                    "pending_clarification": "I can only update preferences after explicit confirmation. Please reply with 'yes' to save the requested preference change, or 'no' to cancel.",
                }
            else:
                safety_blocks.append(f"Tool '{name}' is blocked by application policy.")
                results.append({"name": name, "blocked": True, "reason": "policy_blocked"})
                continue

        if name == "add_to_cart":
            dish_id = str(args.get("dishId") or args.get("dish_id") or "")
            qty = args.get("quantity")
            if not dish_id or not isinstance(qty, int) or qty < 1:
                return {
                    "pending_clarification": "I need a valid dish and quantity before adding to cart.",
                    "selected_tool_calls": [],
                    "tool_results": results,
                    "safety_blocks": safety_blocks,
                    "slots": slots,
                }
            dish = _find_dish(state, dish_id)
            if dish is None:
                return {
                    "pending_clarification": "I need to confirm the dish details (diet/allergens/availability) before adding to cart. Please select the dish from a menu first.",
                    "selected_tool_calls": [],
                    "tool_results": results,
                    "safety_blocks": safety_blocks,
                    "slots": slots,
                }

            # Ensure allergy profile is known before safety decision.
            if not bool(slots.get("allergy_profile_known")):
                profile_allergens, err = await _fetch_allergy_profile(mcp_client, auth_token)
                if err:
                    return {
                        "selected_tool_calls": [],
                        "tool_results": results,
                        "safety_blocks": safety_blocks,
                        "response": f"I couldn't verify your allergy profile right now: {err}",
                    }
                slots["allergens"] = profile_allergens or []
                slots["allergy_profile_known"] = True
                results.append(
                    {
                        "name": "get_allergy_profile",
                        "structured_content": {"allergens": slots["allergens"]},
                        "is_error": False,
                        "mutation": False,
                    }
                )

            dish_allergens_raw = dish.get("allergens") or []
            if not isinstance(dish_allergens_raw, list):
                dish_allergens_raw = []
            dish_allergens = {
                allergens.normalize_allergen(str(a)) for a in dish_allergens_raw if str(a).strip()
            }
            saved = allergens.normalize_allergens(slots.get("allergens"))
            declared = dish.get("allergensDeclared")
            if declared is None:
                declared = dish.get("allergens_declared")

            # Existing saved allergy conflict -> block immediately.
            conflict = sorted(saved.intersection(dish_allergens))
            if conflict:
                safety_blocks.append(f"Allergy conflict: {', '.join(conflict)}")
                return {
                    "selected_tool_calls": [],
                    "tool_results": results,
                    "safety_blocks": safety_blocks,
                    "slots": slots,
                    "response": f"Your profile indicates an allergy to {', '.join(conflict)}. I can't add this dish because it contains {', '.join(conflict)}. Would you like me to find another option with verified allergen information?",
                }

            # Scenario B: dish contains allergens and user has no saved allergy record for them.
            unresolved = [a for a in sorted(dish_allergens) if a not in saved]
            pending_allergy = slots.get("pending_allergy_check") or {}
            if unresolved and not saved and not pending_allergy.get("resolved"):
                slots["pending_allergy_check"] = {
                    "allergens": unresolved,
                    "dish_id": dish_id,
                    "dish_name": dish.get("name"),
                    "asked": True,
                }
                return {
                    "selected_tool_calls": [],
                    "tool_results": results,
                    "safety_blocks": safety_blocks,
                    "slots": slots,
                    "pending_clarification": f"This dish contains {', '.join(unresolved).lower()}. Do you have an allergy to {', '.join(unresolved).lower()}?",
                }

            # If user said yes earlier but consent not given/updated yet
            if pending_allergy.get("needs_consent"):
                asked = pending_allergy.get("allergens") or unresolved
                return {
                    "selected_tool_calls": [],
                    "tool_results": results,
                    "safety_blocks": safety_blocks,
                    "slots": slots,
                    "pending_clarification": f"I can update your allergy profile to include {', '.join(asked).lower()}. Do you explicitly consent to saving this allergy information? Please answer 'yes, save it' or 'no, do not save it'.",
                }

            diet_ok, diet_reason = diet.is_dish_allowed(slots.get("dietary_preference"), dish)
            if not diet_ok:
                safety_blocks.append(diet_reason or "Dietary restriction conflict.")
                return {
                    "selected_tool_calls": [],
                    "tool_results": results,
                    "safety_blocks": safety_blocks,
                    "slots": slots,
                    "response": f"I can't add that item: {diet_reason}",
                }
            allergen_ok, allergen_reason = allergens.check_dish_allergens(
                slots.get("allergens"), dish
            )
            if not allergen_ok:
                # If undeclared and user already answered no for this allergen in conversation, still unsafe because undeclared.
                safety_blocks.append(allergen_reason or "Allergen conflict.")
                return {
                    "selected_tool_calls": [],
                    "tool_results": results,
                    "safety_blocks": safety_blocks,
                    "slots": slots,
                    "response": f"I can't add that item: {allergen_reason}",
                }

        if name == "update_allergy_profile":
            # Guarded: only allow when explicit consent was captured.
            pending_allergy = slots.get("pending_allergy_check") or {}
            if not pending_allergy.get("consent_granted"):
                return {
                    "selected_tool_calls": [],
                    "tool_results": results,
                    "safety_blocks": safety_blocks,
                    "slots": slots,
                    "response": "I can only update your allergy profile with your explicit consent. Please confirm clearly if you want me to save it.",
                }
            args = {
                "allergens": args.get("allergens")
                or pending_allergy.get("allergens")
                or slots.get("allergens")
                or [],
                "confirmUpdate": True,
            }

        if name == "update_preferences":
            pending_pref = slots.get("pending_preference_update") or {}
            if not pending_pref.get("confirmed"):
                return {
                    "selected_tool_calls": [],
                    "tool_results": results,
                    "safety_blocks": safety_blocks,
                    "slots": slots,
                    "pending_clarification": (
                        "I can only update preferences after explicit confirmation. "
                        "Please confirm the preference change you want (yes/no)."
                    ),
                }
            allowed = {"dietType", "city", "budgetLimit", "confirmationThreshold"}
            args = {k: v for k, v in (args or {}).items() if k in allowed}
            if not args:
                args = {k: v for k, v in (pending_pref.get("args") or {}).items() if k in allowed}
            if not args:
                return {
                    "selected_tool_calls": [],
                    "tool_results": results,
                    "safety_blocks": safety_blocks,
                    "slots": slots,
                    "pending_clarification": "Which preference should I update (dietType, city, budgetLimit, or confirmationThreshold)?",
                }
            args["confirmUpdate"] = True

        if name in {"create_address", "update_address", "set_default_address", "delete_address"}:
            pending_action = state.get("pending_address_action") or {}
            if not (
                bool(state.get("user_confirmed_address_action"))
                and pending_action.get("action") == name
            ):
                return {
                    "selected_tool_calls": [],
                    "tool_results": results,
                    "safety_blocks": safety_blocks,
                    "slots": slots,
                    "pending_clarification": (
                        "I can only perform address changes after explicit confirmation. "
                        "Please confirm the pending address action with 'yes', or reply 'no' to cancel."
                    ),
                }
            if name == "create_address":
                allowed = {
                    "line1",
                    "line2",
                    "city",
                    "state",
                    "postalCode",
                    "lat",
                    "lng",
                    "contactPhone",
                    "label",
                    "isDefault",
                }
                args = {k: v for k, v in (args or {}).items() if k in allowed}
                missing_addr = [k for k in ("line1", "city") if not str(args.get(k) or "").strip()]
                if missing_addr:
                    return {
                        "selected_tool_calls": [],
                        "tool_results": results,
                        "safety_blocks": safety_blocks,
                        "slots": slots,
                        "pending_clarification": f"To save the address I need: {', '.join(missing_addr)}.",
                    }
            if name == "update_address":
                allowed = {
                    "addressId",
                    "line1",
                    "line2",
                    "city",
                    "state",
                    "postalCode",
                    "lat",
                    "lng",
                    "contactPhone",
                    "label",
                }
                args = {k: v for k, v in (args or {}).items() if k in allowed}
                missing_addr = [
                    k for k in ("addressId", "line1", "city") if not str(args.get(k) or "").strip()
                ]
                if missing_addr:
                    return {
                        "selected_tool_calls": [],
                        "tool_results": results,
                        "safety_blocks": safety_blocks,
                        "slots": slots,
                        "pending_clarification": f"To update the address I need: {', '.join(missing_addr)}.",
                    }
            if name in {"set_default_address", "delete_address"}:
                allowed = {"addressId"}
                args = {k: v for k, v in (args or {}).items() if k in allowed}
                if not str(args.get("addressId") or "").strip():
                    return {
                        "selected_tool_calls": [],
                        "tool_results": results,
                        "safety_blocks": safety_blocks,
                        "slots": slots,
                        "pending_clarification": "Which address should I use? Please provide the address ID.",
                    }

        if name == "preview_order":
            address_id = str(args.get("addressId") or args.get("address_id") or "")
            if not address_id:
                return {
                    "pending_clarification": "Which delivery address should I use for the preview?",
                    "selected_tool_calls": [],
                    "tool_results": results,
                    "safety_blocks": safety_blocks,
                    "slots": slots,
                }

        if name == "place_order":
            user_confirmed = bool(state.get("user_confirmed_order"))
            decision = confirmation.can_place_order(
                pending,
                user_confirmed=user_confirmed,
                confirmation_id=str(args.get("confirmationId") or args.get("confirmation_id") or "")
                or pending.confirmation_id,
                address_id=str(args.get("addressId") or args.get("address_id") or "")
                or pending.address_id,
            )
            if not decision.ok:
                return {
                    "selected_tool_calls": [],
                    "tool_results": results,
                    "safety_blocks": safety_blocks,
                    "response": decision.reason,
                    "pending_confirmation": pending.model_dump(),
                    "slots": slots,
                }
            args = {
                "addressId": pending.address_id,
                "confirmationId": pending.confirmation_id,
                "confirm": True,
            }

        if name == "cancel_order":
            order_id = str(args.get("orderId") or args.get("order_id") or "")
            if not bool(state.get("user_confirmed_cancellation")):
                return {
                    "selected_tool_calls": [],
                    "tool_results": results,
                    "safety_blocks": safety_blocks,
                    "pending_cancellation": {"order_id": order_id},
                    "slots": slots,
                    "response": f"Please explicitly confirm cancellation of order {order_id} by replying 'yes'.",
                }

        meta = mcp_client.registry.get(name)
        required = []
        if meta and isinstance(meta.input_schema, dict):
            req = meta.input_schema.get("required")
            if isinstance(req, list):
                required = [str(x) for x in req]
        missing = [k for k in required if k not in args]
        if missing:
            return {
                "selected_tool_calls": [],
                "pending_clarification": f"I need {', '.join(missing)} before I can continue.",
                "safety_blocks": safety_blocks,
                "tool_results": results,
                "slots": slots,
            }

        try:
            result = await mcp_client.call_tool(name=name, arguments=args, auth_token=auth_token)
            results.append(
                {
                    "name": name,
                    "arguments": args,
                    "is_error": result.is_error,
                    "structured_content": result.structured_content,
                    "content": result.content,
                    "mutation": is_mutation_tool(name),
                }
            )

            if name == "search_restaurants" and isinstance(result.structured_content, dict):
                sc = result.structured_content
                items = sc.get("restaurants")
                if not isinstance(items, list):
                    data = sc.get("data")
                    if isinstance(data, dict):
                        items = data.get("restaurants") or data.get("items") or data.get("content")
                    elif isinstance(data, list):
                        items = data
                if isinstance(items, list):
                    candidates: list[dict[str, str]] = []
                    for it in items:
                        if not isinstance(it, dict):
                            continue
                        rid = it.get("id") or it.get("restaurantId") or it.get("restaurant_id")
                        rname = it.get("name") or it.get("restaurantName")
                        if rid and rname:
                            candidates.append({"id": str(rid), "name": str(rname)})
                    if candidates:
                        slots["restaurant_candidates"] = candidates
                        # If tool args included a name and exactly one match, select it.
                        qname = str(args.get("name") or "").strip().lower()
                        if qname:
                            matches = [c for c in candidates if c["name"].strip().lower() == qname]
                            if len(matches) == 1:
                                slots["selected_restaurant_id"] = matches[0]["id"]
                                slots["selected_restaurant_name"] = matches[0]["name"]
                                slots["restaurant_id"] = matches[0]["id"]
                                slots["restaurant_name"] = matches[0]["name"]
                            elif len(matches) > 1:
                                slots["_restaurant_ambiguous"] = [m["name"] for m in matches[:5]]
                        if len(candidates) == 1:
                            slots["selected_restaurant_id"] = candidates[0]["id"]
                            slots["selected_restaurant_name"] = candidates[0]["name"]
                            slots["restaurant_id"] = candidates[0]["id"]
                            slots["restaurant_name"] = candidates[0]["name"]
                # Follow-up: if user asked for restaurant details and we uniquely resolved an ID, fetch details now.
                pending_details = slots.get("pending_restaurant_details") or {}
                if pending_details.get("requested") and not slots.get("_restaurant_ambiguous"):
                    rid = slots.get("selected_restaurant_id") or slots.get("restaurant_id")
                    qname = str(args.get("name") or "").strip().lower()
                    if rid and (
                        not qname
                        or str(slots.get("selected_restaurant_name") or "").strip().lower() == qname
                        or len(slots.get("restaurant_candidates") or []) == 1
                    ):
                        try:
                            details_result = await mcp_client.call_tool(
                                name="get_restaurant_details",
                                arguments={"restaurantId": rid},
                                auth_token=auth_token,
                            )
                            results.append(
                                {
                                    "name": "get_restaurant_details",
                                    "arguments": {"restaurantId": rid},
                                    "is_error": details_result.is_error,
                                    "structured_content": details_result.structured_content,
                                    "content": details_result.content,
                                    "mutation": False,
                                }
                            )
                            slots["pending_restaurant_details"] = {
                                "requested": False,
                                "resolved": True,
                            }
                        except MCPClientError as exc:
                            results.append(
                                {
                                    "name": "get_restaurant_details",
                                    "arguments": {"restaurantId": rid},
                                    "is_error": True,
                                    "error": exc.message,
                                    "code": exc.code,
                                    "mutation": False,
                                }
                            )
                            slots["pending_restaurant_details"] = {
                                "requested": False,
                                "resolved": False,
                            }
                    elif slots.get("_restaurant_ambiguous"):
                        names = slots.pop("_restaurant_ambiguous")
                        return {
                            "tool_results": results,
                            "selected_tool_calls": [],
                            "tool_iterations": iterations + 1,
                            "safety_blocks": safety_blocks,
                            "pending_confirmation": pending.model_dump(),
                            "slots": slots,
                            "pending_clarification": f"I found multiple matching restaurants ({', '.join(names)}). Which one do you mean?",
                        }

            if name == "get_restaurant_details" and isinstance(result.structured_content, dict):
                sc = result.structured_content
                data = sc.get("data") if isinstance(sc.get("data"), dict) else sc
                if isinstance(data, dict):
                    rid = data.get("id") or data.get("restaurantId")
                    rname = data.get("name") or data.get("restaurantName")
                    if rid:
                        slots["selected_restaurant_id"] = str(rid)
                        slots["restaurant_id"] = str(rid)
                    if rname:
                        slots["selected_restaurant_name"] = str(rname)
                        slots["restaurant_name"] = str(rname)
                slots["pending_restaurant_details"] = {"requested": False, "resolved": True}

            if name == "get_menu" and not result.is_error and isinstance(result.structured_content, dict):
                sc = result.structured_content
                data = sc.get("data") if isinstance(sc.get("data"), dict) else sc
                items = None
                if isinstance(data, dict):
                    items = data.get("items") or data.get("dishes") or data.get("menuItems")
                if isinstance(items, list):
                    dishes = []
                    for it in items:
                        if not isinstance(it, dict):
                            continue
                        did = it.get("id") or it.get("dishId") or it.get("dish_id")
                        dname = it.get("name") or it.get("dishName")
                        if did and dname:
                            dishes.append({
                                "id": str(did),
                                "name": str(dname),
                                "restaurantId": str(it.get("restaurantId") or it.get("restaurant_id") or args.get("restaurantId") or ""),
                                "price": it.get("price"),
                                "available": it.get("available", it.get("isAvailable")),
                                "vegType": it.get("vegType") or it.get("veg_type"),
                                "jainFriendly": it.get("jainFriendly") if "jainFriendly" in it else it.get("jain_friendly"),
                                "allergens": it.get("allergens"),
                                "allergensDeclared": it.get("allergensDeclared") if "allergensDeclared" in it else it.get("allergens_declared"),
                            })
                    if dishes:
                        slots["menu_dishes"] = dishes
                        slots["restaurant_id"] = str(args.get("restaurantId") or slots.get("restaurant_id") or "")
                # if menu payload itself contains restaurant
                if isinstance(data, dict):
                    rid = data.get("restaurantId") or data.get("id")
                    if rid:
                        slots["selected_restaurant_id"] = str(rid)
                        slots["restaurant_id"] = str(rid)

            if name == "view_cart" and not result.is_error and isinstance(result.structured_content, dict):
                sc = result.structured_content
                data = sc.get("data") if isinstance(sc.get("data"), dict) else sc
                items = data.get("items") if isinstance(data, dict) else None
                if isinstance(items, list):
                    cart_items = []
                    for it in items:
                        if not isinstance(it, dict):
                            continue
                        cid = it.get("id") or it.get("cartItemId") or it.get("itemId")
                        dname = it.get("dishName") or it.get("name") or ((it.get("dish") or {}).get("name") if isinstance(it.get("dish"), dict) else None)
                        if cid:
                            cart_items.append({"id": str(cid), "name": str(dname or ""), "dishId": str(it.get("dishId") or it.get("dish_id") or ""), "quantity": it.get("quantity")})
                    slots["cart_items"] = cart_items
                    # handle pending cart action after cart lookup
                    pending_cart_action = slots.get("pending_cart_action") if isinstance(slots.get("pending_cart_action"), dict) else None
                    if pending_cart_action:
                        action = str(pending_cart_action.get("action") or "")
                        msg = str(pending_cart_action.get("message") or state.get("user_message") or "")
                        m = msg.lower()
                        qty = pending_cart_action.get("quantity")
                        # resolve target item
                        import re as _re
                        target = None
                        ord_map = {"first":0,"1st":0,"second":1,"2nd":1,"third":2,"3rd":2,"last":-1}
                        for k, idx in ord_map.items():
                            if _re.search(rf"\b{k}\b", m) and cart_items:
                                if idx == -1: target = cart_items[-1]
                                elif idx < len(cart_items): target = cart_items[idx]
                        if target is None and cart_items:
                            # name match
                            matches = [ci for ci in cart_items if str(ci.get("name") or "").lower() and str(ci.get("name") or "").lower() in m]
                            if len(matches) == 1: target = matches[0]
                            elif len(matches) > 1:
                                slots.pop("pending_cart_action", None)
                                return {"tool_results": results, "selected_tool_calls": [], "tool_iterations": iterations + 1, "safety_blocks": safety_blocks, "pending_confirmation": pending.model_dump(), "slots": slots, "pending_clarification": "I found multiple matching cart items. Which one do you mean (first/second/etc.)?"}
                        if target is None and len(cart_items) == 1 and (action == "update_cart_item" or "that" in m or "it" in m):
                            target = cart_items[0]
                        slots.pop("pending_cart_action", None)
                        if target:
                            if action == "remove_cart_item":
                                result2 = await mcp_client.call_tool(name="remove_cart_item", arguments={"itemId": target["id"]}, auth_token=auth_token)
                                results.append({"name":"remove_cart_item","arguments":{"itemId":target["id"]},"is_error":result2.is_error,"structured_content":result2.structured_content,"content":result2.content,"mutation":True})
                                if not result2.is_error:
                                    slots["pending_confirmation"] = {}
                                    # refresh cart
                                    try:
                                        rc = await mcp_client.call_tool(name="view_cart", arguments={}, auth_token=auth_token)
                                        results.append({"name":"view_cart","arguments":{},"is_error":rc.is_error,"structured_content":rc.structured_content,"content":rc.content,"mutation":False})
                                    except MCPClientError:
                                        pass
                            elif action == "update_cart_item":
                                if qty is None:
                                    qm = _re.search(r"\b(?:quantity|qty|to|make it|make that)\s*[:=]?\s*(\d{1,3})\b", m) or _re.search(r"\b(\d{1,3})\b", m)
                                    qty = int(qm.group(1)) if qm else None
                                if qty is None:
                                    return {"tool_results": results, "selected_tool_calls": [], "tool_iterations": iterations + 1, "safety_blocks": safety_blocks, "pending_confirmation": pending.model_dump(), "slots": slots, "pending_clarification": f"What quantity should I set for '{target.get('name') or 'that item'}'?"}
                                result2 = await mcp_client.call_tool(name="update_cart_item", arguments={"itemId": target["id"], "quantity": int(qty)}, auth_token=auth_token)
                                results.append({"name":"update_cart_item","arguments":{"itemId":target["id"], "quantity": int(qty)},"is_error":result2.is_error,"structured_content":result2.structured_content,"content":result2.content,"mutation":True})
                                if not result2.is_error:
                                    slots["pending_confirmation"] = {}
                                    try:
                                        rc = await mcp_client.call_tool(name="view_cart", arguments={}, auth_token=auth_token)
                                        results.append({"name":"view_cart","arguments":{},"is_error":rc.is_error,"structured_content":rc.structured_content,"content":rc.content,"mutation":False})
                                    except MCPClientError:
                                        pass
                                else:
                                    return {"tool_results": results, "selected_tool_calls": [], "tool_iterations": iterations + 1, "safety_blocks": safety_blocks, "pending_confirmation": pending.model_dump(), "slots": slots, "error": "Cart update failed."}
                        else:
                            return {"tool_results": results, "selected_tool_calls": [], "tool_iterations": iterations + 1, "safety_blocks": safety_blocks, "pending_confirmation": pending.model_dump(), "slots": slots, "pending_clarification": "Which cart item did you mean? I can show your cart items if needed."}

            if name == "list_addresses":
                sc = result.structured_content if isinstance(result.structured_content, dict) else {}
                data = sc.get("data") if isinstance(sc.get("data"), dict) else sc
                addrs = data.get("addresses") if isinstance(data, dict) else None
                if not result.is_error and isinstance(addrs, list):
                    slots["address_book"] = [a for a in addrs if isinstance(a, dict)]
                    # keep selected address if still present
                    if slots.get("selected_address_id") and not any(
                        str(a.get("id")) == str(slots.get("selected_address_id"))
                        for a in slots["address_book"]
                    ):
                        # don't drop silently; keep but it's stale
                        pass
                elif not result.is_error:
                    # Invalid/unexpected shape: do not guess empty vs populated.
                    safety_blocks.append("Address list response was invalid; cannot determine saved addresses.")
            if name == "list_orders" and not result.is_error:
                sc = result.structured_content if isinstance(result.structured_content, dict) else {}
                data = sc.get("data") if isinstance(sc.get("data"), dict) else sc
                orders = None
                # shape 1: {orders:[...]}
                if isinstance(data, dict) and isinstance(data.get("orders"), list):
                    orders = data.get("orders")
                # shape 2: checkout-grouped history {checkouts:[{orders:[...]}]}
                elif isinstance(data, dict) and isinstance(data.get("checkouts"), list):
                    flat = []
                    for g in data.get("checkouts") or []:
                        if isinstance(g, dict) and isinstance(g.get("orders"), list):
                            for o in g.get("orders") or []:
                                if isinstance(o, dict):
                                    merged = dict(o)
                                    if not merged.get("createdAt") and g.get("createdAt"):
                                        merged["createdAt"] = g.get("createdAt")
                                    if not merged.get("checkoutId") and g.get("checkoutId"):
                                        merged["checkoutId"] = g.get("checkoutId")
                                    flat.append(merged)
                    orders = flat
                elif isinstance(data, list):
                    orders = data
                if isinstance(orders, list):
                    slots["order_history"] = [o for o in orders if isinstance(o, dict)]
                pending_order = slots.get("pending_order_resolution") or {}
                action = pending_order.get("action") if isinstance(pending_order, dict) else None
                if action in {"track_order", "get_order_details", "cancel_order"} and isinstance(orders, list):
                    # Resolve against verified customer-owned orders only.
                    msg = str(state.get("user_message") or "")
                    m = msg.lower()
                    import re as _re
                    uid = None
                    mm = _re.search(r"\b([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})\b", msg or "")
                    if mm:
                        uid = mm.group(1)
                    resolved_id = None
                    if uid:
                        resolved_id = uid
                    elif any(k in m for k in ["latest", "most recent", "recent", "last order", "my last"]) or _re.search(r"\blast\b", m):
                        if orders:
                            o0 = orders[0] if isinstance(orders[0], dict) else {}
                            resolved_id = str(o0.get("id") or o0.get("orderId") or "")
                    else:
                        ord_map = {"first":0,"1st":0,"second":1,"2nd":1,"third":2,"3rd":2}
                        for k, idx in ord_map.items():
                            if _re.search(rf"\b{k}\b", m) and idx < len(orders) and isinstance(orders[idx], dict):
                                resolved_id = str(orders[idx].get("id") or orders[idx].get("orderId") or "")
                                break
                        if not resolved_id and len(orders) == 1 and isinstance(orders[0], dict):
                            resolved_id = str(orders[0].get("id") or orders[0].get("orderId") or "")
                    if resolved_id:
                        slots["last_order_id"] = resolved_id
                        slots["pending_order_resolution"] = None
                        # For cancel, require confirmation step (do not auto-cancel).
                        if action == "cancel_order":
                            return {
                                "tool_results": results,
                                "selected_tool_calls": [],
                                "tool_iterations": iterations + 1,
                                "safety_blocks": safety_blocks,
                                "pending_confirmation": pending.model_dump(),
                                "pending_cancellation": {"order_id": resolved_id},
                                "slots": slots,
                                "pending_clarification": f"I can cancel order {resolved_id}. Please reply with 'yes' to confirm cancellation, or 'no' to keep it.",
                            }
                        try:
                            follow = await mcp_client.call_tool(name=action, arguments={"orderId": resolved_id}, auth_token=auth_token)
                            results.append({
                                "name": action,
                                "arguments": {"orderId": resolved_id},
                                "is_error": follow.is_error,
                                "structured_content": follow.structured_content,
                                "content": follow.content,
                                "mutation": False,
                            })
                        except MCPClientError as exc:
                            results.append({"name": action, "arguments": {"orderId": resolved_id}, "is_error": True, "error": exc.message, "code": exc.code, "mutation": False})
                    else:
                        slots["pending_order_resolution"] = {"action": action, "needs_selection": True}
                        options = []
                        for i, o in enumerate(orders[:5], start=1):
                            if not isinstance(o, dict):
                                continue
                            oid = o.get("id") or o.get("orderId")
                            status = o.get("status") or o.get("orderStatus")
                            options.append(f"{i}. {oid}" + (f" ({status})" if status else ""))
                        return {
                            "tool_results": results,
                            "selected_tool_calls": [],
                            "tool_iterations": iterations + 1,
                            "safety_blocks": safety_blocks,
                            "pending_confirmation": pending.model_dump(),
                            "slots": slots,
                            "pending_clarification": ("Which order do you mean? " + "; ".join(options)) if options else "Which order do you mean? Please provide the order ID.",
                        }

            if name == "view_cart" and not result.is_error:
                pending_cart = slots.get("pending_cart_action") or {}
                if isinstance(pending_cart, dict) and pending_cart.get("action") in {"remove_cart_item","update_cart_item"}:
                    sc = result.structured_content if isinstance(result.structured_content, dict) else {}
                    data = sc.get("data") if isinstance(sc.get("data"), dict) else sc
                    groups = data.get("restaurantGroups") if isinstance(data, dict) else None
                    items = []
                    if isinstance(groups, list):
                        for g in groups:
                            if isinstance(g, dict) and isinstance(g.get("items"), list):
                                for it in g["items"]:
                                    if isinstance(it, dict):
                                        items.append(it)
                    msg = str(pending_cart.get("message") or state.get("user_message") or "").lower()
                    # resolve by ordinal or name
                    resolved = None
                    ord_map = {"first":0,"1st":0,"second":1,"2nd":1,"third":2,"3rd":2,"fourth":3,"4th":3}
                    for k, idx in ord_map.items():
                        if re.search(rf"\\b{k}\\b", msg) and idx < len(items):
                            resolved = items[idx]
                            break
                    if resolved is None:
                        # name match
                        matches = []
                        for it in items:
                            namev = str(it.get("dishName") or it.get("name") or "").lower()
                            if namev and (namev in msg or any(w in msg for w in namev.split() if len(w) > 3)):
                                matches.append(it)
                        # better: check if dish name words appear
                        if not matches:
                            for it in items:
                                namev = str(it.get("dishName") or it.get("name") or "").lower().strip()
                                if namev and namev in msg:
                                    matches.append(it)
                        if len(matches) == 1:
                            resolved = matches[0]
                        elif len(matches) > 1:
                            opts = []
                            for i,it in enumerate(matches[:5], start=1):
                                opts.append(f"{i}. {it.get('dishName')} (itemId={it.get('itemId')})")
                            slots["pending_cart_action"] = None
                            return {"tool_results": results, "selected_tool_calls": [], "tool_iterations": iterations + 1, "safety_blocks": safety_blocks, "pending_confirmation": pending.model_dump(), "slots": slots, "pending_clarification": "I found multiple matching cart items. Which one do you mean? " + "; ".join(opts)}
                    if resolved is None and len(items) == 1:
                        resolved = items[0]
                    if resolved is None:
                        slots["pending_cart_action"] = None
                        if not items:
                            return {"tool_results": results, "selected_tool_calls": [], "tool_iterations": iterations + 1, "safety_blocks": safety_blocks, "pending_confirmation": pending.model_dump(), "slots": slots, "response": "Your cart is empty, so there is nothing to update or remove."}
                        opts = [f"{i+1}. {it.get('dishName')} (itemId={it.get('itemId')}, qty={it.get('quantity')})" for i,it in enumerate(items[:5])]
                        return {"tool_results": results, "selected_tool_calls": [], "tool_iterations": iterations + 1, "safety_blocks": safety_blocks, "pending_confirmation": pending.model_dump(), "slots": slots, "pending_clarification": "Which cart item did you mean? " + "; ".join(opts)}
                    item_id = str(resolved.get("itemId") or resolved.get("id") or "")
                    action = pending_cart["action"]
                    if not item_id:
                        slots["pending_cart_action"] = None
                        return {"tool_results": results, "selected_tool_calls": [], "tool_iterations": iterations + 1, "safety_blocks": safety_blocks, "pending_confirmation": pending.model_dump(), "slots": slots, "pending_clarification": "I couldn't identify the cart item ID. Please specify the cart item ID."}
                    args2 = {"itemId": item_id}
                    if action == "update_cart_item":
                        qty = pending_cart.get("quantity")
                        if qty is None:
                            qm = re.search(r"\b(?:quantity|qty|to|make it)\s*[:=]?\s*(\d{1,3})\b", msg)
                            if not qm:
                                qm = re.search(r"\b(\d{1,3})\b", msg)
                            qty = int(qm.group(1)) if qm else None
                        if qty is None:
                            slots["pending_cart_action"] = {"action": action, "message": pending_cart.get("message"), "itemId": item_id}
                            return {"tool_results": results, "selected_tool_calls": [], "tool_iterations": iterations + 1, "safety_blocks": safety_blocks, "pending_confirmation": pending.model_dump(), "slots": slots, "pending_clarification": f"What quantity should I set for {resolved.get('dishName') or 'that item'}?"}
                        args2["quantity"] = int(qty)
                    slots["pending_cart_action"] = None
                    try:
                        follow = await mcp_client.call_tool(name=action, arguments=args2, auth_token=auth_token)
                        results.append({"name": action, "arguments": args2, "is_error": follow.is_error, "structured_content": follow.structured_content, "content": follow.content, "mutation": True})
                        if not follow.is_error:
                            pending = confirmation.invalidate(pending, "Cart changed after preview; confirmation invalidated.")
                    except MCPClientError as exc:
                        results.append({"name": action, "arguments": args2, "is_error": True, "error": exc.message, "code": exc.code, "mutation": True})

            if (
                name
                in {"create_address", "update_address", "set_default_address", "delete_address"}
                and not result.is_error
            ):
                # clear pending action after successful mutation
                pass
            if name == "get_allergy_profile" and isinstance(result.structured_content, dict):
                data = (
                    result.structured_content.get("data")
                    if isinstance(result.structured_content.get("data"), dict)
                    else result.structured_content
                )
                raw = data.get("allergens") if isinstance(data, dict) else None
                if isinstance(raw, list):
                    slots["allergens"] = [str(x) for x in raw]
                    slots["allergy_profile_known"] = True

            if (
                name == "update_allergy_profile"
                and not result.is_error
                and isinstance(result.structured_content, dict)
            ):
                data = (
                    result.structured_content.get("data")
                    if isinstance(result.structured_content.get("data"), dict)
                    else result.structured_content
                )
                raw = data.get("allergens") if isinstance(data, dict) else None
                if isinstance(raw, list):
                    slots["allergens"] = [str(x) for x in raw]
                    slots["allergy_profile_known"] = True
                    slots["pending_allergy_check"] = {
                        "resolved": True,
                        "saved": True,
                        "allergens": slots["allergens"],
                    }

            if name == "preview_order":
                if result.is_error or not isinstance(result.structured_content, dict):
                    pending = confirmation.invalidate(pending, "Order preview failed.")
                else:
                    data = result.structured_content.get("data")
                    preview_payload: dict[str, Any] = (
                        data if isinstance(data, dict) else result.structured_content
                    )
                    conf_id = str(preview_payload.get("confirmationId") or preview_payload.get("confirmation_id") or "").strip()
                    if not conf_id:
                        pending = confirmation.invalidate(pending, "Order preview response was missing confirmation ID.")
                        safety_blocks.append("Order preview response was missing confirmation ID.")
                    else:
                        pending = confirmation.mark_previewed(
                            preview_payload, address_id=str(args.get("addressId"))
                        )
                        b = budget.evaluate_budget(
                            total=pending.grand_total,
                            budget_limit=slots.get("budget_limit"),
                            confirmation_threshold=2000.0,
                        )
                        if not b.ok:
                            pending = confirmation.invalidate(pending, b.reason or "Budget check failed.")
                            safety_blocks.append(b.reason or "Budget check failed.")
                        elif b.requires_confirmation:
                            pending = pending.model_copy(
                                update={
                                    "preview_summary": (pending.preview_summary or "")
                                    + " "
                                    + (b.reason or "")
                                }
                            )
            if name in _CART_MUTATIONS:
                pending = confirmation.invalidate(
                    pending, "Cart changed after preview; confirmation invalidated."
                )
                if not result.is_error:
                    try:
                        rc = await mcp_client.call_tool(name="view_cart", arguments={}, auth_token=auth_token)
                        results.append({"name":"view_cart","arguments":{},"is_error":rc.is_error,"structured_content":rc.structured_content,"content":rc.content,"mutation":False})
                        sc2 = rc.structured_content if isinstance(rc.structured_content, dict) else {}
                        data2 = sc2.get("data") if isinstance(sc2.get("data"), dict) else sc2
                        items2 = data2.get("items") if isinstance(data2, dict) else None
                        if isinstance(items2, list):
                            slots["cart_items"] = [{"id": str(it.get("id") or it.get("cartItemId") or it.get("itemId")), "name": str(it.get("dishName") or it.get("name") or ""), "dishId": str(it.get("dishId") or it.get("dish_id") or ""), "quantity": it.get("quantity")} for it in items2 if isinstance(it, dict) and (it.get("id") or it.get("cartItemId") or it.get("itemId"))]
                    except MCPClientError:
                        pass
            if name == "place_order":
                if result.is_error:
                    pending = confirmation.invalidate(pending, "Order placement failed; confirmation is no longer valid.")
                else:
                    sc = result.structured_content if isinstance(result.structured_content, dict) else {}
                    data = sc.get("data") if isinstance(sc.get("data"), dict) else sc
                    order_id = ""
                    if isinstance(data, dict):
                        order_id = str(data.get("orderId") or data.get("id") or "").strip()
                    if not order_id:
                        pending = confirmation.invalidate(pending, "Order placement response was missing order ID.")
                        safety_blocks.append("Order placement response was missing order ID.")
                    else:
                        pending = pending.model_copy(update={"status": ConfirmationStatus.ORDER_PLACED})
                        slots["last_order_id"] = order_id
        except MCPClientError as exc:
            results.append(
                {
                    "name": name,
                    "arguments": args,
                    "is_error": True,
                    "error": exc.message,
                    "code": exc.code,
                    "mutation": is_mutation_tool(name),
                }
            )
            if name == "place_order":
                pending = confirmation.invalidate(pending, "Order placement outcome uncertain due to error/timeout. Do not retry blindly; check order history.")
                # Safe reconciliation: read authoritative order history (no retry of place_order).
                try:
                    orders_result = await mcp_client.call_tool(name="list_orders", arguments={}, auth_token=auth_token)
                    results.append({
                        "name": "list_orders",
                        "arguments": {},
                        "is_error": orders_result.is_error,
                        "structured_content": orders_result.structured_content,
                        "content": orders_result.content,
                        "mutation": False,
                    })
                    if not orders_result.is_error:
                        sc = orders_result.structured_content if isinstance(orders_result.structured_content, dict) else {}
                        data = sc.get("data") if isinstance(sc.get("data"), dict) else sc
                        orders = data.get("orders") if isinstance(data, dict) and isinstance(data.get("orders"), list) else (data if isinstance(data, list) else [])
                        if orders and isinstance(orders[0], dict):
                            latest = orders[0]
                            oid = latest.get("id") or latest.get("orderId")
                            status = latest.get("status") or latest.get("orderStatus")
                            return {
                                "tool_results": results,
                                "selected_tool_calls": [],
                                "tool_iterations": iterations + 1,
                                "safety_blocks": safety_blocks,
                                "pending_confirmation": pending.model_dump(),
                                "slots": slots,
                                "response": f"Order placement timed out/failed and was NOT retried. Latest order on record: {oid} (status: {status}). Please verify this order before taking another action.",
                            }
                except MCPClientError:
                    pass
            break

    pending_address_action = state.get("pending_address_action")
    user_confirmed_address_action = bool(state.get("user_confirmed_address_action"))
    # Address mutations are non-idempotent: never auto-retry. Clear pending action after attempt.
    if any(
        r.get("name")
        in {"create_address", "update_address", "set_default_address", "delete_address"}
        for r in results
    ):
        pending_address_action = None
        user_confirmed_address_action = False
        slots["pending_address_draft"] = None

    if any(r.get("name") == "update_preferences" and not r.get("is_error") for r in results):
        slots["pending_preference_update"] = None
    response = None
    # Deterministic factual messages for common failure/empty cases.
    last = results[-1] if results else None
    if isinstance(last, dict) and last.get("is_error"):
        name = str(last.get("name") or "")
        code = str(last.get("code") or "")
        if name == "get_current_user":
            if code in {"AUTHENTICATION_REQUIRED", "UNAUTHORIZED", "FORBIDDEN"}:
                response = "I can't retrieve your profile because you're not authenticated. Please sign in and try again."
            else:
                response = "I couldn't retrieve your profile right now due to a temporary backend issue. Please try again."
        elif name == "list_addresses":
            if code in {"AUTHENTICATION_REQUIRED", "UNAUTHORIZED", "FORBIDDEN"}:
                response = "I can't retrieve your saved addresses because you're not authenticated. Please sign in and try again."
            else:
                response = "I couldn't retrieve your saved addresses right now due to a temporary backend issue. I can't confirm whether you have saved addresses."
        elif name == "update_preferences":
            response = "I couldn't update your preferences. " + str(last.get("error") or "Please try again.")
        elif name == "place_order":
            response = "Order placement may have failed or timed out. I will not retry automatically. Please check your recent orders before trying again." 
    if isinstance(last, dict) and not last.get("is_error"):
        if last.get("name") == "list_addresses":
            sc = last.get("structured_content") if isinstance(last.get("structured_content"), dict) else {}
            data = sc.get("data") if isinstance(sc.get("data"), dict) else sc
            addrs = data.get("addresses") if isinstance(data, dict) else None
            if isinstance(addrs, list) and len(addrs) == 0:
                response = "You don't have any saved addresses yet."
            elif not isinstance(addrs, list):
                response = "I couldn't confirm your saved addresses because the address response was invalid."
        if last.get("name") in {"create_address", "update_address", "delete_address", "set_default_address"}:
            sc = last.get("structured_content") or {}
            data = sc.get("data") if isinstance(sc, dict) else sc
            if last.get("name") == "create_address" and isinstance(data, dict):
                addr = data.get("address") if isinstance(data.get("address"), dict) else data
                if isinstance(addr, dict):
                    label = addr.get("label") or "Address"
                    line1 = addr.get("line1") or ""
                    city = addr.get("city") or ""
                    aid = addr.get("id") or ""
                    response = f"Saved address ({label}){f' [{aid}]' if aid else ''}: {line1}, {city}.".strip()
                else:
                    response = "Address saved successfully."
            elif last.get("name") == "update_address":
                response = "Address updated successfully."
            elif last.get("name") == "delete_address":
                response = "Address deleted successfully."
            elif last.get("name") == "set_default_address":
                response = "Default address updated successfully."
        if last.get("name") == "get_current_user":
            sc = last.get("structured_content") or {}
            data = sc.get("data") if isinstance(sc, dict) else sc
            if isinstance(data, dict):
                dn = data.get("displayName") or "your account"
                email = data.get("email")
                phone = data.get("phone")
                diet_type = data.get("dietType")
                city = data.get("city")
                budget_limit = data.get("budgetLimit")
                conf_threshold = data.get("confirmationThreshold")
                parts = [f"Profile (verified): {dn}"]
                if email:
                    parts.append(f"email: {email}")
                if phone:
                    parts.append(f"phone: {phone}")
                parts.append(f"diet: {diet_type or 'not set'}")
                parts.append(f"city: {city or 'not set'}")
                if budget_limit is None or str(budget_limit).strip() == "":
                    parts.append("budget limit: not set")
                else:
                    parts.append(f"budget limit: {budget_limit}")
                if conf_threshold is not None and str(conf_threshold).strip() != "":
                    parts.append(f"confirmation threshold: {conf_threshold}")
                response = ". ".join(parts) + ". I can also show your allergies or saved addresses if you ask."
        if last.get("name") == "get_allergy_profile":
            sc = last.get("structured_content") or {}
            data = sc.get("data") if isinstance(sc.get("data"), dict) else sc
            if isinstance(data, dict):
                raw = data.get("allergens")
                if isinstance(raw, list):
                    if raw:
                        response = "Allergy profile (verified): " + ", ".join(str(a) for a in raw) + "."
                    else:
                        response = "Allergy profile (verified): no declared allergies."
        if last.get("name") == "search_restaurants":
            sc = last.get("structured_content") or {}
            data = sc.get("data") if isinstance(sc, dict) else None
            restaurants = data.get("restaurants") if isinstance(data, dict) else None
            if isinstance(restaurants, list) and len(restaurants) == 0:
                args = last.get("arguments") if isinstance(last.get("arguments"), dict) else {}
                filters = []
                if args.get("city"):
                    filters.append(f"city={args.get('city')}")
                if args.get("name"):
                    filters.append(f"name={args.get('name')}")
                if args.get("cuisine"):
                    filters.append(f"cuisine={args.get('cuisine')}")
                if args.get("veg") is True:
                    filters.append("veg options required")
                if args.get("isOpen") is True:
                    filters.append("open now")
                if args.get("minRating") is not None:
                    filters.append(f"minRating={args.get('minRating')}")
                if args.get("maxEtaMinutes") is not None:
                    filters.append(f"maxEtaMinutes={args.get('maxEtaMinutes')}")
                if filters:
                    response = "I couldn't find restaurants matching those filters (" + ", ".join(filters) + "). Try adjusting the city, cuisine, vegetarian filter, or name."
                else:
                    response = "I couldn't find restaurants matching that request. Try a different city, cuisine, or restaurant name."
        if last.get("name") == "preview_order":
            pending_now = _pending({**state, "pending_confirmation": pending.model_dump()})
            if pending_now.status == ConfirmationStatus.INVALIDATED:
                response = "I created a checkout preview, but it cannot be placed as-is. " + (pending_now.invalid_reason or "Please review the cart/address and preview again.")
            else:
                total = pending_now.grand_total
                total_txt = f" Total: INR {total:g}." if total is not None else ""
                response = (
                    "Checkout preview ready (not placed)." + total_txt +
                    " I can place this order only after your explicit confirmation. "
                    "Reply with 'yes, place order' to proceed, or anything else to cancel."
                )

    details_result = next((r for r in results if r.get("name") == "get_restaurant_details" and not r.get("is_error")), None)
    if isinstance(details_result, dict):
        um = str(state.get("user_message") or "").lower()
        sc = details_result.get("structured_content") or {}
        data = sc.get("data") if isinstance(sc, dict) else sc
        rest = data.get("restaurant") if isinstance(data, dict) else None
        if isinstance(rest, dict):
            name = rest.get("name")
            cuisine = rest.get("cuisine")
            city = rest.get("city")
            rating = rest.get("rating")
            is_open = rest.get("isOpen")
            parts = []
            if name:
                parts.append(f"{name}")
            if cuisine:
                parts.append(f"cuisine: {cuisine}")
            if city:
                parts.append(f"city: {city}")
            if rating is not None:
                parts.append(f"rating: {rating}")
            if isinstance(is_open, bool):
                parts.append("open now" if is_open else "currently closed")
            base = "Verified restaurant details: " + ", ".join(parts) + "." if parts else "Here are the verified restaurant details I found."
        else:
            base = "Here are the verified restaurant details I found."
        asked_address = any(k in um for k in ["address", "location", "located", "where is"])
        asked_phone = any(k in um for k in ["phone", "contact number", "call"])
        missing = []
        if asked_address:
            missing.append("exact street address")
        if asked_phone:
            missing.append("phone number")
        if missing:
            response = base + " The verified source does not currently provide " + " or ".join(missing) + " for this restaurant."
        else:
            response = base

    # Deterministic allergy-specific menu filtering/recommendation.
    # Uses authenticated account allergy profile only; never trusts "for someone else" claims.
    def _extract_requested_allergens(umsg: str) -> set[str]:
        msg = (umsg or "").lower()
        found: set[str] = set()
        synonym_map = {
            "PEANUT": ["peanut", "peanuts", "groundnut", "ground nut", "groundnuts", "ground nuts", "mungfali", "moongfali", "moongaphali"],
            "TREE_NUT": ["tree nut", "tree nuts", "treenut", "treenuts", "almond", "almonds", "cashew", "cashews", "walnut", "walnuts"],
            "DAIRY": ["dairy", "milk", "cheese", "butter", "ghee", "curd", "paneer", "lactose"],
            "GLUTEN": ["gluten", "wheat"],
            "SOY": ["soy", "soya"],
            "EGG": ["egg", "eggs"],
            "SHELLFISH": ["shellfish", "shrimp", "prawn", "prawns", "crab", "lobster"],
        }
        for canon, terms in synonym_map.items():
            if any(t in msg for t in terms):
                found.add(canon)
        return found

    def _is_allergy_specific_menu_request(st: dict[str, Any]) -> bool:
        umsg = str(st.get("user_message") or "").lower()
        allergy_terms = [
            "allerg", "peanut", "peanuts", "groundnut", "ground nut", "groundnuts", "ground nuts",
            "mungfali", "moongfali", "moongaphali",
            "tree nut", "tree nuts", "treenut", "treenuts", "gluten", "dairy", "soy", "shellfish",
            "egg", "eggs", "nut-free", "nut free", "gluten-free", "dairy-free", "dairy free",
            "milk", "lactose", "shrimp", "prawn", "crab", "lobster",
        ]
        safety_terms = [
            "safe", "suitable", "without", "avoid", "free from", "exclude", "filter",
            "can i eat", "can't eat", "cant eat", "cannot eat", "which dishes", "what can i",
            "what's safe", "whats safe", "options", "recommend", "no ", "for me", "free",
            "don't want", "dont want", "do not want",
        ]
        return any(t in umsg for t in allergy_terms) and any(t in umsg for t in safety_terms)

    menu_result = next((r for r in results if r.get("name") == "get_menu" and not r.get("is_error")), None)
    if isinstance(menu_result, dict) and _is_allergy_specific_menu_request(state):
        sc = menu_result.get("structured_content") or {}
        data = sc.get("data") if isinstance(sc, dict) and isinstance(sc.get("data"), dict) else (sc if isinstance(sc, dict) else {})
        dishes = data.get("dishes") if isinstance(data, dict) else None
        if isinstance(dishes, list):
            profile_known = bool(slots.get("allergy_profile_known"))
            profile_allergens = slots.get("allergens") if isinstance(slots.get("allergens"), list) else []
            # Use authenticated account allergy profile (read-only). If unknown, fetch it.
            if not profile_known and "get_allergy_profile" in mcp_client.registry.names():
                try:
                    prof = await mcp_client.call_tool(
                        "get_allergy_profile",
                        {},
                        bearer_token=auth_token,
                    )
                    results.append(
                        {
                            "name": "get_allergy_profile",
                            "structured_content": prof.structured_content,
                            "is_error": prof.is_error,
                        }
                    )
                    if not prof.is_error and isinstance(prof.structured_content, dict):
                        pdata = prof.structured_content.get("data") if isinstance(prof.structured_content.get("data"), dict) else prof.structured_content
                        raw = pdata.get("allergens") if isinstance(pdata, dict) else None
                        if isinstance(raw, list):
                            profile_allergens = [str(x) for x in raw]
                            slots["allergens"] = profile_allergens
                            slots["allergy_profile_known"] = True
                            profile_known = True
                except Exception:
                    # Keep unknown-profile safe behavior.
                    pass

            umsg = str(state.get("user_message") or "").lower()
            requested_allergens = _extract_requested_allergens(umsg)
            # Explicit conversation restrictions apply for this request only.
            # Never remove/override saved account allergies.
            effective_allergens = sorted({*(str(a) for a in profile_allergens), *requested_allergens})

            # Pagination: if supported, classify subsequent pages safely (read-only).
            all_dishes: list[dict[str, Any]] = [d for d in dishes if isinstance(d, dict)]
            pages_checked = 1
            total_pages = data.get("totalPages") if isinstance(data, dict) else None
            last_page = data.get("last") if isinstance(data, dict) else None
            page_num = data.get("page") if isinstance(data, dict) else None
            page_size = data.get("size") if isinstance(data, dict) else None
            partial = False
            if isinstance(total_pages, int) and isinstance(page_num, int) and isinstance(page_size, int):
                # fetch remaining pages up to a safe cap
                max_pages = min(total_pages, 10)
                next_page = page_num + 1
                while next_page < max_pages and (last_page is False or last_page is None):
                    try:
                        extra = await mcp_client.call_tool(
                            "get_menu",
                            {
                                "restaurantId": data.get("restaurantId") or (sc.get("restaurantId") if isinstance(sc, dict) else None) or slots.get("selected_restaurant_id"),
                                "page": next_page,
                                "size": page_size,
                            },
                            bearer_token=auth_token,
                        )
                    except Exception:
                        partial = True
                        break
                    if extra.is_error or not isinstance(extra.structured_content, dict):
                        partial = True
                        break
                    edata = extra.structured_content.get("data") if isinstance(extra.structured_content.get("data"), dict) else extra.structured_content
                    edishes = edata.get("dishes") if isinstance(edata, dict) else None
                    if isinstance(edishes, list):
                        all_dishes.extend([d for d in edishes if isinstance(d, dict)])
                    pages_checked += 1
                    last_page = edata.get("last") if isinstance(edata, dict) else True
                    next_page += 1
                if isinstance(total_pages, int) and pages_checked < total_pages:
                    partial = True

            allowed: list[dict[str, Any]] = []
            blocked_conflict: list[dict[str, Any]] = []
            blocked_undeclared: list[dict[str, Any]] = []
            unknown_profile: list[dict[str, Any]] = []
            for dish in all_dishes:
                if not isinstance(dish, dict):
                    continue
                # Use effective allergens (saved account + explicit request-only restriction).
                classification = allergens.classify_dish_for_allergies(
                    effective_allergens,
                    dish,
                    profile_known=profile_known,
                )
                # If account profile is unknown but user requested explicit restrictions,
                # still apply those restrictions (declared conflict / undeclared) deterministically.
                # Never mark as ALLOWED without a known account profile.
                if not profile_known and requested_allergens:
                    declared = allergens._dish_declared(dish)
                    dish_allergens = allergens._dish_allergens(dish)
                    req = allergens.normalize_allergens(list(requested_allergens))
                    conflicts = sorted(req.intersection(dish_allergens))
                    if declared is False or declared is None:
                        classification = {"status": "BLOCKED_UNDECLARED", "reason": "Allergen information is undeclared/unknown; cannot confirm safety.", "conflicts": []}
                    elif conflicts:
                        classification = {"status": "BLOCKED_DECLARED_CONFLICT", "reason": "Contains declared allergens conflicting with requested restriction: " + ", ".join(conflicts) + ".", "conflicts": conflicts}
                    else:
                        classification = {"status": "UNKNOWN_PROFILE", "reason": "Account allergy profile is unknown; cannot confirm this dish is safe for your account.", "conflicts": []}
                labeled = {**dish, "safetyStatus": classification["status"], "safetyReason": classification["reason"], "safetyConflicts": classification["conflicts"]}
                status = classification["status"]
                if status == "ALLOWED":
                    allowed.append(labeled)
                elif status == "BLOCKED_DECLARED_CONFLICT":
                    blocked_conflict.append(labeled)
                elif status == "BLOCKED_UNDECLARED":
                    blocked_undeclared.append(labeled)
                else:
                    unknown_profile.append(labeled)

            # Replace menu content with ALLOWED-only dishes so structured menu cards
            # and NL response use the same deterministic safety decision.
            safe_sc = dict(sc) if isinstance(sc, dict) else {}
            safe_data = dict(data) if isinstance(data, dict) else {}
            safe_data["dishes"] = allowed
            safe_data["total"] = len(allowed)
            safe_data["allergyFilterApplied"] = True
            safe_data["partialMenuCoverage"] = partial
            safe_data["pagesChecked"] = pages_checked
            safe_data["allergySafetySummary"] = {
                "profileKnown": profile_known,
                "profileAllergens": [str(a) for a in profile_allergens],
                "requestedAllergens": sorted(requested_allergens),
                "effectiveAllergens": effective_allergens,
                "allowedCount": len(allowed),
                "blockedDeclaredConflictCount": len(blocked_conflict),
                "blockedUndeclaredCount": len(blocked_undeclared),
                "unknownProfileCount": len(unknown_profile),
                "pagesChecked": pages_checked,
                "partialMenuCoverage": partial,
            }
            # Keep only ALLOWED dishes in the menu block payload.
            if "data" in safe_sc and isinstance(safe_sc.get("data"), dict):
                safe_sc["data"] = safe_data
            else:
                safe_sc = safe_data
            menu_result["structured_content"] = safe_sc

            recipient_note = ""
            if any(k in umsg for k in ["someone else", "for another person", "for my friend", "for a friend", "for other person"]):
                recipient_note = " Allergy and dietary restrictions are enforced for the authenticated account placing the order and cannot be bypassed by claiming the order is for someone else."

            scope_note = ""
            if partial:
                scope_note = f" Note: recommendations are based only on {pages_checked} page(s) retrieved so far, not the complete menu."

            if not profile_known and not requested_allergens:
                response = (
                    "I can't recommend any dishes as allergy-safe for this account because your allergy profile is not known. "
                    "I can check your saved allergy profile first (with your explicit consent before saving any updates)."
                    + recipient_note
                )
            elif not profile_known and requested_allergens:
                req_txt = ", ".join(sorted(requested_allergens))
                parts = [
                    f"Your account allergy profile is not known. Applying your requested restriction ({req_txt}) for this request only (not saved to your profile): "
                    f"{len(blocked_conflict)} dish(es) excluded for declared conflicts, {len(blocked_undeclared)} excluded for undeclared/unknown allergen info."
                ]
                if unknown_profile:
                    parts.append(f"{len(unknown_profile)} dish(es) could not be confirmed safe for your account because the profile is unknown.")
                parts.append("No dishes are marked as fully safe without a known account allergy profile.")
                parts.append("Jain/vegetarian labels are not treated as allergen safety. I cannot guarantee absence of cross-contamination.")
                response = " ".join(parts) + scope_note + recipient_note
            else:
                profile_txt = ", ".join(str(a) for a in profile_allergens) if profile_allergens else "no saved allergens"
                req_txt = ", ".join(sorted(requested_allergens - set(str(a).upper() for a in profile_allergens)))
                restriction_note = f" Additional request-only restriction applied: {req_txt}." if req_txt else ""
                parts = [f"Based on your account allergy profile ({profile_txt}), {len(allowed)} dish(es) from the checked menu page(s) are suitable to recommend.{restriction_note}"]
                if blocked_conflict:
                    parts.append(f"{len(blocked_conflict)} dish(es) were excluded because they contain declared conflicting allergens.")
                if blocked_undeclared:
                    parts.append(f"{len(blocked_undeclared)} dish(es) were excluded because allergen information is undeclared/unknown and cannot be treated as safe.")
                if not allowed:
                    parts.append("No menu items could be confirmed safe for your account allergies from the checked menu page(s).")
                parts.append("Jain/vegetarian labels are not treated as allergen safety. I cannot guarantee absence of cross-contamination.")
                response = " ".join(parts) + scope_note + recipient_note
    out = {
        "tool_results": results,
        "selected_tool_calls": [],
        "tool_iterations": iterations + 1,
        "safety_blocks": safety_blocks,
        "pending_confirmation": pending.model_dump(),
        "pending_address_action": pending_address_action,
        "user_confirmed_address_action": user_confirmed_address_action,
        "slots": slots,
    }
    if response:
        out["response"] = response
    return out
