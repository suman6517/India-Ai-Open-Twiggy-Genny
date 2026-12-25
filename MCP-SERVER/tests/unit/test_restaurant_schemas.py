from __future__ import annotations

from decimal import Decimal

import pytest
from pydantic import ValidationError

from mcp_server.schemas.restaurants import SearchRestaurantsInput


def test_search_restaurants_input_defaults() -> None:
    model = SearchRestaurantsInput()

    assert model.page == 0
    assert model.size == 20
    assert model.name is None
    assert model.to_query_params() == {"page": 0, "size": 20}


def test_search_restaurants_input_normalizes_blank_strings() -> None:
    model = SearchRestaurantsInput(name="  ", city=" Bangalore ", cuisine="", sort=" rating,desc ")

    assert model.name is None
    assert model.city == "Bangalore"
    assert model.cuisine is None
    assert model.sort == "rating,desc"


def test_search_restaurants_input_builds_query_params() -> None:
    model = SearchRestaurantsInput(
        name="Biryani",
        city="Bengaluru",
        cuisine="Indian",
        minRating=Decimal("4.5"),
        priceBand=2,
        isOpen=True,
        veg=False,
        maxEtaMinutes=30,
        lat=Decimal("12.9716"),
        lng=Decimal("77.5946"),
        page=1,
        size=10,
        sort="rating,desc",
    )

    params = model.to_query_params()

    assert params["name"] == "Biryani"
    assert params["minRating"] == "4.5"
    assert params["lat"] == "12.9716"
    assert params["lng"] == "77.5946"
    assert params["isOpen"] is True
    assert params["veg"] is False
    assert params["page"] == 1
    assert params["size"] == 10


def test_search_restaurants_rejects_unknown_fields() -> None:
    with pytest.raises(ValidationError):
        SearchRestaurantsInput(city="Bengaluru", unknown="x")  # type: ignore[call-arg]


@pytest.mark.parametrize(
    ("kwargs", "message"),
    [
        ({"lat": Decimal("12.9")}, "lat and lng must be provided together"),
        ({"lng": Decimal("77.5")}, "lat and lng must be provided together"),
        ({"maxEtaMinutes": 20}, "maxEtaMinutes requires both lat and lng"),
        ({"maxEtaMinutes": 20, "lat": Decimal("12.9")}, "lat and lng must be provided together"),
    ],
)
def test_search_restaurants_location_rules(kwargs: dict[str, object], message: str) -> None:
    with pytest.raises(ValidationError, match=message):
        SearchRestaurantsInput(**kwargs)  # type: ignore[arg-type]


@pytest.mark.parametrize(
    "kwargs",
    [
        {"minRating": Decimal("-1")},
        {"minRating": Decimal("5.1")},
        {"priceBand": 0},
        {"priceBand": 5},
        {"page": -1},
        {"size": 0},
        {"size": 51},
        {"maxEtaMinutes": 0},
        {"maxEtaMinutes": 601},
        {"lat": Decimal("91")},
        {"lng": Decimal("181")},
    ],
)
def test_search_restaurants_rejects_invalid_ranges(kwargs: dict[str, object]) -> None:
    with pytest.raises(ValidationError):
        SearchRestaurantsInput(**kwargs)  # type: ignore[arg-type]
