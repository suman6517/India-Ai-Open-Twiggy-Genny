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
- **Milestone A (done):** AgentState/messages reducer, confirmation/slot schemas, chat/conversation API schemas (no JWT in state).
- **Milestone B (done):** configurable OpenAI LLM integration (`init_chat_model`), structured intent/entity extraction schema, LLM factory/service (DI), safe provider error mapping, prompt separated from logic.
- **Milestone C (done):** LangGraph `StateGraph` with `understand -> (clarify|validate) -> validate -> respond -> END`; structured intent extraction, deterministic clarify/validate, grounded response generation, LLM failure handling, no MCP execution/mutations.
- **Milestone D (done):** runtime MCP tool discovery (19 tools), MCP->LangChain tool spec conversion, intent-driven tool selection, `execute_tools` node via existing `MCPClient` (request-scoped JWT from runtime config), schema/allowlist validation, mutation policy blocking (`place_order/cancel_order/update_preferences/update_allergy_profile/address` mutations blocked in D), no mutation auto-retry, max tool-iteration limit, tool error handling.
- **Milestone E (done):** deterministic guardrail modules (diet/allergens/budget/confirmation/untrusted_content), preflight checks before add_to_cart/preview/place/cancel, confirmation state machine (preview->awaiting explicit confirmation->placed; invalidated/expired/rejected), ambiguous confirmation rejection, cart-change invalidation, budget threshold check, policy allows guarded place/cancel while keeping profile/address/allergy updates blocked.
- **Milestone F+:** persistence/checkpointer, chat/conversation endpoints, SSE/tool activity, fuller end-to-end guardrail coverage.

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
