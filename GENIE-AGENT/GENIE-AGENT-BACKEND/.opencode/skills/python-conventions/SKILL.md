---
name: python-conventions
description: Python coding conventions for Genie Agent Backend.
---

# Python Conventions

## Style and typing
- Target Python 3.12; use strict type hints on public functions, methods, and dataclass/Pydantic fields.
- Follow PEP 8 naming: `snake_case` functions/vars, `PascalCase` classes, `UPPER_SNAKE_CASE` constants.
- Prefer small, single-purpose functions; keep modules cohesive.

## Async and I/O
- Use `async def` for FastAPI endpoints, MCP calls, LLM calls, and DB I/O.
- Never use blocking network/file calls inside async paths; use async clients or `asyncio.to_thread` only when unavoidable.
- Pass timeouts to external calls.

## Errors and logging
- Raise specific exceptions; map to safe API errors at boundary.
- Do not swallow exceptions (`except Exception: pass` is forbidden).
- Use structured logging with context (thread_id, tool_name, status) but redact tokens/secrets.

## Dependency injection
- Construct clients/services via app startup or FastAPI dependencies.
- Pass dependencies as arguments; avoid mutable module-level singletons for request/user state.

## Pydantic/models
- Use Pydantic v2 models for external input/output and settings.
- Prefer explicit field constraints and aliases only when needed by contracts.

## Testing hooks
- Keep pure logic separate from I/O for easy unit testing.
- Wrap external clients behind interfaces/protocol-like classes.
