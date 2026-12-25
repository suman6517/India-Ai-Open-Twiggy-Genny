---
name: python-conventions
description: Python 3.12 coding conventions, project structure, typing, async programming and quality standards for Twiggy Genie MCP.
---

# Python Conventions Skill

## Runtime and tooling
- Python 3.12.
- uv for dependency and environment management.
- Ruff for linting and formatting.
- mypy strict mode for static typing.
- pytest and pytest-asyncio for testing.

## Coding standards
- Follow PEP 8.
- Use descriptive names.
- Add type annotations to public functions.
- Avoid Any unless justified.
- Prefer small, focused functions.
- Use pathlib for filesystem operations.
- Use Pydantic for structured data validation.
- Use dataclasses when Pydantic validation is unnecessary.

## Async programming
- Use async/await for network I/O.
- Use HTTPX AsyncClient for HTTP communication.
- Avoid blocking operations inside async functions.
- Reuse properly managed HTTP clients.
- Define clear startup and shutdown lifecycle handling.
- Do not create unnecessary background tasks.

## Dependency injection
- Inject clients, settings and services.
- Avoid hidden dependencies.
- Avoid mutable module-level state.
- Never store user-specific authentication in shared objects.

## Error handling
- Catch specific exceptions.
- Preserve useful error context.
- Never silently swallow exceptions.
- Avoid exposing secrets in error messages.
- Use structured logging.

## Dependencies
- Use uv add for runtime dependencies.
- Use uv add --dev for development dependencies.
- Avoid unnecessary packages.
- Keep uv.lock committed.

## Quality checks

Run:

uv run ruff check .
uv run ruff format --check .
uv run mypy src/
uv run pytest

## Completion criteria
Readable, typed, maintainable code with passing quality checks.
