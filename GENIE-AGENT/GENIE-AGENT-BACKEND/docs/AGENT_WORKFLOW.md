# Agent Workflow (LangGraph)

## Objective

Handle multi-turn food-ordering conversations safely by combining LLM reasoning with deterministic
MCP tool calls and guardrails.

## State (planned)

`AgentState` should include:
- `messages`: conversation messages (user/assistant/tool context as appropriate)
- `user_id` / auth context reference (not raw token in prompts/state logs)
- `thread_id` / conversation id
- `intent` / extracted slots (city, cuisine, budget, dietary constraints, restaurant/item refs)
- `pending_action` (e.g. awaiting confirmation)
- `pending_confirmation` (confirmationId, addressId, cart summary hash/snapshot metadata)
- `tool_results` / working context
- `error` / safety flags

State must not contain raw JWTs or secrets.

## Nodes

### `understand`
- Interpret latest user message with conversation history.
- Extract intent and slots (search menu, cart action, checkout, tracking, etc.).
- Detect unsafe or unsupported requests.

### `clarify`
- Ask focused questions when required information is missing/ambiguous
  (e.g., which restaurant, which address, quantity, which order).

### `execute_tools`
- Select and call MCP tools via tool adapter.
- Pass request-scoped auth context.
- Capture structured tool results.

### `validate`
- Apply deterministic guardrails on proposed action and tool results.
- For checkout: ensure preview was shown and explicit confirmation exists before place_order.
- For allergen uncertainty: block unsafe recommendation.

### `respond`
- Produce user-facing response grounded in tool results.
- Summarize options/prices/totals from backend data only.
- For preview, clearly ask for explicit confirmation.

## Routing (conceptual)

```text
START -> understand
understand -> clarify (missing info / ambiguous)
understand -> execute_tools (tool action needed)
understand -> respond (answer directly / refusal / safe info)
clarify -> respond
execute_tools -> validate
validate -> clarify (needs user choice/confirmation)
validate -> execute_tools (safe follow-up tool step)
validate -> respond
respond -> END
```

## Human-in-the-loop confirmation

1. User asks to place order.
2. Agent ensures cart/address context is known; calls `preview_order`.
3. Agent presents preview (items, totals, confirmationRequired, confirmationId/expiry context as needed).
4. Agent asks for explicit confirmation (clear yes/confirm).
5. On explicit confirmation, agent validates pending confirmation matches current request.
6. Agent calls `place_order` with `addressId`, `confirmationId`, `confirm=true`.
7. Agent reports backend result; on ambiguity, does not auto-retry.

## Multi-turn examples

- "show veg biryani in Bangalore" -> search restaurants/dishes; remember filters.
- "add the second one" -> resolve from prior results in state.
- "make it 2" -> update cart item using remembered cart context.
- "place order" -> preview first, then confirmation.
