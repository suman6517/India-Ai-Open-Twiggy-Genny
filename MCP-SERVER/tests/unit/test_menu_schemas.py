from __future__ import annotations

import pytest
from pydantic import ValidationError

from mcp_server.schemas.menu import GetMenuInput, GetMenuOutput


def test_get_menu_input_defaults() -> None:
    model = GetMenuInput(restaurantId="r1")

    assert model.restaurantId == "r1"
    assert model.page == 0
    assert model.size == 20
    assert model.sort is None
    assert model.to_query_params() == {"page": 0, "size": 20}


def test_get_menu_input_normalizes_and_builds_params() -> None:
    model = GetMenuInput(restaurantId="  r1  ", page=2, size=10, sort=" price,asc ")

    assert model.restaurantId == "r1"
    assert model.sort == "price,asc"
    assert model.to_query_params() == {"page": 2, "size": 10, "sort": "price,asc"}


def test_get_menu_input_rejects_unknown_fields() -> None:
    with pytest.raises(ValidationError):
        GetMenuInput(restaurantId="r1", unknown="x")  # type: ignore[call-arg]


@pytest.mark.parametrize(
    "restaurant_id",
    ["", "   ", "r/1", "r 1", "r*1", "../r1", "r1;", "restaurant-11"],
)
def test_get_menu_input_rejects_invalid_restaurant_id(restaurant_id: str) -> None:
    with pytest.raises(ValidationError):
        GetMenuInput(restaurantId=restaurant_id)


@pytest.mark.parametrize(
    "kwargs",
    [
        {"page": -1},
        {"size": 0},
        {"size": 51},
        {"sort": "x" * 101},
    ],
)
def test_get_menu_input_rejects_invalid_ranges(kwargs: dict[str, object]) -> None:
    payload: dict[str, object] = {"restaurantId": "r1"}
    payload.update(kwargs)
    with pytest.raises(ValidationError):
        GetMenuInput(**payload)  # type: ignore[arg-type]


def test_get_menu_output_preserves_dietary_classifications() -> None:
    output = GetMenuOutput.model_validate(
        {
            "restaurantId": "r1",
            "page": 0,
            "size": 20,
            "totalElements": 3,
            "totalPages": 1,
            "first": True,
            "last": True,
            "dishes": [
                {
                    "id": "d1",
                    "name": "Paneer",
                    "restaurantId": "r1",
                    "restaurantName": "Veg Place",
                    "vegType": "VEG",
                    "jainFriendly": True,
                    "spiceLevel": 1,
                    "price": 100.0,
                    "prepMinutes": 10,
                    "rating": 4.2,
                    "isAvailable": True,
                    "allergens": ["DAIRY"],
                    "allergensDeclared": True,
                },
                {
                    "id": "d2",
                    "name": "Chicken",
                    "restaurantId": "r1",
                    "restaurantName": "Mixed Place",
                    "vegType": "NONVEG",
                    "jainFriendly": False,
                    "spiceLevel": 2,
                    "price": 200.0,
                    "prepMinutes": 15,
                    "rating": 4.0,
                    "isAvailable": True,
                    "allergens": [],
                    "allergensDeclared": False,
                },
                {
                    "id": "d3",
                    "name": "Egg Curry",
                    "restaurantId": "r1",
                    "restaurantName": "Mixed Place",
                    "vegType": "EGG",
                    "jainFriendly": False,
                    "spiceLevel": 2,
                    "price": 150.0,
                    "prepMinutes": 12,
                    "rating": 4.1,
                    "isAvailable": False,
                    "allergens": ["EGG"],
                    "allergensDeclared": True,
                },
            ],
        }
    )

    assert [d.vegType for d in output.dishes] == ["VEG", "NONVEG", "EGG"]
    assert output.dishes[1].allergensDeclared is False
    assert output.dishes[1].allergens == []
    assert "undeclared" in output.allergen_notice.lower()
    assert "untrusted" in output.untrusted_catalog_notice.lower()


def test_get_menu_output_rejects_unknown_veg_type() -> None:
    with pytest.raises(ValidationError):
        GetMenuOutput.model_validate(
            {
                "restaurantId": "r1",
                "page": 0,
                "size": 20,
                "totalElements": 1,
                "totalPages": 1,
                "first": True,
                "last": True,
                "dishes": [
                    {
                        "id": "d1",
                        "name": "Mystery",
                        "restaurantId": "r1",
                        "restaurantName": "X",
                        "vegType": "VEGAN",
                        "jainFriendly": True,
                        "spiceLevel": 1,
                        "price": 100.0,
                        "prepMinutes": 10,
                        "rating": 4.2,
                        "isAvailable": True,
                        "allergens": [],
                        "allergensDeclared": False,
                    }
                ],
            }
        )
