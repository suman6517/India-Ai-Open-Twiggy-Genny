from __future__ import annotations

import asyncio
from uuid import UUID

import pytest

from mcp_server.clients.errors import BackendResponseError
from mcp_server.schemas.checkout import PreviewOrderInput
from mcp_server.services.checkout import CheckoutService


class _FakeBackendClient:
    def __init__(self, response: object) -> None:
        self.response = response
        self.calls: list[dict[str, object]] = []

    async def preview_checkout(self, *, token: str, json: dict[str, object]) -> object:
        self.calls.append({"token": token, "json": json})
        return self.response


def _preview_data() -> dict[str, object]:
    return {
        "cartId": "11111111-1111-1111-1111-111111111111",
        "cartVersion": 2,
        "addressId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
        "restaurantGroups": [
            {
                "restaurantId": "r1",
                "restaurantName": "Spice Hub",
                "items": [
                    {
                        "dishId": "d1",
                        "dishName": "Paneer Tikka",
                        "quantity": 2,
                        "unitPrice": 120.0,
                        "lineTotal": 240.0,
                    }
                ],
                "itemTotal": 240.0,
                "deliveryFee": 30.0,
                "taxes": 12.0,
                "grandTotal": 282.0,
            }
        ],
        "itemTotal": 240.0,
        "deliveryFee": 30.0,
        "taxes": 12.0,
        "grandTotal": 282.0,
        "currency": "INR",
        "confirmationRequired": True,
        "confirmationId": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
        "confirmationExpiresAt": "2026-03-13T10:15:30Z",
    }


def test_preview_order_service_returns_typed_output() -> None:
    client = _FakeBackendClient(
        response={"success": True, "message": "ok", "data": _preview_data()}
    )
    service = CheckoutService()

    result = asyncio.run(
        service.preview_order(
            client=client,  # type: ignore[arg-type]
            token="token-1",
            request=PreviewOrderInput(addressId=UUID("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")),
        )
    )

    assert client.calls == [
        {
            "token": "token-1",
            "json": {"addressId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"},
        }
    ]
    assert result.cartVersion == 2
    assert result.confirmationRequired is True
    assert str(result.confirmationId) == "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"
    assert result.grandTotal == 282.0
    assert result.restaurantGroups[0].items[0].dishName == "Paneer Tikka"
    assert "does not place an order" in result.preview_notice.lower()


def test_preview_order_service_rejects_bad_envelope() -> None:
    client = _FakeBackendClient(response={"oops": True})
    service = CheckoutService()

    with pytest.raises(BackendResponseError):
        asyncio.run(
            service.preview_order(
                client=client,  # type: ignore[arg-type]
                token="token-1",
                request=PreviewOrderInput(addressId=UUID("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")),
            )
        )


def test_preview_order_service_rejects_bad_data_shape() -> None:
    client = _FakeBackendClient(response={"success": True, "message": "ok", "data": []})
    service = CheckoutService()

    with pytest.raises(TypeError):
        asyncio.run(
            service.preview_order(
                client=client,  # type: ignore[arg-type]
                token="token-1",
                request=PreviewOrderInput(addressId=UUID("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")),
            )
        )
