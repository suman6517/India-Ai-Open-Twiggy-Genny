---
name: tailwind-shadcn-components
description: Tailwind CSS 4 and shadcn/ui component patterns for Twiggy Genie.
---

# Tailwind + shadcn/ui

## Tailwind 4
- Use CSS-first config in `src/index.css` (`@import "tailwindcss"`, `@theme` tokens).
- Prefer design tokens/CSS variables over arbitrary colors.
- Keep spacing/layout responsive with Tailwind utilities.

## shadcn/ui
- Components live in `src/components/ui/`.
- Use Radix primitives only where needed.
- Keep variants in `class-variance-authority` where appropriate.
- Use `cn()` for class merging.

## Component rules
- Preserve accessibility from Radix/shadcn defaults.
- Ensure focus-visible rings and keyboard behavior.
- Keep styles consistent with brand tokens (warm neutrals + coral accent).
- Avoid oversized shadows/gradients; prefer soft, subtle depth.
