from __future__ import annotations

import pytest
from pydantic import ValidationError

from mcp_server.schemas.allergies import (
    AllergyProfileOutput,
    GetAllergyProfileInput,
    UpdateAllergyProfileInput,
)


def test_get_allergy_profile_input_accepts_empty() -> None:
    GetAllergyProfileInput()


def test_get_allergy_profile_input_rejects_unknown_field() -> None:
    with pytest.raises(ValidationError):
        GetAllergyProfileInput(userId="x")  # type: ignore[call-arg]


def test_update_allergy_profile_normalizes_and_validates() -> None:
    req = UpdateAllergyProfileInput(confirmUpdate=True, allergens=[" peanut ", "dairy"])
    assert req.allergens == ["PEANUT", "DAIRY"]
    assert req.confirmUpdate is True


def test_update_allergy_profile_accepts_empty_list() -> None:
    req = UpdateAllergyProfileInput(confirmUpdate=True, allergens=[])
    assert req.allergens == []


def test_update_allergy_profile_rejects_invalid_enum() -> None:
    with pytest.raises(ValidationError, match="Unsupported allergen"):
        UpdateAllergyProfileInput(confirmUpdate=True, allergens=["PEANUT", "LATEX"])


def test_update_allergy_profile_rejects_duplicates() -> None:
    with pytest.raises(ValidationError, match="Duplicate allergen"):
        UpdateAllergyProfileInput(confirmUpdate=True, allergens=["PEANUT", "peanut"])


def test_update_allergy_profile_rejects_null_element() -> None:
    with pytest.raises(ValidationError, match="must not be null"):
        UpdateAllergyProfileInput(confirmUpdate=True, allergens=["PEANUT", None])  # type: ignore[list-item]


def test_update_allergy_profile_rejects_null_list() -> None:
    with pytest.raises(ValidationError):
        UpdateAllergyProfileInput(confirmUpdate=True, allergens=None)  # type: ignore[arg-type]


def test_update_allergy_profile_rejects_missing_confirm() -> None:
    with pytest.raises(ValidationError):
        UpdateAllergyProfileInput(allergens=["PEANUT"])  # type: ignore[call-arg]


def test_update_allergy_profile_rejects_unknown_field() -> None:
    with pytest.raises(ValidationError):
        UpdateAllergyProfileInput(confirmUpdate=True, allergens=["PEANUT"], userId="x")  # type: ignore[call-arg]


def test_allergy_profile_output_ignores_extra_fields() -> None:
    out = AllergyProfileOutput.model_validate(
        {"allergens": ["DAIRY"], "token": "secret", "userId": "u1"}
    )
    dumped = out.model_dump()
    assert dumped["allergens"] == ["DAIRY"]
    assert "token" not in dumped
    assert "userId" not in dumped
