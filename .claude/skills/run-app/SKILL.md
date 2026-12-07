---
name: run-app
description: Run the jobsearch application end to end on this machine. Builds and starts the Spring Boot backend (dev profile, port 8080) and the Vite frontend (port 5173), seeds a demo source, checks the whole chain (health, UI, /api proxy, polling, stored postings), takes UI screenshots, and reports status, logs or stops it. Use when asked to run, start, restart, stop or check the app, run it end to end, see it working, or verify a change in the running app.
argument-hint: "start | check | status | logs | seed | restart | stop"
---

# Run the app end to end

Everything goes through one script, run from the repo root:

```
node .claude/skills/run-app/run.mjs <command> [options]
```

| Command | What it does |
|---|---|
| `start` | Builds the backend (`mvnw install -DskipTests`) and installs frontend packages if they're missing. Starts the **backend** (jar, `dev` profile, port 8080, working dir `backend/app`, so data goes in `backend/app/data`) and the **frontend** (Vite on port 5173, with `/api` going to the backend). Waits until both answer, then prints the URLs. |
| `check` | **End-to-end check**, printing ✓/✗ for each step and ending with `END TO END: PASS/FAIL`: <br>• backend health is `UP` <br>• the frontend serves the app <br>• `/api` through the frontend proxy reaches the backend <br>• the demo source is seeded <br>• a poll through the proxy works <br>• postings are stored <br>• UI screenshots go to `.run/snapshots/` |
| `seed` | Creates the demo source "Demo source" (type `FAKE`, 60 s interval) with the query "kotlin"/Berlin, only if it doesn't exist yet. It uses the REST API when `/api/sources` exists (#11), and otherwise the H2 console (needs the `dev` profile). |
| `status` | Whether the backend and frontend answer, and which processes are listening. |
| `logs` | The last lines of `.run/backend.log` and `.run/frontend.log` (`--lines=80`). |
| `clear-demo` | **Deletes the demo data:** every `FAKE` source with its searches and postings, through `DELETE /api/dev/demo-data` (needs the `dev` profile, #51). The backend backs the database up first, to `<data-dir>/backups/`. Other sources and the schema are kept. Afterwards use `check --no-seed`, because a plain `check` creates the demo source again. |
| `restart` | `stop`, then `start`. |
| `stop` | Stops what `start` launched, plus anything else listening on the two ports (IPv4 and IPv6). |

**Options:**
- `--backend-port=8080` and `--frontend-port=5173`
- `--profile=dev` (use `--profile=` for none)
- `--skip-build` (reuse the last jar)
- `--no-seed` (`check` only: don't create the demo source, and skip the poll and postings steps)
- `--data-dir=<dir>`

The PIDs, logs, H2 screenshots and UI screenshots live in **`.run/`**, which is git-ignored.

## How to use it
1. **Start:** `node .claude/skills/run-app/run.mjs start`.
   - If a port is busy, the script says so and stops. Run `status` to see what holds it, and `stop` if it's an earlier run of the app.
   - Never stop processes you didn't start without asking the user.
2. **Check end to end:** `node .claude/skills/run-app/run.mjs check`, then **look at the screenshots** in `.run/snapshots/` with the Read tool.
3. **Report to the user:**
   - the URLs: frontend http://localhost:5173, backend http://localhost:8080, H2 console http://localhost:8080/h2-console, and Swagger at http://localhost:8080/swagger-ui.html once #11 is merged
   - the ✓/✗ lines, and what the pages show
4. **Leave it running** unless the user asked for a one-off check. The processes are detached, so they keep running after the command returns. Stop with `run.mjs stop`.

## Notes
- **JDK 17 or newer** is required. The script uses `JAVA_HOME` if it's set, and otherwise `java` from the PATH. On this machine: `JAVA_HOME="/c/Program Files/Java/jdk-17"`.
- **What works depends on what's merged.**
  - Before the REST API (#11), seeding and the postings check go through the H2 console. After it, they go through `/api/sources` and `/api/jobs`.
  - The frontend pages are placeholders until #15. The script reports which path it used.
- **The demo source** generates 3 new postings per query per minute. A poll within the same minute fetches 3 and saves 0, because duplicates are skipped.
- **For PR snapshots,** the `app-snapshot` skill still applies. `check` already saves desktop/light shots of `/`, `/applied` and `/sources`, which you can publish with `app-snapshot/publish.mjs .run/snapshots <branch>` after reviewing them.
- **Windows:** the script runs `.cmd` files (npm, `mvnw.cmd`) through `cmd.exe`, finds ports with `netstat -ano` (IPv4 and IPv6), and stops whole process trees with `taskkill /T /F`.
