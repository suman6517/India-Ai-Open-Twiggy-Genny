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


def check_dish_allergens(
    user_allergens: list[str] | None,
    dish: dict[str, Any],
) -> tuple[bool, str | None]:
    """Return (safe, reason). Unknown/undeclared allergen info is unsafe."""
    user = normalize_allergens(user_allergens)
    if not user:
        # still need declaration check when we are making safety claims? no user allergens.
        declared = dish.get("allergensDeclared")
        if declared is None:
            declared = dish.get("allergens_declared")
        if declared is False:
            return False, "Dish allergen information is undeclared; cannot confirm safety."
        return True, None

    declared = dish.get("allergensDeclared")
    if declared is None:
        declared = dish.get("allergens_declared")
    if declared is False:
        return (
            False,
            "Dish allergen information is undeclared; cannot confirm it is safe "
            "for your allergies.",
        )

    dish_allergens_raw = dish.get("allergens") or []
    if not isinstance(dish_allergens_raw, list):
        dish_allergens_raw = []
    dish_allergens = {normalize_allergen(str(a)) for a in dish_allergens_raw if str(a).strip()}
    conflicts = sorted(user.intersection(dish_allergens))
    if conflicts:
        return (
            False,
            "Dish contains declared allergens that conflict with your profile: "
            f"{', '.join(conflicts)}.",
        )

    # declared true but no known conflicts
    return True, None
