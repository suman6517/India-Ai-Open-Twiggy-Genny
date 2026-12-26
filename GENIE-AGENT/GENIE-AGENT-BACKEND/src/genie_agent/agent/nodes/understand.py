"""Understand node: intent and entity extraction."""

from __future__ import annotations

from typing import Any

from langchain_core.messages import HumanMessage, SystemMessage

from genie_agent.agent.llm_service import LLMService
from genie_agent.agent.prompts.system import SYSTEM_PROMPT
from genie_agent.agent.state import AgentState, ConversationSlots
from genie_agent.schemas.agent import IntentExtraction, IntentName


def _merge_slots(existing: dict[str, Any], extracted: dict[str, Any]) -> dict[str, Any]:
    merged = {**ConversationSlots().model_dump(), **existing}
    for key, value in extracted.items():
        if value is None:
            continue
        if isinstance(value, list):
            if value:
                merged[key] = value
            continue
        if isinstance(value, str) and not value.strip():
            continue
        merged[key] = value
    return merged


async def run(state: AgentState, *, llm_service: LLMService) -> dict[str, Any]:
    """Extract intent/entities and update state."""
    user_message = str(state.get("user_message") or "").strip()
    if not user_message:
        messages = state.get("messages") or []
        for msg in reversed(messages):
            if isinstance(msg, HumanMessage):
                user_message = str(msg.content).strip()
                break

    existing_slots = dict(state.get("slots") or {})
    prompt = (
        "Extract the user's intent and entities for a food-ordering assistant. "
        "Return only structured data. Do not invent missing information.\n\n"
        f"Known slots: {existing_slots}\n"
        f"User message: {user_message}"
    )
    try:
        extraction = await llm_service.extract(
            schema=IntentExtraction,
            messages=[SystemMessage(content=SYSTEM_PROMPT), HumanMessage(content=prompt)],
        )
    except Exception:
        return {
            "intent": IntentName.UNKNOWN.value,
            "slots": {**ConversationSlots().model_dump(), **existing_slots},
            "pending_clarification": None,
            "safety_blocks": [],
            "error": "llm_failure",
            "response": "I'm having trouble understanding right now. Please try again.",
        }
    if not isinstance(extraction, IntentExtraction):
        extraction = IntentExtraction.model_validate(extraction)

    merged_slots = _merge_slots(existing_slots, extraction.entities.model_dump())
    clarification = extraction.clarification_question
    if extraction.requires_clarification and not clarification:
        if extraction.missing_information:
            clarification = (
                f"Could you please provide: {', '.join(extraction.missing_information)}?"
            )
        else:
            clarification = "Could you clarify your request?"

    low_confidence = extraction.confidence < 0.55 or extraction.intent == IntentName.UNKNOWN
    needs_clarification = bool(extraction.requires_clarification or low_confidence)
    if low_confidence and not clarification:
        clarification = (
            "I didn't fully understand that. Could you rephrase what you need help with?"
        )

    return {
        "intent": extraction.intent.value,
        "slots": merged_slots,
        "pending_clarification": clarification if needs_clarification else None,
        "safety_blocks": list(extraction.safety_notes),
        "error": None,
    }
