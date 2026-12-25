---
name: testing
description: Testing standards for Python MCP tools, HTTPX integration, MCP protocol behavior, security and regression coverage.
---

# Testing Skill

## Testing stack
- pytest.
- pytest-asyncio.
- pytest-cov.
- HTTPX mock transports or controlled test servers.

## Test organization
- tests/unit/: isolated component tests.
- tests/integration/: backend integration and MCP protocol tests.

Use fixtures for shared setup and teardown.

## Unit tests
Test:
- Pydantic validation.
- Service orchestration.
- Tool input and output.
- Error translation.
- Authentication context handling.
- Dietary and allergen constraints.
- Budget validation.
- Confirmation safeguards.

Mock external HTTP calls.

## Integration tests
Test:
- HTTPX request construction.
- Headers and JWT propagation.
- Backend response parsing.
- Backend 4xx and 5xx errors.
- Connection failures and timeouts.
- Cross-user isolation.
- MCP tool registration and invocation.
- Streamable HTTP protocol behavior.

## Mutation tests
Test:
- Cart add/update/remove behavior.
- Checkout preview.
- Explicit order confirmation.
- Expired or invalid confirmation.
- No automatic retry of non-idempotent mutations.
- Duplicate action safeguards.

## Security tests
Test:
- Missing and invalid authentication.
- Cross-user data access.
- Operator endpoint restrictions.
- JWT leakage prevention.
- Untrusted catalog content.
- Dietary and allergen constraint preservation.
- Missing user confirmation.

## Test quality
- Tests must be deterministic.
- Avoid real production credentials.
- Avoid modifying production data.
- Use isolated test fixtures.
- Never weaken assertions to hide failures.
- Do not claim tests passed without execution.

## Quality gates

uv run ruff check .
uv run ruff format --check .
uv run mypy src/
uv run pytest
uv run pytest --cov=mcp_server --cov-report=term-missing

## Completion criteria
Report test counts, failures, skipped tests, coverage and remaining gaps.
