from __future__ import annotations

import asyncio

import pytest

from mcp_server.clients.errors import BackendResponseError
from mcp_server.schemas.cart import AddToCartInput
from mcp_server.services.cart import CartService


class _FakeBackendClient:
    def __init__(self, response: object) -> None:
        self.response = response
        self.calls: list[dict[str, object]] = []

    async def add_cart_item(self, *, token: str, json: dict[str, object]) -> object:
        self.calls.append({"token": token, "json": json})
        return self.response


def _cart_data() -> dict[str, object]:
    return {
        "id": "11111111-1111-1111-1111-111111111111",
        "status": "ACTIVE",
        "restaurantGroups": [
            {
                "restaurantId": "r1",
                "restaurantName": "Spice Hub",
                "items": [
                    {
                        "itemId": "22222222-2222-2222-2222-222222222222",
                        "dishId": "d1",
                        "dishName": "Paneer Tikka",
                        "quantity": 2,
                        "unitPrice": 120.0,
                        "subtotal": 240.0,
                    }
                ],
                "restaurantSubtotal": 240.0,
            }
        ],
        "subtotal": 240.0,
        "totalItems": 2,
        "totalRestaurants": 1,
    }


def test_add_to_cart_service_returns_typed_output() -> None:
    client = _FakeBackendClient(response={"success": True, "message": "ok", "data": _cart_data()})
    service = CartService()

    result = asyncio.run(
        service.add_to_cart(
            client=client,  # type: ignore[arg-type]
            token="token-1",
            request=AddToCartInput(dishId="d1", quantity=2),
        )
    )

    assert client.calls == [{"token": "token-1", "json": {"dishId": "d1", "quantity": 2}}]
    assert result.status == "ACTIVE"
    assert result.totalItems == 2
    assert result.restaurantGroups[0].items[0].dishId == "d1"
    assert "untrusted" in result.untrusted_catalog_notice.lower()


def test_add_to_cart_service_rejects_bad_envelope() -> None:
    client = _FakeBackendClient(response={"oops": True})
    service = CartService()

    with pytest.raises(BackendResponseError):
        asyncio.run(
            service.add_to_cart(
                client=client,  # type: ignore[arg-type]
                token="token-1",
                request=AddToCartInput(dishId="d1", quantity=1),
            )
        )


def test_add_to_cart_service_rejects_bad_data_shape() -> None:
    client = _FakeBackendClient(response={"success": True, "message": "ok", "data": []})
    service = CartService()

    with pytest.raises(TypeError):
        asyncio.run(
            service.add_to_cart(
                client=client,  # type: ignore[arg-type]
                token="token-1",
                request=AddToCartInput(dishId="d1", quantity=1),
            )
        )
