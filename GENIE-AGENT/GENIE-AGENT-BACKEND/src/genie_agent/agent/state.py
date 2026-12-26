"""LangGraph agent state (scaffold)."""

from typing import TypedDict


class AgentState(TypedDict, total=False):
    """Minimal agent state placeholder; expand during implementation."""

    conversation_id: str
    user_message: str
    response: str
