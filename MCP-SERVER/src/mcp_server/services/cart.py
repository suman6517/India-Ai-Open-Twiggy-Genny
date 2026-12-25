"""Application service for cart operations."""

from __future__ import annotations

from typing import Any

from mcp_server.clients.backend_client import BackendApiClient
from mcp_server.schemas.cart import AddToCartInput, CartOutput, ViewCartInput
from mcp_server.services._response import unwrap_api_data


def _cart_output_from_data(data: dict[str, Any]) -> CartOutput:
    """Normalize backend cart payload into the MCP cart output schema."""

    cart_payload: dict[str, Any] = {
        "id": data.get("id"),
        "status": data.get("status"),
        "restaurantGroups": data.get("restaurantGroups", []),
        "subtotal": data.get("subtotal"),
        "totalItems": data.get("totalItems"),
        "totalRestaurants": data.get("totalRestaurants"),
    }
    return CartOutput.model_validate(cart_payload)


class CartService:
    """Orchestrates cart operations against the backend."""

    async def add_to_cart(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: AddToCartInput,
    ) -> CartOutput:
        """Add an item to the authenticated user's cart.

        This is a non-idempotent mutation and must not be retried automatically.
        """

        payload = await client.add_cart_item(token=token, json=request.to_request_body())
        data = unwrap_api_data(payload, context="add to cart")
        if not isinstance(data, dict):
            raise TypeError("add to cart response data must be an object")
        return _cart_output_from_data(data)

    async def view_cart(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: ViewCartInput,
    ) -> CartOutput:
        """Fetch the authenticated user's cart.

        The backend returns the active cart. If no active cart exists, it returns
        an empty cart response (id may be null) rather than creating one in the
        database. This call is read-oriented and must not be retried blindly on
        ambiguous transport failures.
        """

        del request  # no request fields; kept for explicit typed orchestration
        payload = await client.get_cart(token=token)
        data = unwrap_api_data(payload, context="view cart")
        if not isinstance(data, dict):
            raise TypeError("view cart response data must be an object")
        return _cart_output_from_data(data)
