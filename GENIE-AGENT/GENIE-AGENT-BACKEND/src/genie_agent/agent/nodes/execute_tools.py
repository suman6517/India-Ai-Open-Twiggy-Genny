"""Execute MCP tools node with deterministic guardrails."""
# ruff: noqa: E501

from __future__ import annotations

from typing import Any

from langchain_core.runnables import RunnableConfig

from genie_agent.agent.state import AgentState, ConfirmationStatus, PendingConfirmation
from genie_agent.agent.tool_policy import is_mutation_tool, is_tool_allowed
from genie_agent.guardrails import allergens, budget, confirmation, diet
from genie_agent.mcp.client import MCPClient
from genie_agent.mcp.errors import MCPClientError

_CART_MUTATIONS = {"add_to_cart"}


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
    if dish_id and slots.get("dish_id") == dish_id and slots.get("dish_details"):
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
    sc = result.structured_content or {}
    data = sc.get("data") if isinstance(sc.get("data"), dict) else sc
    raw = data.get("allergens") if isinstance(data, dict) else None
    if isinstance(raw, list):
        return [str(x) for x in raw], None
    return [], None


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

            if name == "list_addresses" and isinstance(result.structured_content, dict):
                sc = result.structured_content
                addrs = sc.get("addresses")
                if isinstance(addrs, list):
                    slots["address_book"] = [a for a in addrs if isinstance(a, dict)]
                    # keep selected address if still present
                    if slots.get("selected_address_id") and not any(
                        str(a.get("id")) == str(slots.get("selected_address_id"))
                        for a in slots["address_book"]
                    ):
                        # don't drop silently; keep but it's stale
                        pass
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

            if name == "preview_order" and isinstance(result.structured_content, dict):
                data = result.structured_content.get("data")
                preview_payload: dict[str, Any] = (
                    data if isinstance(data, dict) else result.structured_content
                )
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
            if name == "place_order":
                pending = pending.model_copy(update={"status": ConfirmationStatus.ORDER_PLACED})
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
    response = None
    if any(r.get("name") == "get_restaurant_details" and not r.get("is_error") for r in results):
        um = str(state.get("user_message") or "").lower()
        asked_address = any(k in um for k in ["address", "location", "located", "where is"])
        asked_phone = any(k in um for k in ["phone", "contact number", "call"])
        missing = []
        if asked_address:
            missing.append("exact street address")
        if asked_phone:
            missing.append("phone number")
        if missing:
            response = (
                "Here are the verified restaurant details I found. The verified source does not currently provide "
                + " or ".join(missing)
                + " for this restaurant."
            )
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
