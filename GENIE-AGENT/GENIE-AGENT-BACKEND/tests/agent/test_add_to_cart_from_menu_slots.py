import pytest
from genie_agent.agent.nodes.execute_tools import _find_dish


def test_find_dish_uses_persisted_menu_dishes_slots():
    state = {
        "tool_results": [],  # new turn, tool results reset
        "slots": {
            "menu_dishes": [
                {"id": "D2072", "name": "Veg Manchurian (Combo)", "restaurantId": "R083", "available": True, "vegType": "VEG", "allergens": [], "allergensDeclared": True},
            ]
        },
    }
    dish = _find_dish(state, "D2072")
    assert dish is not None
    assert dish["id"] == "D2072"
    assert dish["name"] == "Veg Manchurian (Combo)"
