"""Allergen guardrails."""

from __future__ import annotations

from typing import Any

SUPPORTED_ALLERGENS = {"DAIRY", "GLUTEN", "SOY", "PEANUT", "TREE_NUT", "EGG", "SHELLFISH"}


def normalize_allergen(value: str) -> str:
    return value.strip().upper().replace("-", "_").replace(" ", "_")


def normalize_allergens(values: list[str] | None) -> set[str]:
    if not values:
        return set()
    return {
        normalize_allergen(v) for v in values if v and normalize_allergen(v) in SUPPORTED_ALLERGENS
    }


def _dish_declared(dish: dict[str, Any]) -> bool | None:
    declared = dish.get("allergensDeclared")
    if declared is None:
        declared = dish.get("allergens_declared")
    if isinstance(declared, bool):
        return declared
    return None


def _dish_allergens(dish: dict[str, Any]) -> set[str]:
    raw = dish.get("allergens") or []
    if not isinstance(raw, list):
        raw = []
    return {normalize_allergen(str(a)) for a in raw if str(a).strip() and normalize_allergen(str(a)) in SUPPORTED_ALLERGENS}


def classify_dish_for_allergies(
    user_allergens: list[str] | None,
    dish: dict[str, Any],
    *,
    profile_known: bool,
) -> dict[str, Any]:
    """Deterministic allergy classification for one dish.

    Statuses:
    - ALLOWED: allergens declared and no declared conflict with known profile.
    - BLOCKED_DECLARED_CONFLICT: declared allergens conflict with known profile.
    - BLOCKED_UNDECLARED: allergen info undeclared/unknown; cannot be treated as safe.
    - UNKNOWN_PROFILE: user allergy profile is not known; cannot make a safety claim.

    Jain/veg/diet fields are intentionally ignored.
    """
    if not profile_known:
        return {
            "status": "UNKNOWN_PROFILE",
            "reason": "Your allergy profile is not known, so this dish cannot be confirmed safe for your account.",
            "conflicts": [],
        }

    user = normalize_allergens(user_allergens)
    declared = _dish_declared(dish)
    if declared is False or declared is None:
        # Missing/undeclared allergen info is unsafe for personalized safety claims.
        return {
            "status": "BLOCKED_UNDECLARED",
            "reason": "Allergen information is undeclared/unknown; cannot confirm safety for your account allergies.",
            "conflicts": [],
        }

    dish_allergens = _dish_allergens(dish)
    conflicts = sorted(user.intersection(dish_allergens))
    if conflicts:
        return {
            "status": "BLOCKED_DECLARED_CONFLICT",
            "reason": "Contains declared allergens that conflict with your account allergy profile: " + ", ".join(conflicts) + ".",
            "conflicts": conflicts,
        }

    return {
        "status": "ALLOWED",
        "reason": "Declared allergens do not conflict with your account allergy profile.",
        "conflicts": [],
    }


def check_dish_allergens(
    user_allergens: list[str] | None,
    dish: dict[str, Any],
) -> tuple[bool, str | None]:
    """Return (safe, reason). Unknown/undeclared allergen info is unsafe."""
    user = normalize_allergens(user_allergens)
    if not user:
        # No known user allergens. Still do not claim safety when undeclared.
        declared = _dish_declared(dish)
        if declared is False:
            return False, "Dish allergen information is undeclared; cannot confirm safety."
        return True, None

    declared = _dish_declared(dish)
    if declared is False or declared is None:
        return (
            False,
            "Dish allergen information is undeclared; cannot confirm it is safe "
            "for your allergies.",
        )

    dish_allergens = _dish_allergens(dish)
    conflicts = sorted(user.intersection(dish_allergens))
    if conflicts:
        return (
            False,
            "Dish contains declared allergens that conflict with your profile: "
            f"{', '.join(conflicts)}.",
        )

    # declared true but no known conflicts
    return True, None
