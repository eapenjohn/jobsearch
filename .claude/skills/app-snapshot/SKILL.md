---
name: app-snapshot
description: Take screenshots (snapshots) of the running jobsearch application at desktop and mobile sizes, in light and dark mode, and save them to the snapshots/ folder. Use when asked to snapshot/screenshot the app, verify a UI change visually, or compare before/after.
---

# App snapshot

Captures screenshots of the running app with Playwright.

## Steps
1. **Make sure the app is running.** Check the project's README or `package.json` scripts for the dev command and port (default assumption: `http://localhost:3000`). If it is not running, start it in the background and wait until the URL responds.
2. **Decide which pages to capture.** Use the pages the user named; otherwise capture the home page plus any routes touched by the current change.
3. **Run the snapshot script:**
   ```
   node .claude/skills/app-snapshot/snapshot.mjs <baseUrl> <path1> [path2 ...]
   ```
   Example: `node .claude/skills/app-snapshot/snapshot.mjs http://localhost:3000 / /jobs /applications`

   If Playwright is not installed, install it first: `npm i -D playwright && npx playwright install chromium`.
4. **Review the output.** Screenshots land in `snapshots/<timestamp>/` named `<page>-<viewport>-<theme>.png`. Open the relevant images with the Read tool and check for layout breaks, overflow, missing content, or console errors (the script prints them).
5. **Report** the folder path, which pages were captured, and any problems seen. Don't claim a page looks correct without having viewed its image.

## Notes
- `snapshots/` is for local review; it is git-ignored.
- For before/after comparisons, run once before the change and once after, then compare matching filenames.
- Pages behind login: set `SNAPSHOT_STORAGE_STATE` to a Playwright storage-state JSON file with a logged-in session.
