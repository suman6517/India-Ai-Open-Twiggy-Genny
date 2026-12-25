"""User profile and preference MCP tools."""

from __future__ import annotations

from fastmcp import Context, FastMCP
from fastmcp.exceptions import ToolError
from pydantic import ValidationError

from mcp_server.clients.errors import BackendError, to_tool_error
from mcp_server.schemas.users import CurrentUserOutput, GetCurrentUserInput, UpdatePreferencesInput
from mcp_server.services.auth_context import require_current_bearer_token
from mcp_server.services.dependencies import get_backend_client
from mcp_server.services.users import UserService

_GET_CURRENT_USER_DESCRIPTION = (
    "Get the authenticated Twiggy Genie customer's profile and food preferences "
    "using the verified backend endpoint. Returns only customer-safe fields such as "
    "id, email, display name, phone, diet type, city, budget limit, and confirmation "
    "threshold. Never returns credentials, JWTs, password hashes, or internal security "
    "fields. Authentication is handled by the MCP server from the request's Bearer "
    "token; do not pass tokens or user IDs."
)

_UPDATE_PREFERENCES_DESCRIPTION = (
    "Update the authenticated Twiggy Genie customer's saved food preferences using the "
    "verified backend endpoint. Only use this when the user has explicitly asked to "
    "change their saved preferences. This tool requires confirmUpdate=true; do not call "
    "it without explicit user intent/confirmation. Omitted fields preserve existing "
    "stored values (the tool performs a read-merge-write because the backend PUT replaces "
    "preference fields). Supported fields: dietType (VEG/NONVEG/EGG/JAIN; EGGETARIAN alias "
    "maps to EGG), city, budgetLimit, confirmationThreshold. This is a meaningful mutation: "
    "do not retry automatically on ambiguous failures. Authentication is handled by the MCP "
    "server from the request's Bearer token; do not pass tokens or user IDs."
)

_service = UserService()


async def get_current_user(ctx: Context) -> CurrentUserOutput:
    """Fetch the current authenticated user's profile/preferences."""

    try:
        request = GetCurrentUserInput()
    except ValidationError as exc:
        raise ToolError(
            f"Invalid get_current_user input: {exc.errors()[0].get('msg', 'invalid input')}"
        ) from exc

    token = require_current_bearer_token()
    client = get_backend_client(ctx)
    try:
        return await _service.get_current_user(client=client, token=token, request=request)
    except BackendError as exc:
        raise to_tool_error(exc) from exc


async def update_preferences(
    ctx: Context,
    *,
    confirmUpdate: bool,
    dietType: str | None = None,
    city: str | None = None,
    budgetLimit: float | str | None = None,
    confirmationThreshold: float | str | None = None,
) -> CurrentUserOutput:
    """Update the current authenticated user's saved preferences."""

    # Build input with only explicitly provided (non-None) preference fields so
    # omitted fields preserve existing values in the read-merge-write service.
    raw: dict[str, object] = {"confirmUpdate": confirmUpdate}
    if dietType is not None:
        raw["dietType"] = dietType
    if city is not None:
        raw["city"] = city
    if budgetLimit is not None:
        raw["budgetLimit"] = budgetLimit
    if confirmationThreshold is not None:
        raw["confirmationThreshold"] = confirmationThreshold

    try:
        request = UpdatePreferencesInput.model_validate(raw)
    except ValidationError as exc:
        raise ToolError(
            f"Invalid update_preferences input: {exc.errors()[0].get('msg', 'invalid input')}"
        ) from exc

    token = require_current_bearer_token()
    client = get_backend_client(ctx)
    try:
        return await _service.update_preferences(client=client, token=token, request=request)
    except BackendError as exc:
        raise to_tool_error(exc) from exc


def register_user_tools(mcp: FastMCP) -> None:
    """Register user profile/preference tools with the MCP server."""

    mcp.tool(get_current_user, name="get_current_user", description=_GET_CURRENT_USER_DESCRIPTION)
    mcp.tool(
        update_preferences,
        name="update_preferences",
        description=_UPDATE_PREFERENCES_DESCRIPTION,
    )
