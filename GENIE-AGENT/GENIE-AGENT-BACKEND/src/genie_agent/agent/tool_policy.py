"""Deterministic tool execution policy."""

from __future__ import annotations

MUTATION_TOOLS = {
    "add_to_cart",
    "preview_order",
    "place_order",
    "cancel_order",
    "update_preferences",
    "update_allergy_profile",
    "create_address",
    "update_address",
    "set_default_address",
}

# Milestone D boundaries: block high-risk mutations until Milestone E flows.
BLOCKED_TOOLS_MILESTONE_D = {
    "place_order",
    "cancel_order",
    "update_preferences",
    "update_allergy_profile",
    "create_address",
    "update_address",
    "set_default_address",
}

READ_TOOLS = {
    "search_restaurants",
    "get_restaurant_details",
    "get_menu",
    "view_cart",
    "track_order",
    "list_orders",
    "get_order_details",
    "get_current_user",
    "get_allergy_profile",
    "list_addresses",
}


def is_tool_allowed(name: str) -> bool:
    """Whether tool may be executed in Milestone D."""
    return name not in BLOCKED_TOOLS_MILESTONE_D


def is_mutation_tool(name: str) -> bool:
    """Whether tool mutates state."""
    return name in MUTATION_TOOLS
