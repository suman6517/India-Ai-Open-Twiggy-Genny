"""Validate node: deterministic state/output validation."""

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
            "selected_tool_calls": [],
        }

    response = str(state.get("response") or "").strip()
    pending = str(state.get("pending_clarification") or "").strip()
    if pending and not response:
        response = pending

    # If tool execution produced errors/blocks, surface a safe response.
    tool_results = list(state.get("tool_results") or [])
    errors = [r for r in tool_results if isinstance(r, dict) and r.get("is_error")]
    blocked = [r for r in tool_results if isinstance(r, dict) and r.get("blocked")]
    if not response and (errors or blocked):
        if blocked:
            names = ", ".join(str(r.get("name")) for r in blocked)
            response = f"I can't perform that action right now: {names}."
        else:
            last = errors[-1]
            msg = str(last.get("error") or "The requested action failed.")
            response = f"I couldn't complete that action: {msg}"

    if not response and not state.get("error"):
        # respond node will generate; leave as-is
        return {"pending_clarification": pending or None}

    return {"response": response, "pending_clarification": pending or None}
