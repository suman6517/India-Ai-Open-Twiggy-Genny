# Twiggy Genie Frontend

## Project overview
This is the React frontend for Twiggy Genie, an AI food-ordering concierge. It provides a modern chat interface where users can sign in, start conversations, and interact with the Genie Agent Backend.

The frontend is a standalone application and communicates only with the Genie FastAPI backend.

## Architecture boundaries (strict)
- Frontend -> Genie FastAPI Backend (`/api/*`, `/health`) only.
- Never call Spring Boot, MCP server, or PostgreSQL directly from the browser.
- Never implement business rules owned by backend (diet/allergen/budget/confirmation/order safety).
- Never add a browser-side AI agent or tool-calling logic.
- Do not fabricate API contracts, restaurant data, prices, ratings, allergen safety, or order status.

## Tech stack
- React 19 + TypeScript (strict)
- Vite
- Tailwind CSS 4
- shadcn/ui + Radix primitives
- React Router
- TanStack Query
- Zustand
- React Hook Form + Zod
- React Markdown + remark-gfm
- Framer Motion (restrained)
- Vitest + React Testing Library
- Playwright

## Folder conventions
- `src/app/` - app bootstrap, providers, router.
- `src/pages/` - route-level pages.
- `src/components/layout/` - app shell/sidebar/navigation.
- `src/components/chat/` - chat UI (messages, composer, empty state).
- `src/components/auth/` - auth forms and auth UI.
- `src/components/food/` - reusable food-domain UI (cards/summaries) rendered only from real data.
- `src/components/ui/` - shadcn/ui primitives.
- `src/features/` - feature logic (auth, chat/conversations).
- `src/lib/api/` - centralized fetch client and endpoint modules.
- `src/lib/types/` - TypeScript API/domain types.
- `src/stores/` - Zustand stores (in-memory UI/auth state).
- `src/hooks/` - shared hooks.
- `src/test/` - test setup/utilities.
- `e2e/` - Playwright tests.

## Component conventions
- Use functional components and named exports.
- Keep components small and focused; extract reusable UI.
- Keep API calls out of presentational components; use feature hooks/services.
- Use Tailwind utility classes and design tokens; avoid one-off inline styles.
- Use `cn()` for class composition.
- Prefer accessible semantic elements (`button`, `form`, `label`, `nav`, `main`).

## TypeScript rules
- Strict mode is required; do not weaken tsconfig.
- No `any` unless unavoidable and documented.
- Type API request/response shapes from verified backend contracts.
- Use discriminated/explicit types for async UI states where useful.

## API integration rules
- Use the centralized fetch client in `src/lib/api/client.ts`.
- Use relative paths (`/api/...`, `/health`) in local dev so Vite proxy avoids CORS.
- `VITE_GENIE_API_BASE_URL` may override base URL for deployed environments.
- Send Genie session token as `Authorization: Bearer <token>` only when required.
- Handle 401 by clearing local auth state and routing to sign-in (once auth flow exists).
- Do not log tokens, credentials, or sensitive payloads.

## Authentication and security
- Store auth state in memory for the initial implementation (page refresh clears session).
- Never store Spring Boot access/refresh tokens.
- Never persist secrets in localStorage/sessionStorage/chat history.
- Render user/assistant content safely (React Markdown; no unsafe HTML).
- Show clear session-expired and network-error states.

## UI/UX standards
- Visual direction: warm off-white, charcoal text, coral accent, premium food-concierge feel.
- Keep layouts clean, spacious, and responsive.
- No microphone/voice UI until chat workflow is stable (voice is postponed).
- No fake data, fake images, or decorative data cards without real backend support.

## Testing and quality
- Add tests with behavior changes.
- Run before completing work:
  - `npm run lint`
  - `npm run typecheck`
  - `npm run test`
  - `npm run build`
- Report actual command results.

## Working rules
- Inspect backend contracts before integrating endpoints.
- Keep changes focused and consistent with existing patterns.
- Do not commit/push/deploy unless explicitly asked.
