"""Application service for user profile and preference operations."""

from __future__ import annotations

from typing import Any

from fastmcp.exceptions import ToolError

from mcp_server.clients.backend_client import BackendApiClient
from mcp_server.schemas.users import CurrentUserOutput, GetCurrentUserInput, UpdatePreferencesInput
from mcp_server.services._response import unwrap_api_data

_CONFIRMATION_REQUIRED_MESSAGE = (
    "Explicit confirmation is required before updating preferences. "
    "Set confirmUpdate=true only when the user has clearly asked to save these preference changes."
)


def _current_user_output_from_data(data: dict[str, Any]) -> CurrentUserOutput:
    """Validate and normalize backend current-user payload."""

    return CurrentUserOutput.model_validate(data)


class UserService:
    """Orchestrates user profile/preference operations against the backend."""

    async def get_current_user(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: GetCurrentUserInput,
    ) -> CurrentUserOutput:
        """Fetch the authenticated user's profile and preferences."""

        del request
        payload = await client.get_current_user(token=token)
        data = unwrap_api_data(payload, context="get current user")
        if not isinstance(data, dict):
            raise TypeError("get current user response data must be an object")
        return _current_user_output_from_data(data)

    async def update_preferences(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: UpdatePreferencesInput,
    ) -> CurrentUserOutput:
        """Update authenticated user's preferences with explicit confirmation.

        This is a meaningful mutation and must not be retried automatically.
        The backend PUT contract replaces preference fields; this service performs
        a read-merge-write so omitted fields preserve existing values.
        """

        if request.confirmUpdate is not True:
            raise ToolError(_CONFIRMATION_REQUIRED_MESSAGE)

        # Read current state first so omitted fields are preserved.
        current_payload = await client.get_current_user(token=token)
        current_data = unwrap_api_data(current_payload, context="get current user")
        if not isinstance(current_data, dict):
            raise TypeError("get current user response data must be an object")
        current = _current_user_output_from_data(current_data)

        provided = request.model_fields_set

        diet_type = request.dietType if "dietType" in provided else current.dietType
        city = request.city if "city" in provided else current.city
        budget_limit = request.budgetLimit if "budgetLimit" in provided else current.budgetLimit
        confirmation_threshold = (
            request.confirmationThreshold
            if "confirmationThreshold" in provided
            else current.confirmationThreshold
        )

        if "confirmationThreshold" in provided and request.confirmationThreshold is None:
            raise ToolError("confirmationThreshold cannot be null.")
        if confirmation_threshold is None:
            raise ToolError("confirmationThreshold cannot be null.")

        body: dict[str, object] = {
            "dietType": diet_type,
            "city": city,
            "budgetLimit": float(budget_limit) if budget_limit is not None else None,
            "confirmationThreshold": float(confirmation_threshold),
        }

        payload = await client.update_current_user(token=token, json=body)
        data = unwrap_api_data(payload, context="update preferences")
        if not isinstance(data, dict):
            raise TypeError("update preferences response data must be an object")
        return _current_user_output_from_data(data)
