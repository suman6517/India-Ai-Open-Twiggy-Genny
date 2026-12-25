from __future__ import annotations

from uuid import UUID

import pytest
from pydantic import ValidationError

from mcp_server.schemas.orders import CancelOrderInput, TrackOrderInput


def test_track_order_input_accepts_uuid() -> None:
    model = TrackOrderInput(orderId=UUID("11111111-1111-1111-1111-111111111111"))
    assert str(model.orderId) == "11111111-1111-1111-1111-111111111111"


def test_track_order_input_rejects_bad_uuid() -> None:
    with pytest.raises(ValidationError):
        TrackOrderInput(orderId="not-a-uuid")  # type: ignore[arg-type]


def test_track_order_input_rejects_extra_fields() -> None:
    with pytest.raises(ValidationError):
        TrackOrderInput.model_validate(
            {"orderId": "11111111-1111-1111-1111-111111111111", "extra": "x"}
        )


def test_cancel_order_input_defaults_reason_to_none() -> None:
    model = CancelOrderInput(orderId=UUID("11111111-1111-1111-1111-111111111111"))
    assert model.reason is None
    assert model.to_request_body() == {}


def test_cancel_order_input_includes_reason() -> None:
    model = CancelOrderInput(
        orderId=UUID("11111111-1111-1111-1111-111111111111"),
        reason="Changed my mind",
    )
    assert model.to_request_body() == {"reason": "Changed my mind"}


def test_cancel_order_input_rejects_long_reason() -> None:
    with pytest.raises(ValidationError):
        CancelOrderInput(
            orderId=UUID("11111111-1111-1111-1111-111111111111"),
            reason="x" * 256,
        )
