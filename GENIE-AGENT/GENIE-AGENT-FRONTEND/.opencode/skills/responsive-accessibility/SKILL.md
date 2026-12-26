---
name: responsive-accessibility
description: Responsive layout and accessibility standards for Twiggy Genie frontend.
---

# Responsive & Accessibility

## Responsive
- Desktop: persistent sidebar, centered chat content (comfortable max width).
- Mobile: collapsible sidebar/drawer, full-width chat, sticky composer, touch-friendly targets.
- Avoid horizontal overflow; test at small widths.

## Accessibility
- Semantic landmarks: header/nav/main/form.
- Labels for inputs and icon-only buttons (`aria-label`).
- Visible keyboard focus.
- Logical tab order and Escape/Enter behavior where appropriate.
- Color contrast must remain readable on warm palette.

## Content states
- Provide empty/loading/error states with clear text.
- Do not rely on color alone for meaning.
