---
name: react-typescript-conventions
description: React 19 + TypeScript conventions for Twiggy Genie frontend.
---

# React + TypeScript Conventions

## Components
- Use functional components and named exports.
- Keep props typed explicitly; avoid `React.FC`.
- Prefer composition over large prop surfaces.
- Co-locate feature-specific components; keep shared primitives in `components/ui`.

## State
- Local UI state: `useState`/`useReducer`.
- Server state: TanStack Query.
- Small global UI/auth state: Zustand (in-memory only for auth).
- Avoid duplicating server state in Zustand.

## TypeScript
- Strict mode on; no `any`.
- Model API contracts with explicit interfaces/types.
- Use `import type` for type-only imports (`verbatimModuleSyntax` enabled).
- Prefer narrow unions for status/role fields.

## Patterns
- Forms: React Hook Form + Zod schema + inferred types.
- Routing: React Router route objects.
- Side effects: keep in hooks/services, not render paths.
- Errors: map API errors to user-friendly messages.
