from __future__ import annotations

from uuid import UUID

import pytest
from pydantic import ValidationError

from mcp_server.schemas.orders import GetOrderDetailsInput, ListOrdersInput
from mcp_server.schemas.restaurants import GetRestaurantDetailsInput


def test_list_orders_input_defaults() -> None:
    model = ListOrdersInput()
    assert model.page == 0
    assert model.size == 20
    assert model.sort is None
    assert model.to_query_params() == {"page": 0, "size": 20}


def test_list_orders_input_accepts_pagination_and_sort() -> None:
    model = ListOrdersInput(page=2, size=10, sort="createdAt,desc")
    assert model.to_query_params() == {"page": 2, "size": 10, "sort": "createdAt,desc"}


def test_list_orders_input_normalizes_blank_sort() -> None:
    model = ListOrdersInput(sort="  ")
    assert model.sort is None
    assert "sort" not in model.to_query_params()


def test_list_orders_input_rejects_bad_size() -> None:
    with pytest.raises(ValidationError):
        ListOrdersInput(size=0)
    with pytest.raises(ValidationError):
        ListOrdersInput(size=51)


def test_list_orders_input_rejects_extra_fields() -> None:
    with pytest.raises(ValidationError):
        ListOrdersInput.model_validate({"page": 0, "userId": "x"})


def test_get_order_details_input_accepts_uuid() -> None:
    model = GetOrderDetailsInput(orderId=UUID("11111111-1111-1111-1111-111111111111"))
    assert str(model.orderId) == "11111111-1111-1111-1111-111111111111"


def test_get_order_details_input_rejects_bad_uuid() -> None:
    with pytest.raises(ValidationError):
        GetOrderDetailsInput(orderId="not-a-uuid")  # type: ignore[arg-type]


def test_get_order_details_input_rejects_extra_fields() -> None:
    with pytest.raises(ValidationError):
        GetOrderDetailsInput.model_validate(
            {"orderId": "11111111-1111-1111-1111-111111111111", "token": "x"}
        )


def test_get_restaurant_details_input_trims_id() -> None:
    model = GetRestaurantDetailsInput(restaurantId="  r1  ")
    assert model.restaurantId == "r1"


def test_get_restaurant_details_input_rejects_empty() -> None:
    with pytest.raises(ValidationError):
        GetRestaurantDetailsInput(restaurantId="   ")


def test_get_restaurant_details_input_rejects_extra_fields() -> None:
    with pytest.raises(ValidationError):
        GetRestaurantDetailsInput.model_validate({"restaurantId": "r1", "userId": "x"})
