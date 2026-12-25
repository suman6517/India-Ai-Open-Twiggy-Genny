from __future__ import annotations

from uuid import UUID

import pytest
from pydantic import ValidationError

from mcp_server.schemas.checkout import PlaceOrderInput


def test_place_order_input_accepts_valid_payload() -> None:
    model = PlaceOrderInput(
        addressId=UUID("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"),
        confirmationId=UUID("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"),
        confirm=True,
    )
    assert model.to_request_body() == {
        "addressId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
        "confirmationId": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
        "confirm": True,
    }


def test_place_order_input_requires_confirmation_id() -> None:
    with pytest.raises(ValidationError):
        PlaceOrderInput.model_validate(
            {
                "addressId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                "confirm": True,
            }
        )


def test_place_order_input_requires_confirm() -> None:
    with pytest.raises(ValidationError):
        PlaceOrderInput.model_validate(
            {
                "addressId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                "confirmationId": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
            }
        )


def test_place_order_input_rejects_extra_fields() -> None:
    with pytest.raises(ValidationError):
        PlaceOrderInput.model_validate(
            {
                "addressId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                "confirmationId": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
                "confirm": True,
                "userId": "u1",
            }
        )
