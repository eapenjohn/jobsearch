---
name: backend-dev
description: Backend development for the jobsearch app — APIs, data models, persistence, business logic, auth, background jobs, and server-side tests. Use when adding or changing endpoints, database schema, services, or server configuration.
---

# Backend development

## Before writing code
1. Read the existing backend layout (entry point, routing, models, config) and follow its conventions. If no backend exists yet, confirm the stack with the user before scaffolding.
2. Identify the contract: request/response shape, status codes, errors, and who calls it (frontend, cron, third party).

## Conventions
- **Layering:** routes/controllers → services (business logic) → data access. Keep handlers thin.
- **Validation:** validate every external input at the boundary; return `400` with a field-level error body.
- **Errors:** one consistent error shape, e.g. `{ "error": { "code": "...", "message": "..." } }`. Never leak stack traces or secrets.
- **Config & secrets:** read from environment variables; document new ones in `.env.example`. Never commit `.env`.
- **Database:** every schema change goes through a migration. Add indexes for fields used in filters (e.g. job status, company, date applied).
- **Auth:** check authorization per resource — a user can only read/modify their own job applications, notes, and contacts.
- **External job sources / scraping:** respect rate limits and terms of service; isolate each source behind an adapter so it can be mocked.
- **Logging:** structured logs with request IDs; no personal data in logs.

## Testing
- Unit test services; integration test endpoints against a test database.
- Cover the happy path, validation failures, auth failures, and not-found.
- Run the full test suite and linter before reporting the work as done, and report real results.

## Done checklist
- [ ] Endpoint/contract documented (README or OpenAPI)
- [ ] Migration added and reversible
- [ ] Tests added and passing
- [ ] New env vars in `.env.example`
