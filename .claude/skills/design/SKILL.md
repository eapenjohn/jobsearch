---
name: design
description: UI/UX design for the jobsearch app — design system tokens, layout, visual style, user flows, wireframes, and design reviews. Use when planning a new screen or flow, defining or changing visual style, or reviewing a UI for usability and consistency.
---

# Design

## Principles
- **Clarity over decoration:** a job seeker scans many listings — prioritize title, company, location, salary, status, and date.
- **Consistency:** reuse existing components and tokens before inventing new ones.
- **Progressive disclosure:** list views stay compact; details live in a detail panel or page.
- **Every state is designed:** loading, empty (with a helpful next action), error, and populated.

## Design tokens
Define tokens in one place (e.g. `src/styles/tokens.css` or the theme config) and keep this section in sync:

| Token group | Guidance |
|---|---|
| Color | One primary, one neutral scale, semantic colors (success, warning, danger, info). Status colors for applications: saved, applied, interviewing, offer, rejected. Support light and dark mode. |
| Typography | One font family, a type scale of ~6 steps, line-height 1.4–1.6 for body. |
| Spacing | 4px base scale (4, 8, 12, 16, 24, 32, 48). |
| Radius / shadow | 2–3 radius values, 2–3 elevation levels. |

## Workflow for a new screen or flow
1. State the user goal and the main task in one sentence.
2. Sketch the flow (steps and decision points) and a low-fidelity layout — ASCII or a quick HTML mock is fine.
3. List the components needed and mark which already exist.
4. Specify all states and responsive behavior (phone / tablet / desktop).
5. Hand off to `frontend-dev` with the tokens and components to use.

## Design review checklist
- [ ] Visual hierarchy: the most important information is the most prominent
- [ ] Uses tokens only; spacing is on-scale
- [ ] Contrast ≥ 4.5:1 for text; focus states visible
- [ ] Empty, loading, and error states present
- [ ] Works at 360px width
- [ ] Copy is short, specific, and consistent in tone

Use the `app-snapshot` skill to capture the current UI when reviewing it.
