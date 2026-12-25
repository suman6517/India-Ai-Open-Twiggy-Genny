"""Shared schema helpers for MCP tool inputs and outputs."""

from __future__ import annotations

from typing import Any

from pydantic import BaseModel, ConfigDict


class StrictInputModel(BaseModel):
    """Base model for tool inputs.

    Tool inputs reject unknown fields to avoid silent misuse.
    """

    model_config = ConfigDict(extra="forbid")


class ApiPage(BaseModel):
    """Backend page envelope fields used by read tools."""

    model_config = ConfigDict(extra="ignore")

    page: int
    size: int
    totalElements: int
    totalPages: int
    first: bool
    last: bool


def as_non_empty_dict(value: object, *, name: str) -> dict[str, Any]:
    """Validate that a backend payload is a JSON object."""

    if not isinstance(value, dict):
        raise TypeError(f"{name} must be an object")
    return value
