---
name: testing
description: Testing conventions for Genie Agent Backend.
---

# Testing

## Structure
- `tests/unit/`: pure logic, schemas, settings, guardrails.
- `tests/integration/`: FastAPI routes with mocked dependencies.
- `tests/agent/`: graph routing/node behavior with mocked LLM and MCP tools.
- `tests/guardrails/`: safety/confirmation/prompt-injection cases.

## Conventions
- Use pytest + pytest-asyncio; keep tests deterministic.
- Name tests by behavior (`test_place_order_requires_explicit_confirmation`).
- Use fixtures for settings, fake auth context, fake MCP client, fake LLM.

## Mocking
- Mock external MCP/LLM/HTTP calls; no real network in unit tests.
- Assert no token leakage in tool args/logged payloads.
- Assert non-idempotent mutations are not retried.

## Coverage priorities
- Auth/user isolation.
- Dietary/allergen/budget enforcement.
- Confirmation flow and pending-confirmation invalidation.
- Prompt-injection/tool-output untrusted-data handling.
- Multi-turn context (follow-up references, cart modification).

## Commands
- `uv run pytest -q` (targeted) then full suite.
- Report actual results.
