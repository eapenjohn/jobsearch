---
name: frontend-dev
description: Frontend development for the jobsearch app — UI components, pages, routing, state, API integration, forms, accessibility, and client-side tests. Use when building or changing anything the user sees or interacts with in the browser.
---

# Frontend development

## Before writing code
1. Read the existing frontend structure (framework, component folder, styling approach, API client) and match it. If no frontend exists yet, confirm the stack with the user before scaffolding.
2. If the change has visual impact, check the `design` skill for tokens and patterns first.

## Conventions
- **Components:** small, single-purpose, typed props. Separate presentational components from data-fetching containers/hooks.
- **Styling:** use the design tokens (colors, spacing, type scale) — no hard-coded hex values or magic pixel numbers.
- **API calls:** go through one shared API client; handle loading, empty, and error states for every request.
- **Forms:** client-side validation that mirrors backend rules; show field-level errors; disable submit while pending.
- **State:** keep server data in a fetching/cache layer; keep local UI state local. Avoid global state unless shared across routes.
- **Accessibility:** semantic HTML, labels on all inputs, keyboard navigable, visible focus, color contrast ≥ 4.5:1.
- **Responsive:** works from 360px phone width to desktop; no horizontal scroll.
- **Performance:** lazy-load routes, paginate or virtualize long job lists, debounce search inputs.

## Testing
- Component tests for logic and states (loading / empty / error / populated).
- End-to-end test for key flows: search jobs, save a job, update application status.
- Run lint, type-check, and tests before reporting done.

## Verify visually
After UI changes, use the `app-snapshot` skill to capture the affected pages and inspect them before reporting the work complete.
