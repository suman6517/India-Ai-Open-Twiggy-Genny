---
name: langgraph-agent-development
description: LangGraph state machine patterns for the Genie agent.
---

# LangGraph Agent Development

## State design
- Define typed state (TypedDict/Pydantic model) with messages, thread/user identifiers, slots, pending confirmation, tool results, and safety flags.
- Never store raw JWTs, passwords, or secrets in state/checkpoints.
- Use reducers/append rules for messages deliberately.

## Nodes
- `understand`: extract intent/slots from user message + history.
- `clarify`: ask one focused question when required info is missing.
- `execute_tools`: call MCP tools through adapter; record structured results.
- `validate`: deterministic guardrails before risky actions/responses.
- `respond`: compose grounded user response from validated results.

## Routing
- Use conditional edges based on explicit state flags (needs_clarification, needs_tool, needs_confirmation, blocked, done).
- Keep routing functions pure and testable.

## Tool execution
- Bind tools with schemas; validate args before call.
- Do not auto-retry non-idempotent mutations.
- On ambiguous mutation failure, route to safe clarification/read-back.

## Checkpointing / multi-turn
- Compile graph with PostgreSQL checkpointer.
- Use stable thread_id per conversation; enforce user ownership.
- Resume state for follow-ups ("add second one", "make it 2").

## Human confirmation
- Require preview_order before place_order.
- Store pending confirmation (confirmationId/addressId/cart snapshot reference) in state.
- Place order only on explicit user confirmation; then clear pending confirmation.
