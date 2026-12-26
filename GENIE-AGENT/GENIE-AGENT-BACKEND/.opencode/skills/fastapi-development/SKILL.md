---
name: fastapi-development
description: FastAPI patterns for Genie Agent Backend.
---

# FastAPI Development

## App structure
- Create app via factory (`create_app`) in `main.py`/app module pattern as needed.
- Register routers under `api/routes/`; keep route handlers thin.
- Use `api/dependencies.py` for auth/context/service dependencies.

## Request/response contracts
- Use Pydantic request/response models; do not return ORM/internal objects directly.
- Set explicit `response_model`, status codes, and tags.
- Validate path/query/body inputs with type hints and Field constraints.

## Auth
- Extract bearer token from `Authorization` header via dependency.
- Return 401 for missing/invalid auth; 403 for forbidden ownership access.
- Never accept user identity from request body when token identity is available.

## Errors
- Use `HTTPException` or centralized exception handlers for consistent error envelopes.
- Do not leak stack traces, secrets, or upstream internal details.

## Streaming (when needed)
- Use `StreamingResponse`/SSE only with a clear event schema.
- Handle client disconnects and timeouts; emit safe terminal events.

## Health and ops
- Keep `/health` lightweight and unauthenticated unless policy requires otherwise.
- Add readiness checks only for owned dependencies and with timeouts.
