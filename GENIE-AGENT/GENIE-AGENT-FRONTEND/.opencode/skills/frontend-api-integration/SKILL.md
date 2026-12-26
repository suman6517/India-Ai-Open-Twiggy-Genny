---
name: frontend-api-integration
description: Typed Genie backend API integration patterns for the frontend.
---

# Frontend API Integration

## Source of truth
- Verify contracts in `../GENIE-AGENT-BACKEND/src/genie_agent/api/routes` and schemas before coding.
- Do not guess fields or endpoints.

## Client
- Use centralized `fetch` wrapper in `src/lib/api/client.ts`.
- Relative URLs in local dev (`/api/...`) so Vite proxy handles CORS.
- Optional `VITE_GENIE_API_BASE_URL` for deployed environments.

## Auth
- Send `Authorization: Bearer <GENIE_SESSION_TOKEN>` for protected endpoints.
- Never handle Spring tokens.

## Errors
- Backend error shape: `{ error: { code, message, details? } }`.
- Map 401 to session-expired flow; show friendly messages for 404/422/500/network.

## Data flow
- API modules in `src/lib/api/`.
- TanStack Query for server state.
- UI components consume typed hooks; no ad-hoc fetches in pages/components.
