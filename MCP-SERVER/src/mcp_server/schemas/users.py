"""Schemas for user profile and preference MCP tools."""

from __future__ import annotations

from decimal import Decimal
from typing import Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, field_validator

from mcp_server.schemas.common import StrictInputModel

DietTypeValue = Literal["VEG", "NONVEG", "EGG", "JAIN"]
ALLOWED_DIET_TYPES = {"VEG", "NONVEG", "EGG", "JAIN"}
# "Eggetarian" is accepted by the backend eval-token flow as an alias for EGG.
# We normalize it to the verified backend DietType enum value (EGG) only.
EGGETARIAN_ALIAS = "EGGETARIAN"


class GetCurrentUserInput(StrictInputModel):
    """Input for fetching the authenticated current user.

    No fields are required. The backend identifies the user from the bearer token.
    """


class UpdatePreferencesInput(StrictInputModel):
    """Input for updating the authenticated user's food preferences.

    Omitted fields preserve the existing stored value. This MCP tool performs a
    read-merge-write because the backend PUT endpoint replaces preference fields
    and clears omitted nullable fields.

    ``confirmUpdate`` must be true to prevent accidental preference changes.
    """

    dietType: str | None = None
    city: str | None = Field(default=None, max_length=50)
    budgetLimit: Decimal | None = Field(default=None, ge=Decimal("0.0"), le=Decimal("99999999.99"))
    confirmationThreshold: Decimal | None = Field(
        default=None, ge=Decimal("0.0"), le=Decimal("99999999.99")
    )
    confirmUpdate: bool

    @field_validator("dietType", mode="before")
    @classmethod
    def normalize_diet_type(cls, value: object) -> object:
        """Normalize and validate diet type.

        Accepts verified backend DietType values and the documented EGGETARIAN
        alias, which is mapped to EGG.
        """

        if value is None:
            return None
        if not isinstance(value, str):
            raise TypeError("dietType must be a string or null")
        normalized = value.strip().upper()
        if not normalized:
            raise ValueError("dietType must not be empty")
        if normalized == EGGETARIAN_ALIAS:
            return "EGG"
        if normalized not in ALLOWED_DIET_TYPES:
            allowed = ", ".join(sorted(ALLOWED_DIET_TYPES))
            raise ValueError(f"dietType must be one of: {allowed} (or EGGETARIAN alias for EGG)")
        return normalized

    @field_validator("city", mode="before")
    @classmethod
    def normalize_city(cls, value: object) -> object:
        """Trim city and treat blank as an explicit clear (null)."""

        if value is None:
            return None
        if isinstance(value, str):
            trimmed = value.strip()
            return trimmed or None
        return value


class CurrentUserOutput(BaseModel):
    """Safe current-user profile/preferences returned to the MCP client."""

    model_config = ConfigDict(extra="ignore")

    id: UUID
    email: str
    displayName: str | None = None
    phone: str | None = None
    dietType: str | None = None
    city: str | None = None
    budgetLimit: Decimal | None = None
    confirmationThreshold: Decimal
    profile_notice: str = (
        "Profile data is backend-authenticated customer data. Do not expose or "
        "request credentials, JWTs, or internal security fields."
    )
