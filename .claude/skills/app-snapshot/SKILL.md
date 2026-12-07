---
name: app-snapshot
description: Take screenshots (snapshots) of the running jobsearch application with Playwright and, for pull requests, publish them so they are embedded in the PR description. Use when asked to snapshot/screenshot the app, verify a UI change visually, compare before/after, or attach snapshots to a PR.
---

# App snapshot

All commands run from the repo root. The tooling lives in `.claude/skills/app-snapshot/`.

## One-time setup
```
cd .claude/skills/app-snapshot && npm install && npx playwright install chromium && cd -
```
Playwright is pinned in this folder's `package.json`. `node_modules/` is git-ignored.

## 1. Make sure the app is running
- **Backend:**
  ```
  cd backend && ./mvnw -q install -DskipTests
  ./mvnw -pl app spring-boot:run -Dspring-boot.run.profiles=dev
  ```
  It runs on `http://localhost:8080`. Wait until `/actuator/health` returns `UP`.
- **Frontend:** use the dev script in `frontend/package.json` (Vite, usually `http://localhost:5173`).
- Start the app in the background. Stop it when you're done.

## 2. Choose the pages
**Snapshots are needed only for PRs that change the app's code.** That means production source, migrations, app config, or app build and dependency files; see `/issue` step 3d for the exact paths. PRs that only touch docs, skills or tooling (`.claude/**`), tests or CI need no snapshots. Their PR says "None: no app code changed".

When the PR does change app code, capture the running frontend UI, with the backend running so the pages show real data:
- If the change affects UI pages, capture them at both viewports and both themes.
- If it doesn't (backend logic, migrations, config), capture `/`, `/applied` and `/sources` at desktop in light at minimum, and say in the PR that the UI is unchanged.

The rows below are **extra** evidence to capture alongside the UI shots, never instead of them:

| Change | Pages to capture |
|---|---|
| Frontend / UI | every page or route touched, at both viewports and both themes |
| Backend API | the affected endpoints' JSON responses, `/swagger-ui.html` once it exists (#11), `/actuator/health` |
| Database / schema | `/h2-console` (dev profile), `/actuator/health` |
| Build / config only | `/actuator/health` |
| Backend code with no endpoint yet (entities, DTOs, services) | a **test report** of the new tests (see below), plus `/actuator/health` if startup behaviour changed |

## 3. Capture
```
node .claude/skills/app-snapshot/snapshot.mjs <baseUrl> <path1> [path2 ...] [--viewports=desktop,mobile] [--themes=light,dark] [--out=<dir>]
```
- Defaults: both viewports, both themes, saved to `snapshots/<timestamp>/` (git-ignored).
- For backend-only pages, use `--viewports=desktop --themes=light`.
- The last line printed is `OUTPUT_DIR=<dir>`. Console errors are printed for each page.
- For pages behind a login, set `SNAPSHOT_STORAGE_STATE` to a Playwright storage-state JSON file.
- **Git Bash on Windows** rewrites arguments that start with `/` into file paths. Prefix the command with `MSYS_NO_PATHCONV=1`.

### Database changes: H2 console snapshots
The H2 login page proves nothing about a change. Log in and capture query results instead. The app must be running in the `dev` profile.
```
node .claude/skills/app-snapshot/h2-snapshot.mjs http://localhost:8080 "jdbc:h2:file:./data/jobsearch;AUTO_SERVER=TRUE" <outDir> \
  'flyway-history::SELECT "installed_rank", "version", "description", "script", "success" FROM "flyway_schema_history"' \
  "columns::SELECT TABLE_NAME, COLUMN_NAME, DATA_TYPE, IS_NULLABLE, COLUMN_DEFAULT FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA='PUBLIC' AND TABLE_NAME <> 'flyway_schema_history' ORDER BY TABLE_NAME, ORDINAL_POSITION"
```
- Each `label::SQL` argument saves `h2-<label>.png`. Pick queries that show the change: new migration rows, new columns or constraints, or sample data the feature wrote.
- `h2-schema.png` (the table list) is also saved. Drop it if the query images already show the tables.
- Use `--out=<dir>` with the same folder for `snapshot.mjs`, so one `publish.mjs` run covers everything.

### Backend code with nothing to show yet: test report
Render the Maven Surefire results as a page, then capture it:
```
cd backend && ./mvnw -q clean verify && cd -
node .claude/skills/app-snapshot/test-report.mjs --title="#<n> <title>: test results" --out=<dir>/report.html \
  [--include="com\.jobsearch\.(dto|service\.mapping)"] backend/<module>/target/surefire-reports [...]
MSYS_NO_PATHCONV=1 node .claude/skills/app-snapshot/snapshot.mjs "file:///<dir>/" report.html --viewports=desktop --themes=light --out=<snapDir>
```
- Build the PR's own branch first, so the report reflects that branch.
- `--include` limits the report to the PR's new test classes.
- Rename the image to something meaningful, e.g. `test-results-repository.png`, before publishing.

## Privacy check before publishing
Images go to a **public** repo. Before publishing, make sure no screenshot shows:
- local user paths, such as `C:/Users/<name>/…`. Run the app from a neutral working directory with the default relative `./data` path.
- secrets or tokens
- real personal data
Re-capture if any do.

## 4. Review
Open every image with the Read tool. Look for layout breaks, overflow, missing data, error pages and console errors. Never say a page looks right without having viewed its image.

## 5. Publish for a PR
```
node .claude/skills/app-snapshot/publish.mjs <OUTPUT_DIR> <branch-name>
```
- Commits the PNGs to the orphan branch **`pr-snapshots`** under `<branch-name>/<timestamp>/` and pushes it. That branch is never merged, so `main` stays free of images.
- Prints a `## Snapshots` Markdown block with the images embedded (`raw.githubusercontent.com` links). Paste it into the PR body.
- To add snapshots to an existing PR: `gh pr view <pr> --json body --jq .body`, then append or replace the `## Snapshots` section and run `gh pr edit <pr> --body-file <file>`.
