# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Personal job tracker. It discovers job openings from pluggable sources, stores them in a local H2 database, filters them by how recently they were found ("last 1, 5 or 10 minutes"), and tracks the jobs you've applied to. The plan lives in GitHub issues and in `docs/github-issues.md`; design decisions live in `docs/adr/`. The root `README.md` has the full settings reference.

## Commands

### Backend (Kotlin, Spring Boot 4, Maven multi-module, in `backend/`)
- **JDK 17** is required. On this Windows machine, prefix Maven with `JAVA_HOME="/c/Program Files/Java/jdk-17"`.
- Use the wrapper (`./mvnw`, or `mvnw.cmd`); there's no global Maven.
- Full build and tests: `cd backend && ./mvnw clean verify`
- **A single test class:**

  ```
  ./mvnw -pl app -am test -Dtest=RestApiTest -Dsurefire.failIfNoSpecifiedTests=false
  ```

  For a single method, use `-Dtest='RestApiTest#source CRUD'`.
- **Always include `-am`**, or run `./mvnw install -DskipTests` first. Without it, `-pl app` compiles against stale module jars in `~/.m2` and fails with misleading errors.
- **Also stale:** without `clean`, `target/` can keep classes from another branch, for example a `WebConfig` that needs springdoc. If you hit odd `NoClassDefFoundError`s after switching branches, rebuild with `clean`.

### Frontend (React 19, TypeScript, Vite 8, in `frontend/`)
- All checks: `npm run lint && npm run typecheck && npm test && npm run build`. Lint runs with `--max-warnings=0`, and `format:check` runs Prettier.
- A single test file: `npx vitest run src/pages/OpeningsPage.test.tsx`. By name: `npx vitest run -t "rolls the applied toggle back"`.

### Running the whole app
Use the `run-app` skill: `node .claude/skills/run-app/run.mjs start|check|status|logs|seed|clear-demo|restart|stop`.
- **`start`** builds, runs the backend jar in the `dev` profile on :8080 from `backend/app` (so the database is `backend/app/data/`), and runs Vite on :5173.
- **`check`** is the end-to-end smoke test, and it seeds a demo `FAKE` source. Use `check --no-seed` to keep the database clean.
- **`clear-demo`** deletes demo data through the dev-only `DELETE /api/dev/demo-data`, which backs the database up first.
- **Stopping:** use the `stop-app` skill. On Windows, a running backend locks `backend/app/target/*.jar`, so stop the app before `./mvnw clean`.
- **URLs:** Swagger is at `/swagger-ui.html`. The H2 console (`dev` only) is at `/h2-console`, with JDBC `jdbc:h2:file:./data/jobsearch;AUTO_SERVER=TRUE` and user `sa`.

## Architecture

### Backend modules
Dependencies only point downward:

```
app → controller → service → repository
                        └──→ dto
```

| Module | Holds |
|---|---|
| `dto` | API types. A maven-enforcer rule **bans Spring, JPA and the Servlet API** in compile and runtime scope. |
| `repository` | Entities, Spring Data repositories, **Flyway migrations** (`repository/src/main/resources/db/migration`) |
| `service` | Business logic, entity ↔ DTO mappers (`service/mapping/Mappers.kt`), source adapters, the poller |
| `controller` | REST controllers. They use DTOs only, never entities. |
| `app` | `JobSearchApplication`, config files, and the integration tests |

**`JobSearchApplication`** sits in `com.jobsearch.app` but has to find beans in other packages. It uses:
- `scanBasePackages = ["com.jobsearch"]`
- `@AutoConfigurationPackage("com.jobsearch")`, so entities and repositories outside its own package are found
- `@ConfigurationPropertiesScan`, so each module's `@ConfigurationProperties` classes are bound

### Data flow
1. **Sources.** Each source type implements `JobSourceAdapter` (`service/source`). `JobSourceRegistry` collects the adapter beans by `SourceType`, and two adapters for the same type fail at startup. `FakeJobSourceAdapter` (type `FAKE`) exists only in the `dev` and `test` profiles. It's deterministic per minute: the same postings within a minute, 3 new ones each minute. The keyword `simulate-failure` makes it throw.
2. **Polling.** `JobPollingService`, called by `PollingScheduler`, polls each enabled query whose source is enabled and `ACTIVE`, once `last_polled_at + source.poll_interval_seconds` has passed.
   - Fetching happens **outside** a transaction.
   - Saving happens in one short transaction per query, removing duplicates on **(`source`, `externalId`)**.
   - **`discoveredAt` is set on first sight, and it's what the "since" filters use**, not `postedAt`.
   - A failing query is marked as polled, so it isn't retried in a tight loop, and doesn't stop the others.
   - One lock serialises scheduled and manual polls.
3. **Source status.** A source can be `ACTIVE`, `NEEDS_LOGIN` or `PAUSED_CHECKPOINT` (`SourceStatusService`, migration V4). Paused sources aren't polled, and a manual poll returns 409.
4. **Querying.** `JobPostingService.search` takes `JobPostingFilter` plus a JPA Specification. `since` is parsed strictly as `<n><s|m|h|d>`. Results are newest first, with at most 100 per page.
5. **REST API.** `ApiExceptionHandler` turns every error into `ErrorResponse {code, message, fieldErrors}`. Service exceptions map as follows:
   - `InvalidRequestException` gives 400 with a field error
   - `NotFoundException` gives 404
   - `ConflictException` and `SourceNotPollableException` give 409
   - unexpected errors give 500, with no internals in the response

   CORS for `:5173` is enabled in `dev` only.

**Migrations:** V1, V2 and V4 exist. V3 was used on the unmerged #34 branch, so **new migrations must use V5 or later**. Hibernate runs with `ddl-auto=validate`, so every schema change needs a migration.

### Frontend
- **Only `src/api/` may call `fetch`.** ESLint `no-restricted-globals` enforces this.
- **`client.ts`** maps non-2xx responses to `ApiError` (`status`, `code`, `fieldErrors`).
- **`hooks.ts`** holds the TanStack Query hooks. Job lists refresh every 30 s, and `useMarkApplied` updates the UI immediately and rolls back if the request fails.
- **Filters** (`since`, `q`, `page`) live in the URL query string.
- **The Vite proxy strips the `Origin` header** on `/api`. Otherwise POST, PATCH and DELETE requests are rejected by the backend's CORS check (403).
- **Styling:** colours, spacing and type come only from the tokens in `src/styles/tokens.css`, used through CSS Modules.

### LinkedIn (in progress, see ADR 001 and issue #53)
- **How it works:** the app runs LinkedIn searches in a browser driven by Playwright, using a persistent profile you sign in to by hand. There's no API, and no password is ever stored.
- **Settings:** searches are pasted LinkedIn URLs in `backend/app/src/main/resources/linkedin.yml`, which `application.yml` imports. Personal settings go in the git-ignored `backend/app/config/linkedin.yml`.
- **Default-settings test:** `LinkedInSettingsTest` asserts the shipped defaults, so editing the bundled file locally makes it fail.
- **Tests must never contact LinkedIn.**

## Testing conventions
- **The `test` profile** (`app/src/test/resources/application-test.yml`) gives each Spring context a fresh in-memory database, and **turns the scheduler off**. Tests call `pollDue()` and `pollSource()` directly.
- **Time-dependent tests** override the `Clock` bean with `MutableClock` (`@TestConfiguration` and `@Primary`).
- **Shared state:** contexts with identical configuration share one database across test classes. Tests that commit data must clean up afterwards (`@AfterEach` `deleteAll`) or use unique names, otherwise other classes fail on unique constraints.
- **Endpoint tests** use MockMvc (`org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc`). **Repository tests** use `@DataJpaTest` with `ddl-auto=validate` (`org.springframework.boot.data.jpa.test.autoconfigure`).
- **Spring Boot 4 specifics:** Jackson 3 lives under `tools.jackson.*`. The H2 console and Flyway need their own starters (`spring-boot-h2console`, `spring-boot-starter-flyway`).

## Gotchas
- **Kotlin nested comments:** a KDoc containing `/**`, for example the text `/api/**`, opens a nested comment and breaks compilation.
- **Line endings:** files are checked out with CRLF. `frontend/**` and `mvnw` are forced to LF through `.gitattributes`, because Prettier and the shell need LF. When editing files from scripts, normalise `\r\n`.
- **Git Bash path conversion:** it turns arguments that start with `/` into Windows paths. Prefix with `MSYS_NO_PATHCONV=1`, for example for the snapshot scripts' `/applied`.

## Workflow (project skills in `.claude/skills/`)
- **Every change goes through a PR.** Never commit straight to `main`, and never merge without the user's explicit approval.
  - The `gh` token can create PRs and issues but **can't merge**.
  - On approval, merge on this machine with `git merge --no-ff <branch> -m "Merge pull request #<n> from eapenjohn/<branch>"`, push `main`, then make sure the linked issue is closed.
  - Force-push is blocked. To update a pushed branch, merge `main` into it instead of rebasing.
- **`/issue <n|a-b|a,b|next>`** is the issue workflow. `/issues-parallel` runs independent issues as sub-agents in worktrees.
- **PRs that change app code** (production source, migrations, app config, `pom.xml`, `package.json`) need **UI snapshots** of the running frontend.
  - Use the `app-snapshot` skill: `snapshot.mjs`, `h2-snapshot.mjs` and `test-report.mjs`, published with `publish.mjs` to the orphan `pr-snapshots` branch.
  - Docs, skills and tests-only PRs say "None: no app code changed".
  - Review every image for local paths or personal data before publishing. The repo is public.
- **Other skills:** `backend-dev`, `frontend-dev` and `design` hold the coding and design conventions.
