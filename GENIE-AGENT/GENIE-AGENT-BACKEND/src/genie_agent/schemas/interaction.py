"""Typed structured interaction payloads for chat responses (backward compatible)."""

from __future__ import annotations

from typing import Any, Literal

from pydantic import BaseModel, ConfigDict, Field


class InteractionOption(BaseModel):
    model_config = ConfigDict(extra="forbid")

    id: str = Field(min_length=1)
    label: str = Field(min_length=1)
    value: str | None = None
    description: str | None = None
    entity_id: str | None = None
    metadata: dict[str, Any] = Field(default_factory=dict)


class InteractionField(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: str = Field(min_length=1)
    label: str = Field(min_length=1)
    type: Literal["text", "phone", "postal_code", "select", "number"] = "text"
    required: bool = False
    value: str | None = None
    placeholder: str | None = None
    options: list[InteractionOption] = Field(default_factory=list)


class PendingInteraction(BaseModel):
    """Interaction emitted to client and/or stored in graph state."""

    model_config = ConfigDict(extra="forbid")

    interaction_id: str = Field(min_length=1)
    kind: Literal[
        "clarification",
        "single_select",
        "multi_select",
        "form",
        "quantity_select",
        "confirmation",
        "text",
    ]
    prompt: str = Field(min_length=1)
    options: list[InteractionOption] = Field(default_factory=list)
    fields: list[InteractionField] = Field(default_factory=list)
    context: dict[str, Any] = Field(default_factory=dict)
    allow_text_input: bool = True
    expires_at: str | None = None
