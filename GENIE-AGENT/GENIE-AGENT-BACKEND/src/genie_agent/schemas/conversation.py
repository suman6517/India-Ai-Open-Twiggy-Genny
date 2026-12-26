"""Conversation schemas."""

from datetime import datetime

from pydantic import BaseModel, ConfigDict, Field


class ConversationMessage(BaseModel):
    """A single conversation message."""

    model_config = ConfigDict(extra="forbid")

    role: str = Field(min_length=1)
    content: str
    created_at: datetime | None = None


class ConversationSummary(BaseModel):
    """Conversation metadata summary."""

    model_config = ConfigDict(extra="forbid")

    conversation_id: str
    title: str | None = None
    created_at: datetime | None = None
    updated_at: datetime | None = None


class ConversationDetail(BaseModel):
    """Conversation detail with messages."""

    model_config = ConfigDict(extra="forbid")

    conversation_id: str
    title: str | None = None
    messages: list[ConversationMessage] = Field(default_factory=list)
    created_at: datetime | None = None
    updated_at: datetime | None = None
