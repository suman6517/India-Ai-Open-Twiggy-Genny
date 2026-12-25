from __future__ import annotations

import asyncio

import pytest

from mcp_server.clients.errors import BackendResponseError
from mcp_server.schemas.menu import GetMenuInput
from mcp_server.services.menu import MenuService


class _FakeBackendClient:
    def __init__(self, response: object) -> None:
        self.response = response
        self.calls: list[dict[str, object]] = []

    async def get_restaurant_dishes(
        self,
        *,
        restaurant_id: str,
        token: str,
        params: dict[str, object] | None = None,
    ) -> object:
        self.calls.append({"restaurant_id": restaurant_id, "token": token, "params": params})
        return self.response


def _dish(*, dish_id: str, name: str, veg_type: str, allergens_declared: bool) -> dict[str, object]:
    allergens: list[str]
    if veg_type == "EGG":
        allergens = ["EGG"]
    elif allergens_declared:
        allergens = ["DAIRY"]
    else:
        allergens = []
    return {
        "id": dish_id,
        "name": name,
        "restaurantId": "r1",
        "restaurantName": "Mixed Kitchen",
        "vegType": veg_type,
        "jainFriendly": veg_type == "VEG",
        "spiceLevel": 2,
        "price": 120.0,
        "prepMinutes": 10,
        "rating": 4.1,
        "isAvailable": True,
        "allergens": allergens,
        "allergensDeclared": allergens_declared,
    }


def test_get_menu_service_returns_typed_output_and_preserves_diet_types() -> None:
    client = _FakeBackendClient(
        response={
            "success": True,
            "message": "Dishes retrieved successfully",
            "data": {
                "content": [
                    _dish(
                        dish_id="d1",
                        name="Paneer",
                        veg_type="VEG",
                        allergens_declared=True,
                    ),
                    _dish(
                        dish_id="d2",
                        name="Chicken",
                        veg_type="NONVEG",
                        allergens_declared=False,
                    ),
                    _dish(
                        dish_id="d3",
                        name="Egg",
                        veg_type="EGG",
                        allergens_declared=True,
                    ),
                ],
                "page": 0,
                "size": 20,
                "totalElements": 3,
                "totalPages": 1,
                "first": True,
                "last": True,
            },
        }
    )
    service = MenuService()
    request = GetMenuInput(restaurantId="r1", page=0, size=20)

    result = asyncio.run(
        service.get_menu(
            client=client,  # type: ignore[arg-type]
            token="token-1",
            request=request,
        )
    )

    assert client.calls == [
        {
            "restaurant_id": "r1",
            "token": "token-1",
            "params": {"page": 0, "size": 20},
        }
    ]
    assert result.restaurantId == "r1"
    assert [d.vegType for d in result.dishes] == ["VEG", "NONVEG", "EGG"]
    assert result.dishes[1].allergensDeclared is False
    assert result.dishes[1].allergens == []
    assert "undeclared" in result.allergen_notice.lower()


def test_get_menu_service_handles_empty_menu() -> None:
    client = _FakeBackendClient(
        response={
            "success": True,
            "message": "Dishes retrieved successfully",
            "data": {
                "content": [],
                "page": 0,
                "size": 20,
                "totalElements": 0,
                "totalPages": 0,
                "first": True,
                "last": True,
            },
        }
    )
    service = MenuService()

    result = asyncio.run(
        service.get_menu(
            client=client,  # type: ignore[arg-type]
            token="token-1",
            request=GetMenuInput(restaurantId="r-empty"),
        )
    )

    assert result.dishes == []
    assert result.totalElements == 0


def test_get_menu_service_rejects_bad_envelope() -> None:
    client = _FakeBackendClient(response={"oops": True})
    service = MenuService()

    with pytest.raises(BackendResponseError):
        asyncio.run(
            service.get_menu(
                client=client,  # type: ignore[arg-type]
                token="token-1",
                request=GetMenuInput(restaurantId="r1"),
            )
        )


def test_get_menu_service_rejects_bad_data_shape() -> None:
    client = _FakeBackendClient(response={"success": True, "message": "ok", "data": []})
    service = MenuService()

    with pytest.raises(TypeError):
        asyncio.run(
            service.get_menu(
                client=client,  # type: ignore[arg-type]
                token="token-1",
                request=GetMenuInput(restaurantId="r1"),
            )
        )
