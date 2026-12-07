---
name: stop-app
description: Stop the locally running jobsearch app: the Spring Boot backend (port 8080) and the Vite frontend (port 5173), whole process trees included. Checks what is running first, asks before stopping processes the run-app skill didn't start, and confirms the ports are free afterwards. Use when asked to stop, shut down, kill or close the app, the backend or the frontend, or to free ports 8080/5173.
argument-hint: "[--backend-port=8080] [--frontend-port=5173]"
---

# Stop the app

This skill uses the `run-app` script (`.claude/skills/run-app/run.mjs`), run from the repo root. Stopping only ever touches the **two app ports**, by default 8080 for the backend and 5173 for the frontend.

## 1. Look before stopping
```
node .claude/skills/run-app/run.mjs status [--backend-port=<p>] [--frontend-port=<p>]
```
- **Ports:** if the app was started on other ports (for example `start --frontend-port=5174`), pass the same ports to every command here. `.run/state.json` records the ports of the last `run-app start`.
- **If nothing is listening on either port,** the app isn't running. Say so and stop here.
- **If the output contains `Started by run.mjs at …`,** the app was started by `run-app`. Go to step 2.
- **If something is listening but that line is missing,** the processes weren't started by `run-app`. They may be the user's own `npm run dev` or `spring-boot:run`, or another program using the port.
  - Find out what they are. On Windows:

    ```
    Get-CimInstance Win32_Process -Filter "ProcessId = <pid>" | Select ProcessId, CommandLine
    ```

    Elsewhere, use `ps -o pid,command -p <pid>`.
  - **Ask the user before stopping them.** Never stop unrelated programs.

## 2. Stop
```
node .claude/skills/run-app/run.mjs stop [--backend-port=<p>] [--frontend-port=<p>]
```
- **What it stops:**
  - the process trees `run-app` started, so the Java backend and the shell, npm and Vite chain
  - anything still listening on the two ports, on IPv4 and IPv6 (Vite listens on `[::1]`)
- **Expected output:** `✓ stopped (ports 8080 and 5173 are free)`. The state file is removed.
- **Backend or frontend only:** there's no separate flag, so stopping one means freeing its port. Ask the user, and stop only the PIDs on that port with `taskkill /PID <pid> /T /F` on Windows or `kill <pid>` elsewhere.

## 3. Confirm and report
```
node .claude/skills/run-app/run.mjs status
```
Both lines should say `not answering` with `listening PIDs: none`. Tell the user:
- what was stopped, and on which ports
- that the ports are free
- how to start it again: `node .claude/skills/run-app/run.mjs start`, or the `run-app` skill

**If a port is still in use** (`✗ still listening on …`), run `status` again to see the PID, then report it. Windows sometimes needs a second or two to release a port, so retry `stop` once before escalating.

## Notes
- **Data is kept.** Stopping never deletes data. The H2 database stays in `backend/app/data/`, and logs stay in `.run/backend.log` and `.run/frontend.log`.
- **Builds.** A running backend locks `backend/app/target/*.jar` on Windows. Stop the app before `./mvnw clean ...`, or the clean fails.
- **Background tasks.** If the app was started as a Claude Code background task (for example `spring-boot:run` or `npm run dev`), stopping that task can leave the Java or Node child processes running. Use this skill afterwards to free the ports.
