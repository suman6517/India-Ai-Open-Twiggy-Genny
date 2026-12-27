"""Conversation/chat API schemas."""

from __future__ import annotations

from datetime import UTC, datetime
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

from genie_agent.schemas.interaction import PendingInteraction
from genie_agent.schemas.structured_content import ChatStructuredBlock


class InteractionSubmission(BaseModel):
    model_config = ConfigDict(extra="forbid")

    interaction_id: str = Field(min_length=1)
    selected_option_id: str | None = None
    selected_option_ids: list[str] = Field(default_factory=list)
    form_values: dict[str, str] = Field(default_factory=dict)
    quantity: int | None = None


class ChatRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    message: str = Field(min_length=1, max_length=4000)
    conversation_id: UUID | None = None
    interaction_response: InteractionSubmission | None = None


class ChatResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    conversation_id: UUID | str
    response: str
    status: str = "ok"
    structured_blocks: list[ChatStructuredBlock] = Field(default_factory=list)
    interaction: PendingInteraction | None = None


class ConversationSummary(BaseModel):
    model_config = ConfigDict(extra="allow")

    conversation_id: UUID | str
    title: str | None = None
    status: str = "active"
    created_at: datetime = Field(default_factory=lambda: datetime.now(UTC))
    updated_at: datetime = Field(default_factory=lambda: datetime.now(UTC))
    last_message_preview: str | None = None


class ConversationMessage(BaseModel):
    model_config = ConfigDict(extra="forbid")

    role: str
    content: str
    created_at: datetime = Field(default_factory=lambda: datetime.now(UTC))
    structured_blocks: list[ChatStructuredBlock] | None = None
    interaction: PendingInteraction | None = None


class ConversationDetail(BaseModel):
    model_config = ConfigDict(extra="allow")

    conversation_id: UUID | str | None = None
    conversation: ConversationSummary | None = None
    messages: list[ConversationMessage] = Field(default_factory=list)

    def model_post_init(self, __context: object) -> None:
        if self.conversation_id is None and self.conversation is not None:
            self.conversation_id = self.conversation.conversation_id
