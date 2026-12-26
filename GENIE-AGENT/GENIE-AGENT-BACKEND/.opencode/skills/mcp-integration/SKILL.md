---
name: mcp-integration
description: Remote MCP client integration patterns for Genie Agent Backend.
---

# MCP Integration

## Connection
- Configure MCP server URL from settings (`MCP_SERVER_URL`, default local `/mcp`).
- Use Streamable HTTP MCP client/session; support startup health/check and graceful close.
- Keep connection lifecycle owned by app/service, not route handlers.

## Tool discovery
- Discover tools at startup or lazily; cache tool metadata/schemas.
- Prefer discovered schemas over hand-written assumptions.
- Fail safely with clear error when required tools are missing.

## Auth propagation
- Extract bearer token from incoming API request context.
- Pass `Authorization: Bearer <token>` per MCP call; never as tool argument.
- Never store tokens globally or log them.

## Invocation
- Validate tool args against schema before invocation.
- Normalize ToolError/transport errors to safe internal errors.
- Preserve useful business conflict messages (allergen/budget/confirmation/closed).

## Timeouts and retries
- Set connect/read timeouts.
- Retry only idempotent reads when safe (or none by default); never retry non-idempotent mutations.
- On mutation timeout/unknown outcome, instruct read-back flow.

## Testing
- Mock MCP transport/client; assert auth header propagation and no-retry behavior.
