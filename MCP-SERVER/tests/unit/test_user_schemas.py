from __future__ import annotations

import pytest
from pydantic import ValidationError

from mcp_server.schemas.users import CurrentUserOutput, UpdatePreferencesInput


def test_update_preferences_accepts_valid_input() -> None:
    req = UpdatePreferencesInput(
        confirmUpdate=True, dietType="veg", city="  Bengaluru ", budgetLimit=100
    )
    assert req.dietType == "VEG"
    assert req.city == "Bengaluru"
    assert req.budgetLimit == 100


def test_update_preferences_maps_eggetarian_alias() -> None:
    req = UpdatePreferencesInput(confirmUpdate=True, dietType="Eggetarian")
    assert req.dietType == "EGG"


def test_update_preferences_rejects_unknown_diet() -> None:
    with pytest.raises(ValidationError):
        UpdatePreferencesInput(confirmUpdate=True, dietType="KETO")


def test_update_preferences_rejects_missing_confirm() -> None:
    with pytest.raises(ValidationError):
        UpdatePreferencesInput(dietType="VEG")  # type: ignore[call-arg]


def test_update_preferences_rejects_unknown_field() -> None:
    with pytest.raises(ValidationError):
        UpdatePreferencesInput(confirmUpdate=True, userId="x")  # type: ignore[call-arg]


def test_update_preferences_rejects_negative_budget() -> None:
    with pytest.raises(ValidationError):
        UpdatePreferencesInput(confirmUpdate=True, budgetLimit=-1)


def test_current_user_output_ignores_extra_fields() -> None:
    out = CurrentUserOutput.model_validate(
        {
            "id": "11111111-1111-1111-1111-111111111111",
            "email": "u@example.com",
            "displayName": "U",
            "phone": None,
            "dietType": "VEG",
            "city": "BLR",
            "budgetLimit": 10,
            "confirmationThreshold": 20,
            "passwordHash": "secret",
            "role": "ADMIN",
        }
    )
    dumped = out.model_dump()
    assert "passwordHash" not in dumped
    assert "role" not in dumped
