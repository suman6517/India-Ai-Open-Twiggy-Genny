# MCP Integration

## MCP server (verified)

- Remote app: `../MCP-SERVER` (separate process/service).
- Transport: FastMCP Streamable HTTP (`transport="http"`).
- Default endpoint: `http://127.0.0.1:8000/mcp` (`MCP_HOST/PORT/PATH`).
- Auth: incoming `Authorization: Bearer <JWT>` required by MCP middleware; token is request-scoped.
- Genie Agent must connect via MCP protocol; no Python imports from MCP-SERVER.

## Tool inventory (verified)

Mandatory: `search_restaurants`, `get_menu`, `add_to_cart`, `view_cart`, `preview_order`,
`place_order`, `track_order`, `cancel_order`.

Additional available: `get_restaurant_details`, `get_current_user`, `update_preferences`,
`list_addresses`, `create_address`, `update_address`, `set_default_address`,
`get_allergy_profile`, `update_allergy_profile`, `list_orders`, `get_order_details`.

Use runtime tool discovery when possible; schemas in code/docs are for reference and may evolve.

## Connection design

- `mcp/connection.py`: manages MCP client/session lifecycle and configured server URL/timeouts.
- `mcp/client.py`: thin wrapper for list_tools/call_tool with structured logging and safe errors.
- `mcp/tool_registry.py`: caches discovered tools and exposes LangChain-compatible tool adapters.
- No global mutable auth token. Each tool call receives/uses request-scoped bearer token.

## Auth propagation

```text
Client -> Genie Agent API (Authorization: Bearer <user JWT>)
  -> request auth dependency extracts token
  -> agent/tool call context includes token
  -> MCP client sends Authorization: Bearer <user JWT> to MCP server /mcp
  -> MCP server forwards to Spring Boot
```

Rules:
- Never log or persist tokens.
- Never pass token/userId as LLM tool arguments.
- On 401/403 from MCP tool result, return safe auth/permission error to user.

## Mutation safety

Do not auto-retry non-idempotent tool calls:
- `add_to_cart`, `preview_order`, `place_order`, `cancel_order`
- `update_preferences`, `update_allergy_profile`
- `create_address`, `update_address`, `set_default_address`

For ambiguous transport/timeouts on mutations, return unknown-outcome guidance and suggest read-back
(`view_cart`, `list_orders`, `get_order_details`, `track_order` as applicable).

## Error handling

- Normalize MCP ToolError/transport failures into safe internal errors.
- Preserve useful business conflicts (budget/allergen/closed/confirmation invalid) without exposing
  secrets or internal traces.
- Treat missing MCP server/config as startup/runtime error with clear operator message.

## Agent integration (Milestone D)

- `agent/graph.py` injects `MCPClient` (DI) and passes request auth via LangGraph runtime config (`configurable.auth_token`), not state.
- `agent/nodes/execute_tools.py` discovers tools when needed, validates tool name/required args against discovered schema, enforces mutation policy, executes via `MCPClient.call_tool`, and normalizes results.
- `mcp/tooling.py` converts discovered MCP tools to LangChain-compatible tool specs (name/description/input schema).
- Max tool iterations limited in routing/execute node to prevent loops.

## Open questions

- Whether MCP server is stateless in deployment (`MCP_STATELESS_HTTP`); client should support either.
- Whether to use official MCP Python SDK client directly, LangChain MCP adapters, or both (current: SDK + langchain-mcp-adapters session helper).
