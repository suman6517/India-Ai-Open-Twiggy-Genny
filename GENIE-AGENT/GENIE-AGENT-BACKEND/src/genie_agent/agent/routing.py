"""Graph routing functions."""

from __future__ import annotations

from typing import Any


def route_after_understand(state: dict[str, Any]) -> str:
    """Route to clarification or validation."""
    if state.get("pending_clarification"):
        return "clarify"
    return "validate"


def route_after_validate(state: dict[str, Any]) -> str:
    """Route to respond (or end later if needed)."""
    _ = state
    return "respond"
