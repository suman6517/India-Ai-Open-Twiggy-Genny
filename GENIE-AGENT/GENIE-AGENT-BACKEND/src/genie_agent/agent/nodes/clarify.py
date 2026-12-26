"""Clarify node."""

from __future__ import annotations

from typing import Any

from genie_agent.agent.state import AgentState


async def run(state: AgentState, *, llm_service: object | None = None) -> dict[str, Any]:
    """Ensure a single focused clarification question is present."""
    _ = llm_service
    question = str(state.get("pending_clarification") or "").strip()
    if not question:
        question = "Could you share a bit more detail so I can help?"
    return {"pending_clarification": question, "response": question}
