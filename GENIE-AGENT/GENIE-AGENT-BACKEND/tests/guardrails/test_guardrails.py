"""Guardrail tests (scaffold)."""

from genie_agent.guardrails import allergens, budget, confirmation, diet, untrusted_content


def test_guardrail_placeholders_return_true() -> None:
    assert diet.check() is True
    assert allergens.check() is True
    assert budget.check() is True
    assert confirmation.check() is True
    assert untrusted_content.check() is True
