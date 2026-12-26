"""Diet guardrails."""

from __future__ import annotations

from typing import Any


def normalize_diet(value: str | None) -> str | None:
    if not value:
        return None
    v = value.strip().upper().replace("-", "_").replace(" ", "_")
    if v in {"VEG", "VEGETARIAN"}:
        return "VEG"
    if v in {"NONVEG", "NON_VEG", "NON_VEGETARIAN"}:
        return "NONVEG"
    if v in {"EGG", "EGGETARIAN"}:
        return "EGG"
    if v == "JAIN":
        return "JAIN"
    return v


def is_dish_allowed(diet: str | None, dish: dict[str, Any]) -> tuple[bool, str | None]:
    """Check dish against customer diet. Returns (allowed, reason)."""
    pref = normalize_diet(diet)
    if not pref:
        return True, None
    veg_type = normalize_diet(str(dish.get("vegType") or dish.get("veg_type") or ""))
    jain = dish.get("jainFriendly")
    if jain is None:
        jain = dish.get("jain_friendly")

    if pref == "VEG":
        if veg_type in {"NONVEG", "EGG"}:
            return False, "Dish is not vegetarian."
        if veg_type == "":
            return False, "Dish dietary type is unknown; cannot confirm it is vegetarian."
    elif pref == "EGG":
        if veg_type == "NONVEG":
            return False, "Dish is non-vegetarian."
        if veg_type == "":
            return False, "Dish dietary type is unknown; cannot confirm it fits egg preference."
    elif pref == "JAIN":
        if veg_type in {"NONVEG", "EGG"}:
            return False, "Dish is not Jain-compatible."
        if jain is False:
            return False, "Dish is not marked Jain-friendly."
        if jain is None or veg_type == "":
            return False, "Dish Jain/dietary information is incomplete; cannot confirm safety."
    # NONVEG has no restriction
    return True, None
