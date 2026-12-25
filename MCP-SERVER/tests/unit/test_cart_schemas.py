from __future__ import annotations

import pytest
from pydantic import ValidationError

from mcp_server.schemas.cart import AddToCartInput


def test_add_to_cart_input_accepts_valid_payload() -> None:
    model = AddToCartInput(dishId="d1", quantity=2)

    assert model.dishId == "d1"
    assert model.quantity == 2
    assert model.to_request_body() == {"dishId": "d1", "quantity": 2}


def test_add_to_cart_input_trims_dish_id() -> None:
    model = AddToCartInput(dishId="  d1  ", quantity=1)

    assert model.dishId == "d1"


@pytest.mark.parametrize("dish_id", ["", "   ", "a" * 11, "bad space", "bad/slash"])
def test_add_to_cart_input_rejects_invalid_dish_id(dish_id: str) -> None:
    with pytest.raises(ValidationError):
        AddToCartInput(dishId=dish_id, quantity=1)


@pytest.mark.parametrize("quantity", [0, -1, 1000, "2", "two", None, 1.5, True, False])
def test_add_to_cart_input_rejects_invalid_quantity(quantity: object) -> None:
    with pytest.raises(ValidationError):
        AddToCartInput(dishId="d1", quantity=quantity)  # type: ignore[arg-type]


def test_add_to_cart_input_rejects_extra_fields() -> None:
    with pytest.raises(ValidationError):
        AddToCartInput.model_validate({"dishId": "d1", "quantity": 1, "userId": "u1"})
