"""Graph routing functions."""

from __future__ import annotations

from typing import Any

MAX_TOOL_ITERATIONS = 4


def route_after_understand(state: dict[str, Any]) -> str:
    """Route after understanding."""
    if state.get("pending_clarification"):
        return "clarify"
    if state.get("selected_tool_calls"):
        return "execute_tools"
    return "validate"


def route_after_validate(state: dict[str, Any]) -> str:
    """Route after validation."""
    iterations = int(state.get("tool_iterations") or 0)
    if state.get("selected_tool_calls") and iterations < MAX_TOOL_ITERATIONS:
        return "execute_tools"
    return "respond"
