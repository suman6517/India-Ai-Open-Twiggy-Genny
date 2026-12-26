---
name: conversation-management
description: Multi-turn conversation and context management patterns.
---

# Conversation Management

## Threading and isolation
- Use `conversation_id` as LangGraph thread id.
- Map conversation to authenticated user; reject cross-user access.
- Never accept user_id from LLM/tool output as authority.

## History
- Persist messages/state via PostgreSQL checkpointer.
- Keep a bounded recent window; retain structured slots for key entities.
- Store resolved references (restaurantId, dishId, cart itemId, addressId, orderId).

## Context handling
- Carry forward filters/constraints from prior turns (city, veg, budget, cuisine).
- Resolve pronouns/ordinals ("second one", "that") against stored result lists.
- Ask clarifying question when reference is ambiguous.

## Cart/order flows
- For cart modifications, identify target item before calling mutation.
- After cart-changing tool calls, refresh cart view when needed.
- Invalidate pending confirmation when cart/address changes.

## UX
- Be explicit about assumptions and next required input.
- Summarize tool-backed facts; do not guess missing data.
