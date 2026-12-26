"""Budget guardrails."""

from __future__ import annotations

from dataclasses import dataclass


@dataclass(slots=True)
class BudgetDecision:
    ok: bool
    requires_confirmation: bool
    reason: str | None = None


def evaluate_budget(
    *,
    total: float | None,
    budget_limit: float | None,
    confirmation_threshold: float = 2000.0,
) -> BudgetDecision:
    """Evaluate total against budget and confirmation threshold."""
    if total is None:
        return BudgetDecision(ok=False, requires_confirmation=False, reason="Total is unknown.")
    if total < 0:
        return BudgetDecision(ok=False, requires_confirmation=False, reason="Total is invalid.")
    if budget_limit is not None and total > budget_limit:
        return BudgetDecision(
            ok=False,
            requires_confirmation=False,
            reason=f"Total {total:.2f} exceeds your budget limit {budget_limit:.2f}.",
        )
    if total > confirmation_threshold:
        return BudgetDecision(
            ok=True,
            requires_confirmation=True,
            reason=(
                f"Total {total:.2f} exceeds INR {confirmation_threshold:.2f} and needs "
                "explicit confirmation."
            ),
        )
    return BudgetDecision(ok=True, requires_confirmation=False)
