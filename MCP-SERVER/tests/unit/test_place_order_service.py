from __future__ import annotations

import asyncio
from uuid import UUID

import pytest
from fastmcp.exceptions import ToolError

from mcp_server.clients.errors import BackendResponseError
from mcp_server.schemas.checkout import PlaceOrderInput
from mcp_server.services.checkout import CheckoutService


class _FakeBackendClient:
    def __init__(self, response: object = None, exc: Exception | None = None) -> None:
        self.response = response
        self.exc = exc
        self.calls: list[dict[str, object]] = []

    async def confirm_checkout(self, *, token: str, json: dict[str, object]) -> object:
        self.calls.append({"token": token, "json": json})
        if self.exc is not None:
            raise self.exc
        return self.response


def _place_order_data() -> dict[str, object]:
    return {
        "checkoutId": "cccccccc-cccc-cccc-cccc-cccccccccccc",
        "cartId": "11111111-1111-1111-1111-111111111111",
        "orders": [
            {
                "orderId": "dddddddd-dddd-dddd-dddd-dddddddddddd",
                "checkoutId": "cccccccc-cccc-cccc-cccc-cccccccccccc",
                "restaurantId": "r1",
                "restaurantName": "Spice Hub",
                "status": "PLACED",
                "paymentStatus": "NOT_REQUIRED",
                "itemTotal": 240.0,
                "deliveryFee": 30.0,
                "taxes": 12.0,
                "discountTotal": 0.0,
                "grandTotal": 282.0,
                "currency": "INR",
                "placedAt": "2026-03-13T10:20:30Z",
                "cancelledAt": None,
                "cancelReason": None,
                "deliveryAddress": None,
                "items": [],
                "statusHistory": [],
            }
        ],
        "itemTotal": 240.0,
        "deliveryFee": 30.0,
        "taxes": 12.0,
        "grandTotal": 282.0,
        "currency": "INR",
        "createdAt": "2026-03-13T10:20:30Z",
    }


def _request(*, confirm: bool = True) -> PlaceOrderInput:
    return PlaceOrderInput(
        addressId=UUID("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"),
        confirmationId=UUID("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"),
        confirm=confirm,
    )


def test_place_order_service_requires_explicit_confirmation() -> None:
    client = _FakeBackendClient(
        response={"success": True, "message": "ok", "data": _place_order_data()}
    )
    service = CheckoutService()

    with pytest.raises(ToolError, match="Explicit user confirmation is required"):
        asyncio.run(
            service.place_order(
                client=client,  # type: ignore[arg-type]
                token="token-1",
                request=_request(confirm=False),
            )
        )

    assert client.calls == []


def test_place_order_service_calls_backend_and_returns_output() -> None:
    client = _FakeBackendClient(
        response={"success": True, "message": "ok", "data": _place_order_data()}
    )
    service = CheckoutService()

    result = asyncio.run(
        service.place_order(
            client=client,  # type: ignore[arg-type]
            token="token-1",
            request=_request(confirm=True),
        )
    )

    assert client.calls == [
        {
            "token": "token-1",
            "json": {
                "addressId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                "confirmationId": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
                "confirm": True,
            },
        }
    ]
    assert str(result.checkoutId) == "cccccccc-cccc-cccc-cccc-cccccccccccc"
    assert result.order_placed is True
    assert result.orders[0].status == "PLACED"


def test_place_order_service_rejects_missing_confirmation_in_response() -> None:
    client = _FakeBackendClient(
        response={
            "success": True,
            "message": "ok",
            "data": {"checkoutId": "cccccccc-cccc-cccc-cccc-cccccccccccc", "orders": []},
        }
    )
    service = CheckoutService()

    with pytest.raises(ToolError, match="did not confirm order placement"):
        asyncio.run(
            service.place_order(
                client=client,  # type: ignore[arg-type]
                token="token-1",
                request=_request(confirm=True),
            )
        )


def test_place_order_service_rejects_bad_envelope() -> None:
    client = _FakeBackendClient(response={"oops": True})
    service = CheckoutService()

    with pytest.raises(BackendResponseError):
        asyncio.run(
            service.place_order(
                client=client,  # type: ignore[arg-type]
                token="token-1",
                request=_request(confirm=True),
            )
        )


def test_place_order_service_does_not_retry_on_backend_error() -> None:
    client = _FakeBackendClient(exc=RuntimeError("boom"))
    service = CheckoutService()

    with pytest.raises(RuntimeError):
        asyncio.run(
            service.place_order(
                client=client,  # type: ignore[arg-type]
                token="token-1",
                request=_request(confirm=True),
            )
        )

    assert len(client.calls) == 1
