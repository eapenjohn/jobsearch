# jobsearch

A personal job tracker. It finds new job openings (LinkedIn first, more sources later), stores them in a local database, lets you filter by how recently they were found (last 1, 5 or 10 minutes), and tracks the jobs you've applied to.

| Part | Stack | Folder |
|---|---|---|
| Backend | Kotlin, Spring Boot 4, Maven multi-module, H2 file database, Flyway | [`backend/`](backend/README.md) |
| Frontend | React 19, TypeScript, Vite, React Router | [`frontend/`](frontend/README.md) |
| Decisions | Architecture decision records | [`docs/adr/`](docs/adr/README.md) |
| Plan | Issue breakdown | [`docs/github-issues.md`](docs/github-issues.md) and [GitHub issues](https://github.com/eapenjohn/jobsearch/issues) |

## What works today
The app is being built issue by issue, so not every step below works yet. This table is the current state:

| Capability | Status |
|---|---|
| Backend starts, H2 database and schema, health check | ✅ on `main` |
| Frontend app shell (New openings / Applied / Sources pages), `/api` proxy to the backend | ✅ on `main` (pages are placeholders) |
| Pluggable sources, demo `FAKE` source, background polling, `POST /api/sources/{id}/poll` | 🔄 PRs #39 and #40 |
| Job search service (time windows, filters) | 🔄 PR #41 |
| REST API for jobs, sources and applied jobs | ⏳ #10, #11 |
| LinkedIn browser search | ⏳ #33–#36, #7 |
| Real openings list, filters and "mark as applied" in the UI | ⏳ #14–#19 |
| Email digest of new openings | ⏳ #32 |

✅ done · 🔄 in an open PR · ⏳ planned

---

## Quick start
With JDK 17+ and Node 22.22+ installed:

```bash
node .claude/skills/run-app/run.mjs start   # build, start backend (dev) + frontend, wait until both answer
node .claude/skills/run-app/run.mjs check   # end-to-end check: health, UI, /api proxy, demo source, polling, postings
node .claude/skills/run-app/run.mjs stop
```

Open http://localhost:5173. In Claude Code, the `run-app` skill does the same ("run the app end to end"). The sections below explain each part and every setting.

## 1. Prerequisites
| Tool | Version | Check with |
|---|---|---|
| JDK | 17 or newer | `java -version` |
| Node.js | 22.22 or newer | `node -v` |
| Git | any recent version | `git --version` |

Maven is **not** needed, because the backend ships the Maven wrapper (`mvnw` / `mvnw.cmd`).

```bash
git clone https://github.com/eapenjohn/jobsearch.git
cd jobsearch
```

## 2. Settings
All backend settings are Spring Boot properties. Override any of them, without editing files, with an environment variable or a command-line argument:

| Way | Example |
|---|---|
| Environment variable (upper case, `.` becomes `_`, `-` is removed, list index `[0]` becomes `_0_`) | `JOBSEARCH_DATA_DIR=/srv/jobsearch`, `JOBSEARCH_SOURCES_LINKEDIN_POLLINTERVAL=PT15M` |
| Command-line argument | `--jobsearch.polling.tick=PT30S` |
| Override file next to the app | `./config/application.yml` or `./config/linkedin.yml` |

### Main settings (`backend/app/src/main/resources/application.yml`)
| Setting | Default | What it does |
|---|---|---|
| `server.port` | `8080` | Backend HTTP port |
| `jobsearch.data-dir` / `JOBSEARCH_DATA_DIR` | `./data` | Folder for the H2 database files, and later the LinkedIn browser profile. **Git-ignored. Back it up to keep your data.** |
| `jobsearch.polling.enabled` | `true` | Background scheduler that polls sources (#8) |
| `jobsearch.polling.tick` | `PT15S` | How often the scheduler checks for searches that are due |
| `spring.profiles.active` | none | `dev` turns on the H2 console and the demo `FAKE` source. `test` is for automated tests only. |

### LinkedIn settings (`backend/app/src/main/resources/linkedin.yml`)
The LinkedIn searches and how often they run live in their own file, imported by `application.yml`. See [ADR 001](docs/adr/001-linkedin-source.md).

```yaml
jobsearch:
  sources:
    linkedin:
      enabled: false                # turn on once the browser profile is signed in (section 6)
      poll-interval: PT10M          # how often every search runs; minimum PT5M
      pause-between-searches: PT5S  # searches never run in parallel
      max-searches: 10
      searches:
        - name: kotlin-berlin       # unique; renaming starts it as a new search
          url: https://www.linkedin.com/jobs/search/?keywords=kotlin%20developer&location=Berlin&sortBy=DD
        - name: remote-backend
          url: https://www.linkedin.com/jobs/search/?keywords=backend%20engineer&f_WT=2&sortBy=DD
```

**Getting a search URL:**
1. Open https://www.linkedin.com/jobs/search/.
2. Set keywords, location and filters (remote, date posted, experience level, and so on). Sorting by **Most recent** works best.
3. Copy the address bar into `url`.

Only the first results page of each search is read.

**What happens at startup:** the settings are checked and copied into the database, so restarting is all it takes to apply a change.
- A search `url` that isn't a `https://www.linkedin.com/jobs/search...` URL, or a missing, invalid (`[a-z0-9-]`, at most 100 characters) or duplicate `name`, stops startup with a message naming the entry, e.g. `jobsearch.sources.linkedin.searches[1] (name 'kotlin'): duplicate name`.
- There is one **LinkedIn** source. Its `enabled` flag and poll interval come from the settings; a `poll-interval` below `PT5M` is raised to `PT5M` with a warning.
- Each search becomes a query keyed by its `name`. A search you remove is **disabled, not deleted**, so the jobs it found keep their link. Searches beyond `max-searches` are ignored with a warning.
- The log shows one line, e.g. `LinkedIn settings: enabled=true, interval=PT10M, 2 searches (1 new, 1 updated, 0 disabled)`.
- The LinkedIn source and its queries are managed by this file, not through the API or the **Sources** page.

**Keeping your own searches out of git:** put them in `config/linkedin.yml` in the folder you start the backend from (`backend/app/` with `spring-boot:run`). That file overrides the bundled one, and `config/linkedin.yml` is git-ignored. Environment variables work too:

```bash
JOBSEARCH_SOURCES_LINKEDIN_ENABLED=true
JOBSEARCH_SOURCES_LINKEDIN_POLLINTERVAL=PT15M
JOBSEARCH_SOURCES_LINKEDIN_SEARCHES_0_NAME=kotlin-berlin
JOBSEARCH_SOURCES_LINKEDIN_SEARCHES_0_URL='https://www.linkedin.com/jobs/search/?keywords=kotlin'
```

> ⚠️ **LinkedIn risk:** automated browsing goes against LinkedIn's User Agreement. The account used could be warned, shown CAPTCHAs, or restricted. The app polls slowly and pauses instead of pushing through a CAPTCHA, but think about which account you use. See ADR 001.

### Frontend settings
| Setting | Default | What it does |
|---|---|---|
| `BACKEND_URL` (environment variable, dev server only) | `http://localhost:8080` | Where Vite forwards `/api/*` requests |
| Dev server port | `5173` | Fixed (`strictPort`) |

## 3. Run the backend
```bash
cd backend
./mvnw install -DskipTests                                         # first time and after pulling changes
./mvnw -pl app spring-boot:run -Dspring-boot.run.profiles=dev      # dev: H2 console + demo source
```
On Windows, use `mvnw.cmd` instead of `./mvnw`.

Check that it's running:

```bash
curl http://localhost:8080/actuator/health     # {"status":"UP",...}
```

- **H2 console** (dev profile): http://localhost:8080/h2-console
  - JDBC URL `jdbc:h2:file:./data/jobsearch;AUTO_SERVER=TRUE`
  - user `sa`
  - empty password
- **Without the `dev` profile**, the app runs with only the real sources, and the console is off.

## 4. Run the frontend
In a second terminal:

```bash
cd frontend
npm install          # first time and after pulling changes
npm run dev
```

Open **http://localhost:5173**. Requests to `/api/*` are forwarded to the backend on port 8080.

## 5. End to end with the demo source (`dev` profile)
This works once PRs #39 and #40 are merged. Until the source API (#11) lands, create the demo source in the H2 console:

```sql
INSERT INTO job_source (name, type, poll_interval_seconds) VALUES ('Demo source', 'FAKE', 60);
INSERT INTO search_query (source_id, keywords, location)
  SELECT id, 'kotlin', 'Berlin' FROM job_source WHERE name = 'Demo source';
```

What happens next:
1. Within about 15 seconds, the scheduler polls the search. The log shows `Polled query 1 'kotlin' on source 'Demo source': fetched 3, new 3`.
2. Every minute after that, 3 new demo postings appear. Polls within the same minute add nothing, because duplicates are skipped.
3. To poll right away:

   ```bash
   curl -X POST http://localhost:8080/api/sources/1/poll
   ```
4. To see the stored postings in the H2 console:

   ```sql
   SELECT id, title, company, discovered_at FROM job_posting ORDER BY discovered_at DESC;
   ```

The keyword `simulate-failure` makes the demo source fail on purpose, so you can see how errors are handled.

### Clearing the demo data
The demo source keeps adding postings for as long as it exists.

**Remove the demo data only:**
```bash
node .claude/skills/run-app/run.mjs clear-demo    # needs the backend running in the dev profile
# or: curl -X DELETE http://localhost:8080/api/dev/demo-data
```
- **What it deletes:** every `FAKE` source with its searches and postings, applied or not, in one transaction.
- **What it keeps:** other sources, their postings, the schema and the migration history.
- **Backup:** the database is backed up first, to `<data-dir>/backups/jobsearch-before-clear-demo-<timestamp>.zip`.
- **Dev only:** the endpoint only exists in the `dev` profile.
- **Afterwards:** use `run.mjs check --no-seed`, because a plain `check` creates the demo source again.

**Full reset (everything, including real data):** stop the app (`/stop-app`, or `run.mjs stop`), then delete the data folder, `backend/app/data/` by default. Flyway recreates an empty schema on the next start. Copy the folder first if you might want the data back.

## 6. End to end with LinkedIn (planned)
This needs #33–#36 and #7. The steps will be (steps 1 and 2 are detailed in [backend/README.md](backend/README.md#linkedin-browser)):
1. **Install the browser once:**

   ```bash
   cd backend && ./mvnw -pl service exec:java -e -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="install chromium"
   ```
2. **Provide an already signed-in browser profile.** The app never signs in: sign the profile folder in yourself, by hand, in a window Playwright opens on it (with the app stopped). The session is kept in `<data-dir>/browser/linkedin`.

   ```bash
   cd backend && ./mvnw -pl service exec:java -e -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="open --user-data-dir=app/data/browser/linkedin https://www.linkedin.com/"
   ```
3. **Add your searches** to `config/linkedin.yml` (step 2) and set `enabled: true`.
4. **Start the backend and frontend** (steps 3 and 4). Each search runs every `poll-interval`, and new openings appear under **New openings**.
5. **If the session is signed out or LinkedIn shows a CAPTCHA,** the LinkedIn source pauses. Sign the profile in again as in step 2, then resume the source on the **Sources** page. If searches keep finding no job cards, the source shows a warning and keeps polling: LinkedIn has probably changed its page.

## 7. Tests
```bash
cd backend && ./mvnw clean verify                                    # backend: all modules
cd frontend && npm run lint && npm run typecheck && npm test && npm run build
```

## Data and privacy
- Everything is stored locally in `jobsearch.data-dir`, which is git-ignored:
  - the database
  - the LinkedIn browser session, later
- `config/linkedin.yml` is git-ignored. Never commit credentials. Secrets, such as the email digest's SMTP password (#32), come from environment variables only.
