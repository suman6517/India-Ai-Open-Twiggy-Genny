"""Application service for checkout preview operations."""

from __future__ import annotations

from typing import Any

from mcp_server.clients.backend_client import BackendApiClient
from mcp_server.schemas.checkout import PreviewOrderInput, PreviewOrderOutput
from mcp_server.services._response import unwrap_api_data


class CheckoutService:
    """Orchestrates checkout preview operations against the backend."""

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

        payload = await client.preview_checkout(token=token, json=request.to_request_body())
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
