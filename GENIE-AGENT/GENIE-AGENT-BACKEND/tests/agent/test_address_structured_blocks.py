from __future__ import annotations

from genie_agent.agent.structured_blocks import map_tool_results_to_structured_blocks


def test_list_addresses_maps_to_addresses_block() -> None:
    blocks = map_tool_results_to_structured_blocks(
        [
            {
                "name": "list_addresses",
                "is_error": False,
                "structured_content": {
                    "addresses": [
                        {
                            "id": "a1",
                            "label": "HOME",
                            "line1": "1 Main",
                            "line2": None,
                            "city": "Blr",
                            "state": "KA",
                            "postalCode": "560001",
                            "contactPhone": "999",
                            "isDefault": True,
                        },
                        {
                            "id": "a2",
                            "label": "WORK",
                            "line1": "2 Main",
                            "city": "Blr",
                            "isDefault": False,
                        },
                    ],
                    "totalAddresses": 2,
                },
            }
        ]
    )
    assert blocks[0]["type"] == "addresses"
    assert blocks[0]["addresses"][0]["id"] == "a1"
    assert blocks[0]["addresses"][0]["isDefault"] is True
    assert len(blocks[0]["addresses"]) == 2


def test_create_update_set_default_map_to_address_details() -> None:
    for tool in ["create_address", "update_address", "set_default_address"]:
        blocks = map_tool_results_to_structured_blocks(
            [
                {
                    "name": tool,
                    "is_error": False,
                    "structured_content": {
                        "address": {
                            "id": "a1",
                            "label": "HOME",
                            "line1": "1 Main",
                            "city": "Blr",
                            "isDefault": tool == "set_default_address",
                        }
                    },
                }
            ]
        )
        assert blocks[0]["type"] == "address_details"
        assert blocks[0]["address"]["id"] == "a1"


def test_delete_address_maps_to_minimal_details() -> None:
    blocks = map_tool_results_to_structured_blocks(
        [
            {
                "name": "delete_address",
                "is_error": False,
                "structured_content": {"addressId": "a1", "deleted": True},
            }
        ]
    )
    assert blocks == [{"type": "address_details", "address": {"id": "a1"}, "deleted": True}]


def test_failed_or_blocked_address_mutation_not_mapped() -> None:
    for r in [
        {
            "name": "create_address",
            "is_error": True,
            "structured_content": {"address": {"id": "a1", "line1": "x", "city": "y"}},
        },
        {
            "name": "update_address",
            "blocked": True,
            "structured_content": {"address": {"id": "a1", "line1": "x", "city": "y"}},
        },
    ]:
        assert map_tool_results_to_structured_blocks([r]) == []


def test_malformed_address_result_ignored() -> None:
    assert (
        map_tool_results_to_structured_blocks(
            [
                {
                    "name": "list_addresses",
                    "is_error": False,
                    "structured_content": {"addresses": [{"label": "HOME"}]},
                }
            ]
        )
        == []
    )
    assert (
        map_tool_results_to_structured_blocks(
            [{"name": "delete_address", "is_error": False, "structured_content": {"deleted": True}}]
        )
        == []
    )


def test_list_addresses_empty_list_emits_empty_addresses_block() -> None:
    blocks = map_tool_results_to_structured_blocks(
        [
            {
                "name": "list_addresses",
                "is_error": False,
                "structured_content": {"addresses": [], "totalAddresses": 0},
            }
        ]
    )
    assert blocks == [{"type": "addresses", "addresses": []}]


def test_list_addresses_empty_list_in_data_wrapper_emits_empty_block() -> None:
    blocks = map_tool_results_to_structured_blocks(
        [
            {
                "name": "list_addresses",
                "is_error": False,
                "structured_content": {"data": {"addresses": []}},
            }
        ]
    )
    assert blocks == [{"type": "addresses", "addresses": []}]


def test_list_addresses_error_does_not_emit_empty_addresses_block() -> None:
    blocks = map_tool_results_to_structured_blocks(
        [
            {
                "name": "list_addresses",
                "is_error": True,
                "structured_content": {"addresses": []},
            }
        ]
    )
    assert blocks == []


def test_multiple_tool_calls_preserve_address_and_preview() -> None:
    blocks = map_tool_results_to_structured_blocks(
        [
            {
                "name": "list_addresses",
                "is_error": False,
                "structured_content": {
                    "addresses": [{"id": "a1", "line1": "1", "city": "B", "isDefault": True}]
                },
            },
            {
                "name": "preview_order",
                "is_error": False,
                "structured_content": {
                    "confirmationId": "c1",
                    "addressId": "a1",
                    "grandTotal": 100,
                    "currency": "INR",
                    "restaurantGroups": [],
                },
            },
        ]
    )
    types = [b["type"] for b in blocks]
    assert "addresses" in types
    assert "checkout_preview" in types


def test_invalid_result_does_not_break_valid_ones() -> None:
    blocks = map_tool_results_to_structured_blocks(
        [
            {
                "name": "list_addresses",
                "is_error": False,
                "structured_content": {"addresses": "bad"},
            },
            {
                "name": "set_default_address",
                "is_error": False,
                "structured_content": {
                    "address": {"id": "a1", "line1": "1", "city": "B", "isDefault": True}
                },
            },
        ]
    )
    assert len(blocks) == 1
    assert blocks[0]["type"] == "address_details"
