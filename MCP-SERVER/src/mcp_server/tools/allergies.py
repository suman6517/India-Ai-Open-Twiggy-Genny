"""Customer allergy profile MCP tools."""

from __future__ import annotations

from fastmcp import Context, FastMCP
from fastmcp.exceptions import ToolError
from pydantic import ValidationError

from mcp_server.clients.errors import BackendError, to_tool_error
from mcp_server.schemas.allergies import (
    SUPPORTED_ALLERGENS,
    AllergyProfileOutput,
    GetAllergyProfileInput,
    UpdateAllergyProfileInput,
)
from mcp_server.services.allergies import AllergyService
from mcp_server.services.auth_context import require_current_bearer_token
from mcp_server.services.dependencies import get_backend_client

_GET_ALLERGY_PROFILE_DESCRIPTION = (
    "Get the authenticated Twiggy Genie customer's saved allergy profile using the "
    "verified backend endpoint. Returns the backend-confirmed allergen list (empty list "
    "means no saved allergies). Never returns credentials, JWTs, or internal security "
    "fields. Authentication is handled by the MCP server from the request's Bearer token; "
    "do not pass tokens or user IDs. Allergen and dietary preferences are separate; this "
    "tool does not change diet type. Dishes with undeclared allergen information "
    "(allergensDeclared=false) are unknown and must not be treated as safe for users with "
    "saved allergies."
)

_UPDATE_ALLERGY_PROFILE_DESCRIPTION = (
    "Replace the authenticated Twiggy Genie customer's saved allergy profile using the "
    "verified backend endpoint. Only use this when the user has explicitly asked to save "
    "allergy changes. This tool requires confirmUpdate=true; do not call it without "
    "explicit user confirmation. The allergens field is a full replacement list. "
    "An empty list clears all saved allergies, but only after explicit confirmation. "
    f"Supported allergen values: {', '.join(SUPPORTED_ALLERGENS)}. "
    "Reject unsupported values, duplicates, and null elements. Do not silently infer or "
    "modify allergies from ambiguous conversation. This tool does not change diet type and "
    "does not automatically modify cart items; backend/cart/checkout safety checks still apply. "
    "This is a meaningful mutation: do not retry automatically on ambiguous failures. "
    "Authentication is handled by the MCP server from the request's Bearer token; do not "
    "pass tokens or user IDs."
)

_service = AllergyService()


async def get_allergy_profile(ctx: Context) -> AllergyProfileOutput:
    """Fetch the current authenticated user's allergy profile."""

    try:
        request = GetAllergyProfileInput()
    except ValidationError as exc:
        raise ToolError(
            f"Invalid get_allergy_profile input: {exc.errors()[0].get('msg', 'invalid input')}"
        ) from exc

    token = require_current_bearer_token()
    client = get_backend_client(ctx)
    try:
        return await _service.get_allergy_profile(client=client, token=token, request=request)
    except BackendError as exc:
        raise to_tool_error(exc) from exc


async def update_allergy_profile(
    ctx: Context,
    *,
    allergens: list[str],
    confirmUpdate: bool,
) -> AllergyProfileOutput:
    """Replace the current authenticated user's saved allergy profile."""

    try:
        request = UpdateAllergyProfileInput.model_validate(
            {"allergens": allergens, "confirmUpdate": confirmUpdate}
        )
    except ValidationError as exc:
        raise ToolError(
            f"Invalid update_allergy_profile input: {exc.errors()[0].get('msg', 'invalid input')}"
        ) from exc

    token = require_current_bearer_token()
    client = get_backend_client(ctx)
    try:
        return await _service.update_allergy_profile(client=client, token=token, request=request)
    except BackendError as exc:
        raise to_tool_error(exc) from exc


def register_allergy_tools(mcp: FastMCP) -> None:
    """Register allergy profile tools with the MCP server."""

    mcp.tool(
        get_allergy_profile,
        name="get_allergy_profile",
        description=_GET_ALLERGY_PROFILE_DESCRIPTION,
    )
    mcp.tool(
        update_allergy_profile,
        name="update_allergy_profile",
        description=_UPDATE_ALLERGY_PROFILE_DESCRIPTION,
    )
