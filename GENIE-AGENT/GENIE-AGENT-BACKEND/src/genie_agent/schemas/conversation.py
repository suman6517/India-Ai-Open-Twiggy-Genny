"""Conversation schemas (scaffold)."""

from pydantic import BaseModel


class ConversationSummary(BaseModel):
    """Conversation metadata summary (placeholder)."""

    conversation_id: str
    title: str | None = None
