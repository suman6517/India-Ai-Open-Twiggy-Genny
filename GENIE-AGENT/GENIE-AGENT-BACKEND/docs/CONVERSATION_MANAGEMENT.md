# Conversation Management

## Requirements

- Support multi-turn conversations and follow-up references.
- Maintain context across requests per conversation thread.
- Isolate conversations by authenticated user.
- Handle clarification, cart modifications, and confirmation state.

## Threading model

- Each chat request includes/relates to a `conversation_id` (thread id).
- LangGraph checkpointer uses thread id for state persistence.
- Conversation metadata (owner user, created/updated timestamps, title) stored in app DB.

## State persistence

- Use PostgreSQL-backed LangGraph checkpointer.
- Persist only needed state: messages, extracted slots, selected entities, pending confirmation.
- Do not persist raw JWTs/secrets.

## Context strategy

- Keep recent message window (configurable) plus structured slots.
- Store resolved entities from tool results (restaurant IDs, dish IDs, cart item IDs, address IDs)
  so follow-ups like "second one" or "make it 2" can be resolved.
- Summarize/trim old messages when context grows.

## Clarification behavior

Ask for clarification when:
- restaurant/dish reference is ambiguous
- address is missing for preview/place
- quantity/item to modify is unclear
- user asks to place order but confirmation is missing

## Confirmation state

- Pending confirmation is tied to user + conversation + cart/address/confirmationId.
- Clear or invalidate pending confirmation when cart changes, preview expires, or order completes.
- Accept only explicit confirmation intent.

## Isolation rules

- A user can only read/write their own conversations.
- Thread IDs must not be guessable or accepted across users without ownership check.
