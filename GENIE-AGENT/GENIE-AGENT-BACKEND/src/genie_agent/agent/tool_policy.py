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

# Always blocked from LLM-driven execution.
# create_address is allowed only via explicit user-intent deterministic flow.
BLOCKED_TOOLS = {
    "update_preferences",
    "update_address",
    "set_default_address",
}

# Requires deterministic confirmation state machine.
CONFIRMATION_REQUIRED_TOOLS = {"place_order", "cancel_order"}


def is_tool_allowed(name: str) -> bool:
    """Whether tool may be executed by graph (subject to preflight)."""
    return name not in BLOCKED_TOOLS


def is_mutation_tool(name: str) -> bool:
    """Whether tool mutates state."""
    return name in MUTATION_TOOLS
