from __future__ import annotations

import asyncio
from uuid import UUID

import pytest
from fastmcp.exceptions import ToolError

from mcp_server.schemas.orders import CancelOrderInput, TrackOrderInput
from mcp_server.services.orders import OrderService


class _FakeBackendClient:
    def __init__(self, response: object = None, exc: Exception | None = None) -> None:
        self.response = response
        self.exc = exc
        self.calls: list[dict[str, object]] = []

    async def get_order_tracking(self, *, order_id: str, token: str) -> object:
        self.calls.append({"method": "get_order_tracking", "order_id": order_id, "token": token})
        if self.exc is not None:
            raise self.exc
        return self.response

    async def cancel_order(self, *, order_id: str, token: str, json: dict[str, object]) -> object:
        self.calls.append(
            {"method": "cancel_order", "order_id": order_id, "token": token, "json": json}
        )
        if self.exc is not None:
            raise self.exc
        return self.response


def test_track_order_service_returns_typed_output() -> None:
    client = _FakeBackendClient(
        response={
            "success": True,
            "message": "ok",
            "data": {
                "orderId": "11111111-1111-1111-1111-111111111111",
                "checkoutId": "cccccccc-cccc-cccc-cccc-cccccccccccc",
                "restaurantId": "r1",
                "restaurantName": "Spice Hub",
                "status": "OUT_FOR_DELIVERY",
                "statusHistory": [
                    {
                        "fromStatus": "PREPARING",
                        "toStatus": "OUT_FOR_DELIVERY",
                        "actorType": "SYSTEM",
                        "note": "Delivery simulation advanced",
                        "changedAt": "2026-03-13T10:30:00Z",
                    }
                ],
            },
        }
    )
    service = OrderService()

    result = asyncio.run(
        service.track_order(
            client=client,  # type: ignore[arg-type]
            token="token-1",
            request=TrackOrderInput(orderId=UUID("11111111-1111-1111-1111-111111111111")),
        )
    )

    assert client.calls == [
        {
            "method": "get_order_tracking",
            "order_id": "11111111-1111-1111-1111-111111111111",
            "token": "token-1",
        }
    ]
    assert result.status == "OUT_FOR_DELIVERY"
    assert result.statusHistory[0].toStatus == "OUT_FOR_DELIVERY"


def test_cancel_order_service_returns_typed_output() -> None:
    client = _FakeBackendClient(
        response={
            "success": True,
            "message": "ok",
            "data": {
                "order": {
                    "orderId": "11111111-1111-1111-1111-111111111111",
                    "checkoutId": "cccccccc-cccc-cccc-cccc-cccccccccccc",
                    "restaurantId": "r1",
                    "restaurantName": "Spice Hub",
                    "status": "CANCELLED",
                    "paymentStatus": "NOT_REQUIRED",
                    "itemTotal": 240.0,
                    "deliveryFee": 30.0,
                    "taxes": 12.0,
                    "discountTotal": 0.0,
                    "grandTotal": 282.0,
                    "currency": "INR",
                    "placedAt": "2026-03-13T10:20:30Z",
                    "cancelledAt": "2026-03-13T10:25:30Z",
                    "cancelReason": "Changed my mind",
                    "deliveryAddress": None,
                    "items": [],
                    "statusHistory": [],
                },
                "refund": None,
            },
        }
    )
    service = OrderService()

    result = asyncio.run(
        service.cancel_order(
            client=client,  # type: ignore[arg-type]
            token="token-1",
            request=CancelOrderInput(
                orderId=UUID("11111111-1111-1111-1111-111111111111"),
                reason="Changed my mind",
            ),
        )
    )

    assert client.calls[0]["json"] == {"reason": "Changed my mind"}
    assert result.cancelled is True
    assert result.order.status == "CANCELLED"


def test_cancel_order_service_rejects_unconfirmed_cancellation() -> None:
    client = _FakeBackendClient(
        response={
            "success": True,
            "message": "ok",
            "data": {
                "order": {
                    "orderId": "11111111-1111-1111-1111-111111111111",
                    "status": "PLACED",
                },
                "refund": None,
            },
        }
    )
    service = OrderService()

    with pytest.raises(ToolError, match="did not confirm order cancellation"):
        asyncio.run(
            service.cancel_order(
                client=client,  # type: ignore[arg-type]
                token="token-1",
                request=CancelOrderInput(orderId=UUID("11111111-1111-1111-1111-111111111111")),
            )
        )


def test_cancel_order_service_does_not_retry_on_backend_error() -> None:
    client = _FakeBackendClient(exc=RuntimeError("boom"))
    service = OrderService()

    with pytest.raises(RuntimeError):
        asyncio.run(
            service.cancel_order(
                client=client,  # type: ignore[arg-type]
                token="token-1",
                request=CancelOrderInput(orderId=UUID("11111111-1111-1111-1111-111111111111")),
            )
        )

    assert len(client.calls) == 1
