# Architecture

## Goal

Provide a production-quality chat backend that turns natural-language food-ordering requests into
safe, verified MCP tool actions while maintaining multi-turn conversation context.

## High-level components

```text
FastAPI API layer
  -> Chat/Conversation services
     -> LangGraph agent
        -> Guardrails (deterministic)
        -> MCP tool adapter/client
           -> Remote MCP Server (Streamable HTTP)
              -> Spring Boot backend
```

## Layer responsibilities

### `api/`
- HTTP contract (chat, conversations, health).
- Auth dependency extracts request bearer token (user JWT) for downstream MCP propagation.
- Request/response validation via Pydantic schemas.
- No business logic and no direct MCP/LLM calls beyond service invocation.

### `services/`
- Application use-cases: handle chat turn, manage conversation metadata, confirmation lifecycle.
- Owns transaction boundary for app-owned persistence (conversation metadata/checkpoints as needed).
- Passes authenticated user context and thread/conversation IDs to agent.

### `agent/`
- LangGraph state model and graph definition.
- Nodes: understand, clarify, execute_tools, validate, respond.
- Routing decides when to clarify, call tools, validate, ask confirmation, or answer.
- LLM is used for intent extraction/response composition; it does not own safety decisions.

### `mcp/`
- MCP connection manager (remote Streamable HTTP endpoint).
- Tool discovery and schema-aware invocation.
- Per-request auth propagation (Authorization bearer from incoming request).
- Safe error normalization and timeout handling.

### `guardrails/`
- Deterministic checks: diet/allergen/budget/confirmation/untrusted-content handling.
- Uses structured tool results and known policies; blocks/annotates unsafe actions.

### `schemas/`
- API schemas and internal typed models (chat messages, tool decisions, confirmations).

### `config/`
- Pydantic settings loaded from env; no hardcoded secrets/provider.

## Key design decisions

- **No direct Spring Boot commerce calls** for MCP-covered capabilities; use MCP server.
- **No MCP-SERVER module imports**; protocol boundary only.
- **Per-request auth**: incoming bearer token is propagated to MCP; never stored globally.
- **Deterministic safety**: LLM cannot bypass guardrails or place orders.
- **PostgreSQL checkpointing** for LangGraph state (conversation continuity / resumability).
- **Provider-agnostic LLM config** via LangChain model factory.

## Data boundaries

- Spring Boot DB: commerce source of truth (not accessed by this service).
- Genie Agent DB (Postgres): conversation/checkpoint state owned by this service.
- No duplication of cart/order/pricing/allergen business logic.
