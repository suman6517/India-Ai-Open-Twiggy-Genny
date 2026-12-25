---
name: springboot-api-integration
description: Verified integration with the Twiggy Genie Spring Boot REST API using HTTPX, JWT propagation and backend contract validation.
---

# Spring Boot API Integration Skill

## Source of truth
The existing Spring Boot backend is authoritative.

Read relevant files from docs/backend:

- API_CONTRACTS.md
- AUTHENTICATION.md
- BACKEND_CAPABILITIES.md
- BUSINESS_RULES.md
- ERROR_HANDLING.md

When documentation is incomplete, inspect actual backend controllers, DTOs, services, security configuration and exception handlers.

## HTTP client
- Use HTTPX AsyncClient.
- Configure the backend base URL.
- Configure connection and request timeouts.
- Reuse managed clients.
- Inject the client into services.
- Validate backend responses.

## Authentication
- Propagate the authenticated user's Bearer token per request.
- Use request-scoped authentication context.
- Never use a shared mutable token.
- Never expose JWTs to the LLM.
- Never bypass Spring Security.

## Contract mapping
For every endpoint record:

- HTTP method.
- Exact URL.
- Authentication requirements.
- Request fields and types.
- Response fields and types.
- Status codes.
- Error response structure.
- Whether the operation mutates data.

Do not assume DTO fields from endpoint names.

## Error handling
Handle:
- 400: invalid request.
- 401: missing or invalid authentication.
- 403: insufficient permission.
- 404: resource not found.
- 409: business conflict.
- 429: rate limit.
- 5xx: backend failure.
- Connection and timeout errors.

Preserve safe backend messages and distinguish business failures from infrastructure failures.

## Mutation safeguards
- Never automatically retry non-idempotent mutations.
- Do not assume an order was placed without backend confirmation.
- Use the existing checkout preview and confirmation contracts.
- Preserve confirmation IDs and expiration information.
- Never invent addresses or user preferences.

## Restrictions
- No direct PostgreSQL access.
- No fabricated endpoints.
- No operator/admin APIs as customer tools.
- No changes to Spring Boot without explicit approval.

## Completion criteria
Every integration is traceable to a verified backend contract and covered by appropriate tests.
