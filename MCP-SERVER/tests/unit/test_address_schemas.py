from __future__ import annotations

import pytest
from pydantic import ValidationError

from mcp_server.schemas.addresses import (
    CreateAddressInput,
    SetDefaultAddressInput,
    UpdateAddressInput,
)


def test_create_address_accepts_valid_input() -> None:
    req = CreateAddressInput(
        line1=" 12 Main St ", city="Bengaluru", label="home", postalCode="560001"
    )
    assert req.line1 == "12 Main St"
    assert req.label == "HOME"
    assert req.isDefault is False


def test_create_address_rejects_missing_required() -> None:
    with pytest.raises(ValidationError):
        CreateAddressInput(city="Bengaluru")  # type: ignore[call-arg]


def test_create_address_rejects_bad_postal_code() -> None:
    with pytest.raises(ValidationError):
        CreateAddressInput(line1="x", city="BLR", postalCode="12")


def test_create_address_rejects_partial_coordinates() -> None:
    with pytest.raises(ValidationError):
        CreateAddressInput(line1="x", city="BLR", lat=12.9)


def test_update_address_requires_uuid() -> None:
    with pytest.raises(ValidationError):
        UpdateAddressInput(addressId="not-a-uuid", line1="x", city="BLR")  # type: ignore[arg-type]


def test_set_default_requires_uuid() -> None:
    with pytest.raises(ValidationError):
        SetDefaultAddressInput(addressId="bad")  # type: ignore[arg-type]


def test_create_address_rejects_unknown_field() -> None:
    with pytest.raises(ValidationError):
        CreateAddressInput(line1="x", city="BLR", userId="u")  # type: ignore[call-arg]
