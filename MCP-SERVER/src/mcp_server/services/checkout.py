"""Application service for checkout preview and order placement operations."""

from __future__ import annotations

from typing import Any

from fastmcp.exceptions import ToolError

from mcp_server.clients.backend_client import BackendApiClient
from mcp_server.schemas.checkout import (
    PlaceOrderInput,
    PlaceOrderOutput,
    PreviewOrderInput,
    PreviewOrderOutput,
)
from mcp_server.services._response import unwrap_api_data


class CheckoutService:
    """Orchestrates checkout operations against the backend."""

    async def preview_order(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: PreviewOrderInput,
    ) -> PreviewOrderOutput:
        """Preview checkout for the authenticated user's active cart.

        This is a backend POST that may create a time-limited confirmation
        record. It must not be retried automatically on ambiguous failures.
        The backend is the source of truth for pricing and confirmation state.
        """

        payload = await client.preview_checkout(
            token=token,
            json=request.to_request_body(),
        )
        data = unwrap_api_data(payload, context="preview order")
        if not isinstance(data, dict):
            raise TypeError("preview order response data must be an object")

        preview_payload: dict[str, Any] = {
            "cartId": data.get("cartId"),
            "cartVersion": data.get("cartVersion"),
            "addressId": data.get("addressId"),
            "restaurantGroups": data.get("restaurantGroups", []),
            "itemTotal": data.get("itemTotal"),
            "deliveryFee": data.get("deliveryFee"),
            "taxes": data.get("taxes"),
            "grandTotal": data.get("grandTotal"),
            "currency": data.get("currency"),
            "confirmationRequired": data.get("confirmationRequired"),
            "confirmationId": data.get("confirmationId"),
            "confirmationExpiresAt": data.get("confirmationExpiresAt"),
        }
        return PreviewOrderOutput.model_validate(preview_payload)

    async def place_order(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: PlaceOrderInput,
    ) -> PlaceOrderOutput:
        """Place an order using a backend-issued checkout confirmation.

        This is a non-idempotent mutation. It must only be called after genuine
        user confirmation and must not be retried automatically on ambiguous
        failures.
        """

        if request.confirm is not True:
            raise ToolError(
                "Explicit user confirmation is required before placing an order. "
                "Set confirm=true only after the user has clearly confirmed."
            )

        payload = await client.confirm_checkout(
            token=token,
            json=request.to_request_body(),
        )
        data = unwrap_api_data(payload, context="place order")
        if not isinstance(data, dict):
            raise TypeError("place order response data must be an object")

        checkout_id = data.get("checkoutId")
        orders = data.get("orders")
        if not checkout_id or not isinstance(orders, list) or not orders:
            raise ToolError("The backend did not confirm order placement. No order was recorded.")

        order_payload: dict[str, Any] = {
            "checkoutId": data.get("checkoutId"),
            "cartId": data.get("cartId"),
            "orders": orders,
            "itemTotal": data.get("itemTotal"),
            "deliveryFee": data.get("deliveryFee"),
            "taxes": data.get("taxes"),
            "grandTotal": data.get("grandTotal"),
            "currency": data.get("currency"),
            "createdAt": data.get("createdAt"),
            "order_placed": True,
        }
        return PlaceOrderOutput.model_validate(order_payload)
