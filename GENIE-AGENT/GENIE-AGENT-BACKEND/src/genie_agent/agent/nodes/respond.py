"""Respond node."""

from __future__ import annotations

from typing import Any

from langchain_core.messages import AIMessage, HumanMessage, SystemMessage

from genie_agent.agent.llm_service import LLMService
from genie_agent.agent.prompts.system import SYSTEM_PROMPT
from genie_agent.agent.state import AgentState


async def run(state: AgentState, *, llm_service: LLMService) -> dict[str, Any]:
    """Generate a grounded response."""
    existing = str(state.get("response") or "").strip()
    if existing:
        return {"response": existing, "messages": [AIMessage(content=existing)]}

    error = state.get("error")
    if error:
        msg = "I ran into an issue processing your request. Please try again."
        return {"response": msg, "messages": [AIMessage(content=msg)]}

    context = {
        "intent": state.get("intent"),
        "slots": state.get("slots") or {},
        "pending_clarification": state.get("pending_clarification"),
        "tool_results": state.get("tool_results") or [],
        "safety_blocks": state.get("safety_blocks") or [],
    }
    user_message = str(state.get("user_message") or "").strip()
    prompt = (
        "Generate a helpful, factual response for the user based on the state below. "
        "Do not invent missing information. If clarification is needed, ask one clear question.\n\n"
        f"State: {context}\n"
        f"User message: {user_message}"
    )
    try:
        text = await llm_service.complete_text(
            [SystemMessage(content=SYSTEM_PROMPT), HumanMessage(content=prompt)]
        )
    except Exception:
        text = "I'm having trouble generating a response right now. Please try again."

    text = text.strip() or "How can I help you with food ordering today?"
    return {"response": text, "messages": [AIMessage(content=text)]}
