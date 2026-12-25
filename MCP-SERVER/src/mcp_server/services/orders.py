"""Application service for order tracking and cancellation operations."""

from __future__ import annotations

from typing import Any

from fastmcp.exceptions import ToolError

from mcp_server.clients.backend_client import BackendApiClient
from mcp_server.schemas.orders import (
    CancelOrderInput,
    CancelOrderOutput,
    GetOrderDetailsInput,
    GetOrderDetailsOutput,
    ListOrdersInput,
    ListOrdersOutput,
    TrackOrderInput,
    TrackOrderOutput,
)
from mcp_server.services._response import unwrap_api_data


class OrderService:
    """Orchestrates order operations against the backend."""

    async def track_order(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: TrackOrderInput,
    ) -> TrackOrderOutput:
        """Fetch tracking details for an authenticated user's order."""

        payload = await client.get_order_tracking(
            order_id=str(request.orderId),
            token=token,
        )
        data = unwrap_api_data(payload, context="track order")
        if not isinstance(data, dict):
            raise TypeError("track order response data must be an object")

        tracking_payload: dict[str, Any] = {
            "orderId": data.get("orderId"),
            "checkoutId": data.get("checkoutId"),
            "restaurantId": data.get("restaurantId"),
            "restaurantName": data.get("restaurantName"),
            "status": data.get("status"),
            "statusHistory": data.get("statusHistory", []),
        }
        return TrackOrderOutput.model_validate(tracking_payload)

    async def list_orders(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: ListOrdersInput,
    ) -> ListOrdersOutput:
        """List authenticated user's checkout-grouped order history."""

        payload = await client.list_orders(token=token, params=request.to_query_params())
        data = unwrap_api_data(payload, context="list orders")
        if not isinstance(data, dict):
            raise TypeError("list orders response data must be an object")

        page_payload: dict[str, Any] = {
            "checkouts": data.get("content", []),
            "page": data.get("page"),
            "size": data.get("size"),
            "totalElements": data.get("totalElements"),
            "totalPages": data.get("totalPages"),
            "first": data.get("first"),
            "last": data.get("last"),
        }
        return ListOrdersOutput.model_validate(page_payload)

    async def get_order_details(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: GetOrderDetailsInput,
    ) -> GetOrderDetailsOutput:
        """Fetch a single order's details for the authenticated user."""

        payload = await client.get_order_details(
            order_id=str(request.orderId),
            token=token,
        )
        data = unwrap_api_data(payload, context="get order details")
        if not isinstance(data, dict):
            raise TypeError("get order details response data must be an object")

        return GetOrderDetailsOutput.model_validate({"order": data})

    async def cancel_order(
        self,
        *,
        client: BackendApiClient,
        token: str,
        request: CancelOrderInput,
    ) -> CancelOrderOutput:
        """Cancel an authenticated user's order.

        This is a backend mutation and must not be retried automatically on
        ambiguous failures.
        """

        payload = await client.cancel_order(
            order_id=str(request.orderId),
            token=token,
            json=request.to_request_body(),
        )
        data = unwrap_api_data(payload, context="cancel order")
        if not isinstance(data, dict):
            raise TypeError("cancel order response data must be an object")

        order = data.get("order")
        if not isinstance(order, dict):
            raise ToolError("The backend returned an invalid cancel order response.")

        status = order.get("status")
        if status != "CANCELLED":
            raise ToolError("The backend did not confirm order cancellation.")

        cancellation_payload: dict[str, Any] = {
            "order": order,
            "refund": data.get("refund"),
            "cancelled": True,
        }
        return CancelOrderOutput.model_validate(cancellation_payload)
