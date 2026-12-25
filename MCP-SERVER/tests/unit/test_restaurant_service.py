from __future__ import annotations

import asyncio

import pytest

from mcp_server.clients.errors import BackendResponseError
from mcp_server.schemas.restaurants import SearchRestaurantsInput
from mcp_server.services.restaurants import RestaurantService


class _FakeBackendClient:
    def __init__(self, response: object) -> None:
        self.response = response
        self.calls: list[dict[str, object]] = []

    async def get_restaurants(
        self, *, token: str, params: dict[str, object] | None = None
    ) -> object:
        self.calls.append({"token": token, "params": params})
        return self.response


def test_search_restaurants_service_returns_typed_output() -> None:
    client = _FakeBackendClient(
        response={
            "success": True,
            "message": "ok",
            "data": {
                "content": [
                    {
                        "id": "r1",
                        "name": "Spice Hub",
                        "city": "Bengaluru",
                        "cuisine": "Indian",
                        "rating": 4.5,
                        "priceBand": 2,
                        "isOpen": True,
                        "openHours": "10:00-22:00",
                        "openTime": "10:00:00",
                        "closeTime": "22:00:00",
                        "closesNextDay": False,
                    }
                ],
                "page": 0,
                "size": 20,
                "totalElements": 1,
                "totalPages": 1,
                "first": True,
                "last": True,
            },
        }
    )
    service = RestaurantService()
    request = SearchRestaurantsInput(city="Bengaluru", page=0, size=20)

    result = asyncio.run(
        service.search_restaurants(
            client=client,  # type: ignore[arg-type]
            token="token-1",
            request=request,
        )
    )

    assert client.calls == [
        {"token": "token-1", "params": {"page": 0, "size": 20, "city": "Bengaluru"}}
    ]
    assert result.totalElements == 1
    assert result.restaurants[0].name == "Spice Hub"
    assert "untrusted" in result.untrusted_catalog_notice.lower()


def test_search_restaurants_service_rejects_bad_envelope() -> None:
    client = _FakeBackendClient(response={"oops": True})
    service = RestaurantService()

    with pytest.raises(BackendResponseError):
        asyncio.run(
            service.search_restaurants(
                client=client,  # type: ignore[arg-type]
                token="token-1",
                request=SearchRestaurantsInput(),
            )
        )


def test_search_restaurants_service_rejects_bad_data_shape() -> None:
    client = _FakeBackendClient(response={"success": True, "message": "ok", "data": []})
    service = RestaurantService()

    with pytest.raises(TypeError):
        asyncio.run(
            service.search_restaurants(
                client=client,  # type: ignore[arg-type]
                token="token-1",
                request=SearchRestaurantsInput(),
            )
        )
