"""Application service for customer allergy profile operations."""

from __future__ import annotations

from typing import Any

from fastmcp.exceptions import ToolError

from mcp_server.clients.backend_client import BackendApiClient
from mcp_server.schemas.allergies import (
    SUPPORTED_ALLERGEN_SET,
    SUPPORTED_ALLERGENS,
    AllergyProfileOutput,
    GetAllergyProfileInput,
    UpdateAllergyProfileInput,
)
from mcp_server.services._response import unwrap_api_data

_CONFIRMATION_REQUIRED_MESSAGE = (
    "Explicit confirmation is required before updating allergies. "
    "Set confirmUpdate=true only when the user has clearly asked to save these allergy changes. "
    "An empty list clears saved allergies and also requires explicit confirmation."
)


def _normalize_allergen_list(value: object, *, context: str) -> list[str]:
    """Normalize backend allergen payload into a validated list of enum names."""

    if not isinstance(value, list):
        raise TypeError(f"{context} allergens must be a list")

    normalized: list[str] = []
    for index, item in enumerate(value):
        if not isinstance(item, str):
            raise TypeError(f"{context} allergens[{index}] must be a string")
        candidate = item.strip().upper()
        if candidate not in SUPPORTED_ALLERGEN_SET:
            allowed = ", ".join(SUPPORTED_ALLERGENS)
            raise ValueError(
                f"{context} contains unsupported allergen '{item}'. Supported values: {allowed}"
            )
        normalized.append(candidate)
    return normalized


def _allergy_output_from_data(data: dict[str, Any], *, context: str) -> AllergyProfileOutput:
    """Validate and normalize backend allergy profile payload."""

    if "allergens" not in data:
        raise TypeError(f"{context} response data must include 'allergens'")
    allergens = _normalize_allergen_list(data["allergens"], context=context)
    return AllergyProfileOutput(allergens=allergens)


class AllergyService:
    """Orchestrates allergy profile operations against the backend."""

    async def get_allergy_profile(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: GetAllergyProfileInput,
    ) -> AllergyProfileOutput:
        """Fetch the authenticated user's saved allergy profile."""

        del request
        payload = await client.get_allergy_profile(token=token)
        data = unwrap_api_data(payload, context="get allergy profile")
        if not isinstance(data, dict):
            raise TypeError("get allergy profile response data must be an object")
        return _allergy_output_from_data(data, context="get allergy profile")

    async def update_allergy_profile(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: UpdateAllergyProfileInput,
    ) -> AllergyProfileOutput:
        """Replace the authenticated user's saved allergy profile.

        This is a meaningful mutation and must not be retried automatically.
        The backend performs a full replacement; an empty list clears allergies.
        """

        if request.confirmUpdate is not True:
            raise ToolError(_CONFIRMATION_REQUIRED_MESSAGE)

        body = {"allergens": list(request.allergens)}
        payload = await client.update_allergy_profile(token=token, json=body)
        data = unwrap_api_data(payload, context="update allergy profile")
        if not isinstance(data, dict):
            raise TypeError("update allergy profile response data must be an object")
        return _allergy_output_from_data(data, context="update allergy profile")
