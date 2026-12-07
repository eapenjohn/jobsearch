# GitHub issues — Job Tracker

Breakdown of `initialrequirement.txt` into GitHub issues. Each `##` section is one issue: the heading is the issue title, and the content below it is the issue body.

**Assumed stack** (confirm in issue #1):
- Backend: Kotlin, Spring Boot 3, Maven multi-module, Java 21, H2 file database, Flyway
- Frontend: React and TypeScript with Vite

**Suggested labels:** `backend`, `frontend`, `infra`, `spike`, `test`, `docs`

**Suggested milestones:**
- **M1:** backend foundation (issues 1–4)
- **M2:** job sources and polling (issues 5–8)
- **M3:** backend API (issues 9–12)
- **M4:** frontend (issues 13–19)
- **M5:** polish (issues 20–21)

---

## 1. Set up Maven multi-module Kotlin backend

**Labels:** `backend`, `infra` · **Milestone:** M1

### Description
Create the backend skeleton as a Maven multi-module project. The modules map to the layers in the requirements: **dto**, **repository**, **service** and **controller**. An **app** module packages them into a runnable Spring Boot application.

### Tasks
- [ ] Create `backend/pom.xml` as the parent POM (`packaging=pom`)
  - Kotlin version, Spring Boot BOM, `kotlin-maven-plugin` with the `spring` and `jpa` compiler plugins, Java 21
- [ ] Create these modules, each with its own `pom.xml` and the package `com.jobsearch.<module>`:
  - `backend/dto`: request and response data classes, with no Spring dependencies
  - `backend/repository`: JPA entities and Spring Data repositories (depends on nothing internal)
  - `backend/service`: business logic, job source adapters and the scheduler (depends on `repository` and `dto`)
  - `backend/controller`: REST controllers (depends on `service` and `dto`)
  - `backend/app`: `@SpringBootApplication` main class and `application.yml` (depends on `controller`)
- [ ] Add the Maven wrapper (`mvnw`, `mvnw.cmd`)
- [ ] Add `GET /actuator/health` (`spring-boot-starter-actuator`)
- [ ] Add a `backend/README.md` with build and run commands

### Acceptance criteria
- `./mvnw clean verify` from `backend/` builds every module.
- `./mvnw -pl app spring-boot:run` starts the app on port 8080, and `/actuator/health` returns `UP`.
- Module dependencies only point downward: controller → service → repository. No module depends on a layer above it.

---

## 2. Configure local H2 database and Flyway migrations

**Labels:** `backend` · **Milestone:** M1 · **Depends on:** #1

### Description
Store all data in a local H2 database file so it survives restarts. Manage the schema with Flyway.

### Tasks
- [ ] Add `com.h2database:h2`, `spring-boot-starter-data-jpa` and `flyway-core` to the right modules
- [ ] Configure `application.yml`:
  - `spring.datasource.url: jdbc:h2:file:./data/jobsearch;AUTO_SERVER=TRUE`
  - `spring.jpa.hibernate.ddl-auto: validate`
  - Enable the H2 console at `/h2-console`, in the `dev` profile only
- [ ] Add `data/` to `.gitignore`
- [ ] Write a `V1__init.sql` migration that creates these tables:
  - `job_source`: `id`, `name`, `type` (LINKEDIN, …), `enabled`, `poll_interval_seconds`, `created_at`
  - `search_query`: `id`, `source_id` FK, `keywords`, `location`, `remote`, `enabled`, `created_at`
  - `job_posting`: `id`, `source_id` FK, `search_query_id` FK, `external_id`, `title`, `company`, `location`, `url`, `description`, `posted_at`, `discovered_at`, `applied` (boolean), `applied_at`, `notes`
    - Unique constraint on (`source_id`, `external_id`)
    - Indexes on `discovered_at`, `posted_at` and `applied`
- [ ] Use a test profile with an in-memory H2 database (`jdbc:h2:mem:test`)

### Acceptance criteria
- The app starts and Flyway applies V1. Restarting keeps existing data.
- The H2 console works in `dev` and is turned off by default.
- Tests run against the in-memory database.

---

## 3. Create JPA entities and repositories (repository module)

**Labels:** `backend` · **Milestone:** M1 · **Depends on:** #2

### Tasks
- [ ] Create the entities `JobSource`, `SearchQuery` and `JobPosting`, matching the V1 schema
- [ ] Add an enum `SourceType { LINKEDIN, ... }`
- [ ] Create these repositories:
  - `JobSourceRepository`: `findAllByEnabledTrue()`
  - `SearchQueryRepository`: `findAllByEnabledTrueAndSourceEnabledTrue()`
  - `JobPostingRepository`:
    - `existsBySourceIdAndExternalId(...)`
    - `findByDiscoveredAtAfter(since, pageable)`
    - a filtered query (source, applied, since, keyword) using Specifications or `@Query`
- [ ] Write `@DataJpaTest` tests for the dedup check and the time-window query

### Acceptance criteria
- Inserting a posting with the same (`source`, `externalId`) twice fails on the constraint, and the `exists*` check catches it before that happens.
- The time-window query returns only postings discovered after the given instant.

---

## 4. Define API DTOs and mappers (dto module)

**Labels:** `backend` · **Milestone:** M1 · **Depends on:** #1

### Tasks
- [ ] Create these DTOs:
  - `JobPostingDto(id, source, title, company, location, url, postedAt, discoveredAt, applied, appliedAt, notes)`
  - `JobSourceDto`, `CreateJobSourceRequest`, `UpdateJobSourceRequest`
  - `SearchQueryDto`, `CreateSearchQueryRequest`
  - `MarkAppliedRequest(applied: Boolean, notes: String?)`
  - `PageResponse<T>(items, page, size, total)`
  - `ErrorResponse(code, message, fieldErrors)`
- [ ] Add Bean Validation annotations to the request DTOs (`@NotBlank`, `@Size` and so on)
- [ ] Put entity ↔ DTO mapping functions in the service module, because the dto module must not depend on entities

### Acceptance criteria
- The dto module has no dependency on JPA or Spring Web.

---

## 5. Spike: decide how to fetch LinkedIn job openings

**Labels:** `spike`, `backend` · **Milestone:** M2

### Description
LinkedIn has no public job-search API, and scraping is against its User Agreement. The app may also get rate-limited or blocked. Before building the LinkedIn adapter, choose a compliant way to get data and write the decision down.

### Options to evaluate
1. Official or partner LinkedIn APIs (check whether access is realistic)
2. LinkedIn job-alert emails, parsed from a mailbox the user owns (IMAP or the Gmail API)
3. A third-party job data API that includes LinkedIn listings, under that API's terms
4. Job-alert RSS feeds, if available
5. Manual import: the user pastes a job URL, and the app stores and tracks it

### Tasks
- [ ] Evaluate each option against these criteria:
  - compliance with the source's terms
  - how fresh the data is (needed for the 1-, 5- and 10-minute filters)
  - effort to build
  - cost
- [ ] Record the decision in `docs/adr/001-linkedin-source.md`

### Acceptance criteria
- An ADR is merged that names the chosen approach and its expected polling frequency.

---

## 6. Create a pluggable job source adapter framework

**Labels:** `backend` · **Milestone:** M2 · **Depends on:** #3, #4

### Description
The requirements ask to support "different search engines" and track them from the app. Each source sits behind one interface, so new ones can be added without changing the core code.

### Tasks
- [ ] Add this interface to the service module:
  ```kotlin
  interface JobSourceAdapter {
      val type: SourceType
      fun fetch(query: SearchQuery, since: Instant?): List<FetchedJob>
  }
  data class FetchedJob(val externalId: String, val title: String, val company: String,
                        val location: String?, val url: String, val description: String?,
                        val postedAt: Instant?)
  ```
- [ ] Add a `JobSourceRegistry` that collects all `JobSourceAdapter` beans and looks them up by `SourceType`
- [ ] Add a `FakeJobSourceAdapter` (profile `dev`/`test`) that returns random postings, so frontend work can start before the real adapter is ready
- [ ] Put per-source config (credentials, base URL) in `application.yml` under `jobsearch.sources.<type>`, with secrets coming from environment variables

### Acceptance criteria
- Adding a source means writing one new adapter class plus a config entry, with no changes to the scheduler or controllers.
- The fake adapter works end to end in the `dev` profile.

---

## 7. Implement the LinkedIn adapter

**Labels:** `backend` · **Milestone:** M2 · **Depends on:** #5, #6

### Tasks
- [ ] Implement `LinkedInJobSourceAdapter` using the approach chosen in #5
- [ ] Map the source's fields to `FetchedJob`. Use a stable ID from the source (for example the LinkedIn job ID) as `externalId`
- [ ] Handle errors: on timeouts, 4xx/5xx responses and rate limits, log a warning and retry with backoff. One failing query must not stop the others
- [ ] Write unit tests against recorded sample responses, with no live calls in CI

### Acceptance criteria
- With a configured search query, real postings show up in `job_posting` after a poll.
- The adapter respects the source's rate limits.

---

## 8. Add a scheduled polling service with deduplication

**Labels:** `backend` · **Milestone:** M2 · **Depends on:** #6

### Description
Poll every enabled search query regularly and save new postings. For the 1-, 5- and 10-minute filters to make sense, the polling interval must be short (default: 60 seconds, configurable per source).

### Tasks
- [ ] Turn on `@EnableScheduling`
- [ ] Create a `JobPollingService` that, for each enabled `SearchQuery` whose source is due:
  - calls the adapter
  - skips postings that already exist (`source` + `externalId`)
  - saves new postings with `discoveredAt = now()`
- [ ] Track `last_polled_at` per query (add a migration `V2__...`)
- [ ] Use a single-threaded or locked scheduler so polls never overlap
- [ ] Add `POST /api/sources/{id}/poll` to trigger a poll manually (useful for testing)
- [ ] Log how many postings were fetched, how many were new and how long the poll took

### Acceptance criteria
- Running a poll twice against the same data creates no duplicates.
- A source with `enabled=false` is never polled.
- An integration test with the fake adapter checks that new postings are saved.

---

## 9. Build the job query service with time-window filtering

**Labels:** `backend` · **Milestone:** M3 · **Depends on:** #3, #4

### Tasks
- [ ] Add `JobPostingService.search(filter, pageable)`, where `filter` contains:
  - `since`: a duration such as `1m`, `5m`, `10m`, `1h` or `1d`, applied to `discoveredAt`
  - `sourceIds`
  - `applied`: true, false or null for all
  - `q`: keyword search on title or company
- [ ] Parse durations strictly. Reject invalid values with a 400 error
- [ ] Sort by `discoveredAt` descending by default

### Acceptance criteria
- `since=5m` returns only postings discovered within the last 5 minutes, checked with an injected `Clock` in tests.

---

## 10. Track applied jobs (service)

**Labels:** `backend` · **Milestone:** M3 · **Depends on:** #3

### Tasks
- [ ] Add `markApplied(id, applied, notes)`:
  - sets `applied` and `appliedAt = now()`
  - clears `appliedAt` when unmarked
- [ ] Add `listApplied(pageable)`, sorted by `appliedAt` descending
- [ ] Add `GET /api/stats`, which returns new postings in the last 1, 5 and 10 minutes, total applied and counts per source
- [ ] Throw `NotFoundException` for unknown IDs, which becomes a 404

### Acceptance criteria
- Marking a job and then unmarking it leaves it in a consistent state.
- Stats match the data in the database.

---

## 11. Build REST controllers and error handling

**Labels:** `backend` · **Milestone:** M3 · **Depends on:** #8, #9, #10

### Endpoints
| Method | Path | Purpose |
|---|---|---|
| GET | `/api/jobs?since=5m&sourceId=&applied=&q=&page=&size=` | List and filter openings |
| GET | `/api/jobs/{id}` | Job detail |
| PATCH | `/api/jobs/{id}/applied` | Mark or unmark as applied (`MarkAppliedRequest`) |
| GET | `/api/applications` | Applied jobs |
| GET | `/api/stats` | Dashboard counts |
| GET/POST/PUT/DELETE | `/api/sources` | Manage job sources |
| GET/POST/DELETE | `/api/sources/{id}/queries` | Manage search queries per source |
| POST | `/api/sources/{id}/poll` | Trigger a poll manually |

### Tasks
- [ ] Write controllers in the controller module that use DTOs only, never entities
- [ ] Add a `@RestControllerAdvice` that returns `ErrorResponse` for validation errors (400), not-found errors (404) and unexpected errors (500, with no stack trace in the response)
- [ ] Allow CORS from `http://localhost:5173` in the `dev` profile
- [ ] Add OpenAPI docs (`springdoc-openapi`) at `/swagger-ui.html`

### Acceptance criteria
- Every endpoint appears in Swagger and works through it.
- Sending invalid input returns field-level errors.

---

## 12. Write backend tests and set up CI

**Labels:** `backend`, `test`, `infra` · **Milestone:** M3 · **Depends on:** #11

### Tasks
- [ ] Write unit tests for the services (MockK), covering dedup, time windows and applied toggling
- [ ] Write `@WebMvcTest` tests for the controllers, covering the happy path, validation, 404s and filter parameters
- [ ] Write a `@SpringBootTest` integration test: fake adapter → poll → `GET /api/jobs?since=1m` → `PATCH applied` → `GET /api/applications`
- [ ] Add a GitHub Actions workflow `.github/workflows/backend.yml` that runs `./mvnw verify` on pushes and PRs

### Acceptance criteria
- CI passes on the PR, and the main business logic has meaningful test coverage.

---

## 13. Scaffold the React TypeScript frontend

**Labels:** `frontend`, `infra` · **Milestone:** M4

### Tasks
- [ ] Create `frontend/` with Vite, React and TypeScript in strict mode
- [ ] Add ESLint and Prettier, plus the scripts `dev`, `build`, `lint`, `typecheck` and `test`
- [ ] Add routing (`react-router`) with these pages:
  - `/`: new openings
  - `/applied`: applied jobs
  - `/sources`: manage sources
- [ ] Proxy `/api` to `http://localhost:8080` in `vite.config.ts`
- [ ] Add the design tokens file (colors, spacing, type, status colors) described in the `design` skill
- [ ] Build an app shell with a header, navigation and a responsive layout

### Acceptance criteria
- `npm run dev` serves the app on port 5173, and calls to `/api` reach the backend.
- Lint and typecheck pass.

---

## 14. Build the API client and shared types

**Labels:** `frontend` · **Milestone:** M4 · **Depends on:** #11, #13

### Tasks
- [ ] Write TypeScript types matching the backend DTOs, by hand or generated from OpenAPI with `openapi-typescript`
- [ ] Write an API client module: `getJobs(filter)`, `getJob(id)`, `markApplied(id, body)`, `getApplications()`, `getStats()` and the source and query CRUD functions
- [ ] Use TanStack Query for caching, loading and error states
- [ ] Convert `ErrorResponse` into one consistent error type

### Acceptance criteria
- Components never call `fetch` directly; they go through the client and hooks.

---

## 15. Build the new openings list view

**Labels:** `frontend` · **Milestone:** M4 · **Depends on:** #14

### Tasks
- [ ] Show the job list on `/`. Each item shows:
  - title, company, location, source, posted and discovered time ("3 min ago")
  - a link that opens the original posting in a new tab
- [ ] Mark items discovered since the user's last visit with a "New" badge
- [ ] Handle the loading (skeleton), empty ("No new openings in this window"), error (with retry) and populated states
- [ ] Add pagination or infinite scroll
- [ ] Make the layout work from 360px wide to desktop

### Acceptance criteria
- The list shows postings from `GET /api/jobs`, newest first.

---

## 16. Add time-window filters (1, 5, 10 minutes) and auto-refresh

**Labels:** `frontend` · **Milestone:** M4 · **Depends on:** #15

### Tasks
- [ ] Add a segmented control with the options **Last 1 min · 5 min · 10 min · 1 hour · All**, which sends `since=` to the API
- [ ] Add more filters:
  - source (multi-select)
  - applied status (All / Not applied / Applied)
  - keyword search, debounced by 300 ms
- [ ] Keep the filter state in the URL query string so it survives a refresh and links can be shared
- [ ] Auto-refresh every 30 seconds (TanStack Query `refetchInterval`), with a pause toggle and a "last updated" time
- [ ] Show the counts from `/api/stats` on the filter chips

### Acceptance criteria
- Choosing "Last 1 min" shows only postings discovered in the last minute, and the list updates without a manual reload.

---

## 17. Mark a job as applied from the UI

**Labels:** `frontend` · **Milestone:** M4 · **Depends on:** #15

### Tasks
- [ ] Add a "Mark as applied" button or checkbox to each job card and the detail view
- [ ] Add an optional notes field (for example "applied via referral")
- [ ] Use an optimistic update that rolls back with an error toast if the request fails
- [ ] Mark applied jobs visually with a status badge and their applied date
- [ ] Allow undo to unmark a job

### Acceptance criteria
- Marking a job calls `PATCH /api/jobs/{id}/applied`, and the change survives a page reload.

---

## 18. Build the applied jobs page

**Labels:** `frontend` · **Milestone:** M4 · **Depends on:** #17

### Tasks
- [ ] Add a `/applied` page with a table or list: title, company, source, applied date, notes and a link
- [ ] Add sorting by applied date and filtering by source or keyword
- [ ] Allow editing notes and unmarking jobs inline
- [ ] Show summary counts (total applied, applied this week)

### Acceptance criteria
- The page lists every job marked as applied, and matches `/api/applications`.

---

## 19. Build source and search query management UI

**Labels:** `frontend` · **Milestone:** M4 · **Depends on:** #14

### Description
Lets the user track different search engines and queries from inside the app.

### Tasks
- [ ] Add a `/sources` page that lists sources with their type, enabled toggle, poll interval and last polled time
- [ ] Add a form to add or edit a source, with validation that matches the backend
- [ ] For each source, show its search queries (keywords, location, remote) with add, remove and enable controls
- [ ] Add a "Poll now" button that calls `POST /api/sources/{id}/poll` and refreshes the job list

### Acceptance criteria
- Disabling a source in the UI stops it being polled. New queries are picked up at the next poll.

---

## 20. Write frontend tests and set up CI

**Labels:** `frontend`, `test`, `infra` · **Milestone:** M5 · **Depends on:** #16, #17, #18

### Tasks
- [ ] Write component tests (Vitest and React Testing Library) for the job list states, the filters and the applied toggle, mocking the API with MSW
- [ ] Write Playwright end-to-end tests: open the app → filter "Last 5 min" → mark a job applied → see it on `/applied`
- [ ] Capture visual snapshots of the main pages with the `app-snapshot` skill
- [ ] Add a GitHub Actions workflow `.github/workflows/frontend.yml` that runs lint, typecheck, tests and build

### Acceptance criteria
- CI passes on the PR, and the end-to-end test covers the full track-and-apply flow.

---

## 21. Write developer setup docs and a one-command local run

**Labels:** `docs`, `infra` · **Milestone:** M5 · **Depends on:** #12, #20

### Tasks
- [ ] Rewrite the root `README.md`:
  - architecture overview with the module diagram
  - prerequisites (JDK 21, Node 20+)
  - how to run the backend and frontend, and how to configure sources and secrets
- [ ] Add `.env.example` listing every environment variable
- [ ] Add a script or Maven profile that builds the frontend into the backend's static resources, so one JAR serves both (optional)
- [ ] Document backing up and resetting the H2 database (`data/` folder)

### Acceptance criteria
- A new developer can clone the repo and run the whole app locally by following the README alone.

---

## 22. Email a scheduled digest of new openings

**Labels:** `backend` · **Milestone:** M3 · **Depends on:** #3, #8

### Description
Send a scheduled email digest of new job openings, built from the app's own database. That includes postings found by the LinkedIn browser search (ADR 001) and any other source. The app does **not** read LinkedIn's emails.

### Tasks
- [ ] Add `spring-boot-starter-mail`. Read SMTP host, port, user and password from environment variables only, and document them in `.env.example`
- [ ] Add config under `jobsearch.notifications.email`:
  - `enabled` (default `false`)
  - `recipients` (list)
  - `interval`: the digest schedule, for example `PT1H`, with a minimum of `PT5M`
  - `from`
  - `subject-prefix`
- [ ] Track what has been emailed. A migration adds `notified_at` to `job_posting`, or a `notification_log` table
- [ ] Add a `DigestService` that, on each scheduled run:
  - selects postings not yet notified, oldest first, capped at 100 per email with the remainder left for the next run
  - sends **one** email
  - marks the postings as notified **only after** a successful send
- [ ] Build the email content:
  - an HTML body with a plain-text fallback
  - postings grouped by source: title, company, location, discovered time, and a link to the posting
  - a summary line, for example "12 new openings since 09:00"
  - **no email at all when nothing is new**
- [ ] Handle errors: on an SMTP failure, log a warning, keep the postings un-notified so they go in the next digest, and don't crash the scheduler
- [ ] Add `POST /api/notifications/digest/test` (dev profile only) to send a digest immediately, for checking settings
- [ ] Write tests:
  - the digest query (not yet notified, cap)
  - postings are marked only after success
  - nothing is sent when nothing is new
  - SMTP failure keeps postings for the next run
  - rendering
  Use GreenMail or a mock `JavaMailSender`, with no real SMTP in CI

### Acceptance criteria
- With notifications enabled and new postings in the database, one digest email arrives per interval, listing each new posting exactly once.
- No email is sent for an interval with no new postings.
- A failed send doesn't lose postings. They appear in the next successful digest.

---

## LinkedIn browser search (ADR 001)

After ADR 001, the LinkedIn work is split into the issues below. Their full bodies live on GitHub, and the numbers below are the GitHub issue numbers. Issue 7 above was **rewritten** as the step that assembles these parts into the adapter.

| GitHub # | Title | Labels | Milestone | Depends on |
|---|---|---|---|---|
| #33 | LinkedIn: Playwright browser setup, persistent profile and login command | `backend`, `infra` | M2 | #1 |
| #34 | LinkedIn: search URLs and poll interval in app settings, synced at startup | `backend` | M2 | #3, #6 |
| #35 | LinkedIn: parse job cards from search results pages | `backend`, `test` | M2 | #6 |
| #36 | Source status: pause a source on login wall or checkpoint | `backend` | M2 | #3 |
| #7 | LinkedIn: assemble the browser-based search adapter (rewritten) | `backend` | M2 | #6, #33, #34, #35, #36 |
| #37 | Manual import of a LinkedIn job URL | `backend` | M3 | #3, #4, #11 |
| #38 | Frontend: LinkedIn source status, re-login prompt and "Add job" form | `frontend` | M4 | #19, #36, #37 |
| #32 | Email a scheduled digest of new openings (item 22 above) | `backend` | M3 | #3, #8 |
