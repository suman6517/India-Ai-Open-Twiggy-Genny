from __future__ import annotations

from uuid import UUID

import pytest
from pydantic import ValidationError

from mcp_server.schemas.checkout import PreviewOrderInput, PreviewOrderOutput


def test_preview_order_input_accepts_valid_uuid() -> None:
    model = PreviewOrderInput(addressId=UUID("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"))

    assert model.addressId == UUID("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")
    assert model.to_request_body() == {"addressId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"}


@pytest.mark.parametrize("value", ["", "not-a-uuid", 123, None])
def test_preview_order_input_rejects_invalid_address_id(value: object) -> None:
    with pytest.raises(ValidationError):
        PreviewOrderInput(addressId=value)  # type: ignore[arg-type]


def test_preview_order_input_rejects_extra_fields() -> None:
    with pytest.raises(ValidationError):
        PreviewOrderInput.model_validate(
            {
                "addressId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                "confirm": True,
            }
        )


def test_preview_order_output_preserves_confirmation_and_pricing_fields() -> None:
    payload = {
        "cartId": "11111111-1111-1111-1111-111111111111",
        "cartVersion": 3,
        "addressId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
        "restaurantGroups": [
            {
                "restaurantId": "r1",
                "restaurantName": "Spice Hub",
                "items": [
                    {
                        "dishId": "d1",
                        "dishName": "Paneer Tikka",
                        "quantity": 2,
                        "unitPrice": 120.0,
                        "lineTotal": 240.0,
                    }
                ],
                "itemTotal": 240.0,
                "deliveryFee": 30.0,
                "taxes": 12.0,
                "grandTotal": 282.0,
            }
        ],
        "itemTotal": 240.0,
        "deliveryFee": 30.0,
        "taxes": 12.0,
        "grandTotal": 282.0,
        "currency": "INR",
        "confirmationRequired": True,
        "confirmationId": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
        "confirmationExpiresAt": "2026-03-13T10:15:30Z",
    }

    model = PreviewOrderOutput.model_validate(payload)

    assert model.cartId == UUID("11111111-1111-1111-1111-111111111111")
    assert model.cartVersion == 3
    assert model.addressId == UUID("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa")
    assert model.confirmationRequired is True
    assert model.confirmationId == UUID("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb")
    assert model.confirmationExpiresAt.isoformat().startswith("2026-03-13T10:15:30")
    assert model.currency == "INR"
    assert model.grandTotal == 282.0
    assert model.restaurantGroups[0].items[0].lineTotal == 240.0
    assert "does not place an order" in model.preview_notice.lower()


def test_preview_order_output_preserves_confirmation_not_required() -> None:
    payload = {
        "cartId": "11111111-1111-1111-1111-111111111111",
        "cartVersion": 0,
        "addressId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
        "restaurantGroups": [],
        "itemTotal": 0,
        "deliveryFee": 0,
        "taxes": 0,
        "grandTotal": 0,
        "currency": "INR",
        "confirmationRequired": False,
        "confirmationId": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
        "confirmationExpiresAt": "2026-03-13T10:15:30Z",
    }

    model = PreviewOrderOutput.model_validate(payload)
    assert model.confirmationRequired is False
