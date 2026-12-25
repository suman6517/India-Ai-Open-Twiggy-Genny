"""Schemas for customer allergy profile MCP tools."""

from __future__ import annotations

from pydantic import BaseModel, ConfigDict, Field, field_validator

from mcp_server.schemas.common import StrictInputModel

SUPPORTED_ALLERGENS: tuple[str, ...] = (
    "DAIRY",
    "GLUTEN",
    "SOY",
    "PEANUT",
    "TREE_NUT",
    "EGG",
    "SHELLFISH",
)
SUPPORTED_ALLERGEN_SET = frozenset(SUPPORTED_ALLERGENS)


class GetAllergyProfileInput(StrictInputModel):
    """Input for fetching the authenticated customer's allergy profile.

    No fields are required. The backend identifies the user from the bearer token.
    """


class UpdateAllergyProfileInput(StrictInputModel):
    """Input for replacing the authenticated customer's saved allergy profile.

    ``allergens`` is a full replacement list. An empty list clears all saved
    allergies, but only when ``confirmUpdate`` is explicitly true.
    """

    allergens: list[str] = Field(
        description=(
            "Full replacement list of supported allergen values. "
            "Use an empty list to clear all saved allergies."
        ),
    )
    confirmUpdate: bool = Field(
        description=(
            "Must be true only when the user has explicitly confirmed saving "
            "the allergy profile change."
        ),
    )

    @field_validator("allergens", mode="before")
    @classmethod
    def validate_allergens_list(cls, value: object) -> object:
        """Validate allergen list shape and element values.

        Rejects null lists/elements, duplicates, and unsupported values.
        Normalizes accepted string values to uppercase canonical enum names.
        """

        if value is None:
            raise ValueError("allergens must be a list; null is not allowed")
        if not isinstance(value, list):
            raise ValueError("allergens must be a list of supported allergen strings")

        normalized: list[str] = []
        seen: set[str] = set()
        for index, item in enumerate(value):
            if item is None:
                raise ValueError(f"allergens[{index}] must not be null")
            if not isinstance(item, str):
                raise ValueError(f"allergens[{index}] must be a string allergen value")
            candidate = item.strip().upper()
            if not candidate:
                raise ValueError(f"allergens[{index}] must not be empty")
            if candidate not in SUPPORTED_ALLERGEN_SET:
                allowed = ", ".join(SUPPORTED_ALLERGENS)
                raise ValueError(f"Unsupported allergen '{item}'. Supported values: {allowed}")
            if candidate in seen:
                raise ValueError(f"Duplicate allergen '{candidate}' is not allowed")
            seen.add(candidate)
            normalized.append(candidate)
        return normalized


class AllergyProfileOutput(BaseModel):
    """Safe allergy profile returned to the MCP client."""

    model_config = ConfigDict(extra="ignore")

    allergens: list[str]
    supportedAllergens: list[str] = Field(default_factory=lambda: list(SUPPORTED_ALLERGENS))
    profile_notice: str = (
        "Allergy profile data is backend-authenticated customer data. Do not expose or "
        "request credentials, JWTs, or internal security fields."
    )
    safety_notice: str = (
        "Dish items with undeclared allergen information (allergensDeclared=false) are "
        "unknown and must not be treated as safe for users with saved allergies."
    )
