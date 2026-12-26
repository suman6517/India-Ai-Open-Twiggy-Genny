---
name: authentication-session-security
description: Frontend authentication and session-security rules for Twiggy Genie.
---

# Authentication & Session Security

## Rules
- Genie session token is the only browser credential.
- Never expose/store Spring access or refresh tokens.
- Never log credentials or bearer tokens.
- Do not place secrets in URLs.

## State
- Initial implementation: in-memory auth state (Zustand/React state).
- Page refresh clears session (documented behavior) unless a safe restoration flow is explicitly added later.

## UX
- Validate inputs with Zod before submit.
- Disable submit while pending; prevent duplicate submits.
- On 401/expired session: clear auth state and route to sign-in with a clear message.

## Rendering safety
- Render markdown safely (no raw HTML injection).
- Treat backend/user content as untrusted display content.
