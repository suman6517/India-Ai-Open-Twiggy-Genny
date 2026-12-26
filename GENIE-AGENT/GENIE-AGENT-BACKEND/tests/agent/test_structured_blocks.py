"""Tests for MCP tool result -> structured block mapping."""

from __future__ import annotations

from genie_agent.agent.structured_blocks import map_tool_results_to_structured_blocks


def test_maps_all_supported_block_types() -> None:
    results = [
        {
            "name": "search_restaurants",
            "structured_content": {"restaurants": [{"id": "R1", "name": "A", "city": "Bengaluru"}]},
        },
        {
            "name": "get_restaurant_details",
            "structured_content": {"restaurant": {"id": "R1", "name": "A", "cuisine": "Indian"}},
        },
        {
            "name": "get_menu",
            "structured_content": {
                "restaurantId": "R1",
                "dishes": [{"id": "D1", "name": "Paneer", "restaurantName": "A", "price": 200}],
            },
        },
        {
            "name": "view_cart",
            "structured_content": {
                "id": "C1",
                "restaurantGroups": [
                    {
                        "restaurantId": "R1",
                        "restaurantName": "A",
                        "items": [{"dishId": "D1", "dishName": "Paneer", "quantity": 1}],
                    }
                ],
            },
        },
        {
            "name": "preview_order",
            "structured_content": {
                "confirmationId": "CONF1",
                "cartId": "C1",
                "addressId": "ADDR1",
                "grandTotal": 220,
                "restaurantGroups": [
                    {
                        "restaurantId": "R1",
                        "restaurantName": "A",
                        "items": [
                            {"dishId": "D1", "dishName": "Paneer", "quantity": 1, "lineTotal": 200}
                        ],
                    }
                ],
            },
        },
        {
            "name": "place_order",
            "structured_content": {"orderId": "O1", "status": "CONFIRMED", "total": 220},
        },
        {
            "name": "track_order",
            "structured_content": {
                "orderId": "O1",
                "status": "DELIVERED",
                "statusHistory": [{"toStatus": "DELIVERED"}],
            },
        },
    ]
    blocks = map_tool_results_to_structured_blocks(results)
    types = [b["type"] for b in blocks]
    assert types == [
        "restaurants",
        "restaurant_details",
        "menu",
        "cart",
        "checkout_preview",
        "order_summary",
        "order_tracking",
    ]


def test_ignores_failed_mutations_and_malformed_results() -> None:
    results = [
        {
            "name": "place_order",
            "is_error": True,
            "structured_content": {"orderId": "O1", "status": "CONFIRMED"},
        },
        {
            "name": "preview_order",
            "blocked": True,
            "structured_content": {"confirmationId": "X", "restaurantGroups": []},
        },
        {
            "name": "search_restaurants",
            "structured_content": {"restaurants": [{"name": "missing id"}]},
        },
        {"name": "get_menu", "structured_content": {"dishes": "not-a-list"}},
        {"name": "unknown_tool", "structured_content": {"foo": "bar"}},
    ]
    assert map_tool_results_to_structured_blocks(results) == []


def test_preserves_restaurant_and_menu_across_later_tool_calls() -> None:
    results = [
        {
            "name": "search_restaurants",
            "structured_content": {"restaurants": [{"id": "R1", "name": "A"}]},
        },
        {"name": "get_menu", "structured_content": {"dishes": [{"id": "D1", "name": "Paneer"}]}},
        {"name": "view_cart", "structured_content": {"id": "C1", "restaurantGroups": []}},
    ]
    blocks = map_tool_results_to_structured_blocks(results)
    types = [b["type"] for b in blocks]
    assert "restaurants" in types
    assert "menu" in types
    assert "cart" in types


def test_failed_add_to_cart_does_not_emit_cart() -> None:
    results = [
        {
            "name": "add_to_cart",
            "is_error": True,
            "structured_content": {"id": "C1", "restaurantGroups": []},
        }
    ]
    assert map_tool_results_to_structured_blocks(results) == []
