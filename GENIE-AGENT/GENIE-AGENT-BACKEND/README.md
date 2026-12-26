# Genie Agent Backend

AI chatbot backend for the Twiggy Genie food-ordering project. This service exposes a FastAPI
chat API, orchestrates conversations with LangGraph, and uses the remote Twiggy Genie MCP
server as the tool interface for commerce operations.

## Status

Scaffolding/architecture phase. The project structure, contracts, and guardrail design are
documented first; full implementation follows in phases after approval.

## Architecture

```text
Client (chat UI / evaluator)
  -> FastAPI (Genie Agent Backend)
     -> LangGraph agent (state + routing + tool orchestration)
        -> MCP client (Streamable HTTP)
           -> Twiggy Genie MCP Server
              -> Twiggy Genie Spring Boot backend
```

- Spring Boot owns commerce business rules and data.
- MCP server exposes verified backend capabilities as MCP tools.
- Genie Agent Backend handles conversation UX, agent reasoning, tool selection, and deterministic
  safety guardrails.

## Project Layout

See `docs/ARCHITECTURE.md` and `docs/PROJECT_CONTEXT.md`.

## Setup (not executed during scaffolding)

```bash
cp .env.example .env
# fill in local values
uv sync
uv run uvicorn genie_agent.main:app --reload --port 8001
```

## Quality Gates

```bash
uv run ruff check .
uv run ruff format --check .
uv run mypy src/
uv run pytest
```

## Documentation

- `docs/PROJECT_CONTEXT.md` - discovered integration context and contracts
- `docs/ARCHITECTURE.md` - system/component design
- `docs/IMPLEMENTATION_PLAN.md` - phased delivery plan
- `docs/MCP_INTEGRATION.md` - MCP connection/auth/tooling design
- `docs/AGENT_WORKFLOW.md` - LangGraph state machine and conversation flow
- `docs/SECURITY.md` - security controls
- `docs/CONVERSATION_MANAGEMENT.md` - state/threading/context strategy
- `docs/GUARDRAILS.md` - deterministic safety rules
