"""Validate node: basic deterministic state/output validation."""

from __future__ import annotations

from typing import Any

from genie_agent.agent.state import AgentState

_FORBIDDEN_KEYS = {"jwt", "auth_token", "authorization", "api_key"}


def _contains_forbidden_keys(value: Any) -> bool:
    if isinstance(value, dict):
        for k, v in value.items():
            if str(k).lower() in _FORBIDDEN_KEYS:
                return True
            if _contains_forbidden_keys(v):
                return True
    elif isinstance(value, list):
        return any(_contains_forbidden_keys(v) for v in value)
    return False


async def run(state: AgentState, *, llm_service: object | None = None) -> dict[str, Any]:
    """Validate basic state invariants before responding."""
    _ = llm_service
    if _contains_forbidden_keys(dict(state)):
        return {
            "response": "I can't process that request safely.",
            "error": "forbidden_state_key",
        }

    response = str(state.get("response") or "").strip()
    pending = str(state.get("pending_clarification") or "").strip()
    if pending and not response:
        response = pending

    if not response and not state.get("error"):
        # respond node will generate; leave as-is
        return {"pending_clarification": pending or None}

    return {"response": response, "pending_clarification": pending or None}
