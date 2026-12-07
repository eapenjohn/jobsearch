# jobsearch frontend

React 19, TypeScript in strict mode, and Vite 8. Uses React Router for routing.

## Prerequisites

- Node.js 22.22 or newer
- The backend running on `http://localhost:8080` for anything that calls `/api` (see `../backend/README.md`)

## Scripts

Run these from `frontend/`:

| Command                           | What it does                                             |
| --------------------------------- | -------------------------------------------------------- |
| `npm install`                     | install dependencies (exact versions are pinned)         |
| `npm run dev`                     | dev server on **http://localhost:5173**, with hot reload |
| `npm run build`                   | typecheck, then build a production bundle into `dist/`   |
| `npm run typecheck`               | `tsc` for the app and the config files                   |
| `npm run lint`                    | ESLint; any warning fails                                |
| `npm run format` / `format:check` | Prettier                                                 |
| `npm test`                        | Vitest and Testing Library (jsdom)                       |

## Backend proxy

In dev, Vite forwards every `/api/*` request to the backend, so the app calls relative URLs such as `fetch('/api/jobs')`. The backend defaults to `http://localhost:8080`. Override it with:

```bash
BACKEND_URL=http://localhost:9090 npm run dev
```

## Structure

```
src/
  main.tsx            entry point: router and global styles
  AppRoutes.tsx       route table: /, /applied, /sources, and a not-found page
  layout/AppShell     header, navigation, main content area
  pages/              one component per route; Page.tsx has the shared frame and empty state
  styles/tokens.css   design tokens (colors, status colors, type, spacing, radius, shadows), light and dark
  styles/global.css   base element styles
  test/setup.ts       Testing Library and jest-dom setup
```

Styling uses CSS Modules (`*.module.css`). Components use only the variables in `tokens.css`, never raw colors or pixel values. See `.claude/skills/design/SKILL.md`.
