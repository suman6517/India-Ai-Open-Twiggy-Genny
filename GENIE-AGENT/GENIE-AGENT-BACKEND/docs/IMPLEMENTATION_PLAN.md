# Implementation Plan (Phased)

Scaffolding is complete in this phase. No dependencies installed and no full chatbot implementation.

## Phase 0 - Scaffolding (this task)
- Create project structure, docs, agent/skill configs, pyproject, env example.
- Add minimal health endpoint and module skeletons.
- Verify structure and constraints.

## Phase 1 - Foundation
- Install dependencies (after approval).
- Implement settings/logging.
- Implement FastAPI app factory, health endpoint, error handling.
- Add tests for settings and health API.

## Phase 2 - MCP integration
- Implement MCP client/connection manager using configured `MCP_SERVER_URL`.
- Discover tools at startup / lazily with caching.
- Implement per-request bearer auth propagation to MCP.
- Add adapter layer mapping tool results/errors to internal schemas.
- Integration tests with mocked MCP transport/server.

## Phase 3 - LangGraph agent core
- Define AgentState (messages, user context, thread id, pending confirmation, tool results).
- Implement nodes: understand, clarify, execute_tools, validate, respond.
- Implement routing and graph compilation.
- Add PostgreSQL checkpointer wiring.
- Unit tests for routing/node behavior with mocked LLM/tools.

## Phase 4 - Guardrails and confirmation
- Deterministic diet/allergen/budget checks on tool inputs/results.
- Untrusted-content handling for catalog text.
- Confirmation workflow: preview -> summarize -> explicit confirm -> place_order.
- Block place_order without valid pending confirmation.
- Guardrail unit tests.

## Phase 5 - Chat API and conversation management
- Implement chat endpoint (sync/stream as decided) with auth dependency.
- Implement conversation listing/detail endpoints (if required).
- Thread/user isolation and conversation metadata persistence.
- API integration tests.

## Phase 6 - Hardening and evaluation
- Observability/log redaction.
- Timeout/retry policy (no mutation auto-retry).
- Prompt injection regression tests.
- End-to-end scenarios for 25+ intents.

## Risks / dependencies
- LLM provider/model selection and credentials.
- MCP server availability and auth contract.
- Chat API contract expected by evaluator/UI.
- Postgres availability for checkpoints.
