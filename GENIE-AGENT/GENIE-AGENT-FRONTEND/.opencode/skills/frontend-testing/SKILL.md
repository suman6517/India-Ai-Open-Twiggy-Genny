---
name: frontend-testing
description: Frontend testing workflow for Twiggy Genie (Vitest, RTL, Playwright).
---

# Frontend Testing

## Tools
- Vitest + React Testing Library for unit/component/integration tests.
- Playwright for e2e/smoke flows.

## Priorities
- App shell renders and navigation works.
- Auth form validation (login/register/eval).
- Chat composer: typing, Enter send, Shift+Enter newline, disabled/send states.
- Conversation list/load/delete UI states.
- API error mapping and session-expiry handling.

## Rules
- Mock network calls; no real backend dependency in unit tests.
- Prefer user-facing queries (`getByRole`, `getByLabelText`).
- Keep tests deterministic.
- Run: `npm run lint`, `npm run typecheck`, `npm run test`, `npm run build`.
