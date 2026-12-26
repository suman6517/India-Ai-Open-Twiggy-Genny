"""Chat API schemas."""

from pydantic import BaseModel, ConfigDict, Field


class ChatRequest(BaseModel):
    """Incoming chat request."""

    model_config = ConfigDict(extra="forbid")

    conversation_id: str | None = Field(default=None, min_length=1)
    message: str = Field(min_length=1, max_length=4000)


class ChatResponse(BaseModel):
    """Chat response."""

    model_config = ConfigDict(extra="forbid")

    conversation_id: str
    message: str
    status: str = "completed"
