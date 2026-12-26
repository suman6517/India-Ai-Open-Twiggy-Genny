"""Chat API schemas (scaffold)."""

from pydantic import BaseModel, Field


class ChatRequest(BaseModel):
    """Incoming chat request (placeholder)."""

    conversation_id: str | None = None
    message: str = Field(min_length=1)


class ChatResponse(BaseModel):
    """Chat response (placeholder)."""

    conversation_id: str
    message: str
