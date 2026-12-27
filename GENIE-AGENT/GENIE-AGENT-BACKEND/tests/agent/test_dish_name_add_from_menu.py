import pytest
from genie_agent.agent.nodes.understand import _deterministic_fast_path, _propose_tool_calls


def test_add_dish_by_name_from_active_menu():
    slots = {
        "restaurant_id": "R083",
        "selected_restaurant_id": "R083",
        "restaurant_name": "Dragon Point 83",
        "menu_dishes": [
            {"id": "D2072", "name": "Veg Manchurian (Combo)", "price": 180},
            {"id": "D2053", "name": "Veg Manchurian", "price": 160},
        ],
    }
    out = _deterministic_fast_path("Veg Manchurian add it to my cart", slots)
    assert out is not None
    assert out["selected_tool_calls"][0]["name"] == "add_to_cart"
    # must resolve to a real menu dish ID (not fabricated)
    assert out["selected_tool_calls"][0]["arguments"]["dishId"] in {"D2072", "D2053"}


def test_add_to_cart_proposal_resolves_dish_name_from_menu():
    slots = {
        "dish_name": "Veg Hakka Noodles",
        "_user_message": "Veg Hakka Noodles",
        "menu_dishes": [
            {"id": "D2059", "name": "Veg Hakka Noodles", "price": 150},
            {"id": "D2065", "name": "Paneer Chilli", "price": 170},
        ],
        "quantity": 1,
    }
    calls, clar = _propose_tool_calls("add_to_cart", slots)
    assert clar is None
    assert calls[0]["name"] == "add_to_cart"
    assert calls[0]["arguments"]["dishId"] == "D2059"
    assert calls[0]["arguments"]["quantity"] == 1
