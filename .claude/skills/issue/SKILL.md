---
name: issue
description: Work on one or more GitHub issues from eapenjohn/jobsearch end to end — read each issue, check dependencies, branch, implement using the backend-dev/frontend-dev/design skills, test, commit, push, and open a pull request that closes it. Accepts a single issue, a range (3-5), a comma-separated list (1,4,7), a mix (1-3,7), or "next". Use when asked to work on, implement, start, or fix issues (e.g. "/issue 8", "/issue 2-4", "/issue 1,5,9", "work on #8", "pick the next issue").
argument-hint: "<n> | <a-b> | <a,b,c> | <a-b,c> | next"
---

# Work on issues

## 1. Parse the argument
Expand the argument into a list of issue numbers:

| Input | Meaning |
|---|---|
| `8` or `#8` | issue 8 |
| `3-5` | issues 3, 4, 5 (inclusive; `#3-#5` also accepted) |
| `1,4,7` | issues 1, 4, 7 (spaces allowed: `1, 4, 7`) |
| `1-3,7,10-11` | mix of ranges and singles → 1, 2, 3, 7, 10, 11 |
| `next` | the next ready issue (see below) |

Rules:
- Remove duplicates and sort ascending.
- Reject reversed ranges (`5-3`) and non-numeric tokens. Ask the user to fix the input instead of guessing.
- If the list has more than 5 issues, confirm with the user before starting.

**`next`:** list open issues (`gh issue list --state open --json number,title,milestone,labels,body,assignees --limit 100`). Pick the lowest-numbered unassigned issue in the earliest open milestone whose dependencies are all closed. Tell the user which one you picked and why.

## 2. Load and check every issue first
For each number, run `gh issue view <n> --json number,title,body,labels,milestone,state,assignees`. Then, before writing any code, show a short table: issue, title, state, dependencies, ready or blocked.

- **Closed, or assigned to someone else:** skip it and say so.
- **Dependencies:** read the `**Depends on:** #a, #b` line at the top of each body.
  - A dependency that is closed, or is also in this batch, is fine.
  - A dependency that is open and *not* in this batch blocks the issue. Ask the user whether to add the dependency to the batch, proceed anyway, or skip the issue.
- **Order:** sort the batch so dependencies come before the issues that need them (topological order, with ties broken by issue number).

## 3. For each issue, in order

### a. Plan
- Restate the goal, then go through the issue's **Tasks** checklist and **Acceptance criteria**.
- Read the code involved. Load the matching skill:
  - `backend` label → `backend-dev`
  - `frontend` label → `frontend-dev`
  - UI layout or style work → `design`
- For `spike` issues, the deliverable is a written decision, such as an ADR under `docs/adr/`, not code. Present the options to the user before writing the decision down.
- If the issue is ambiguous or conflicts with what's already in the code, ask the user before writing code.

### b. Branch
- **Base branch:** usually `main` (`git checkout main && git pull --ff-only`). If the issue depends on another issue in this batch whose PR isn't merged yet, branch from *that issue's branch* instead. This stacks the PRs.
- `git checkout -b issue-<n>-<short-kebab-title>`
- Assign the issue to yourself as the user: `gh issue edit <n> --add-assignee @me`

### c. Implement
- Work through the task checklist. Keep the change limited to this issue. Note any unrelated problems for a follow-up instead of fixing them here.
- Follow the repo conventions: Maven modules dto → repository → service → controller → app, and the React app in `frontend/`.
- Add or update tests for every acceptance criterion.

### d. Verify
- **Backend:** `cd backend && ./mvnw verify`
- **Frontend:** `cd frontend && npm run lint && npm run typecheck && npm test && npm run build`
- **UI snapshots: only when the PR changes the app's code.**
  - First list the changed files: `git diff --name-only main...HEAD` (or against the PR's base branch).
  - **Snapshots are required** when any change affects how the running app behaves or looks:
    - production source: `backend/*/src/main/**` and `frontend/src/**`, but not `*.test.*` or `frontend/src/test/**`
    - database migrations: `backend/**/db/migration/**`
    - app configuration: `backend/app/src/main/resources/**` (`application*.yml`, `linkedin.yml`), `frontend/vite.config.ts`, `frontend/index.html`, `frontend/public/**`
    - build and dependency changes to the app: `backend/**/pom.xml`, `frontend/package.json`, `frontend/package-lock.json`
  - **No snapshots** for anything else: docs (`*.md`, `docs/**`), Claude Code skills and tooling (`.claude/**`), tests only, `.gitignore` and `.gitattributes`, CI config.
    - Don't run the app for these.
    - Write `## Snapshots` followed by "None: no app code changed (only <docs/skills/tests/…>)" in the PR.
  - **When snapshots are required,** use the `app-snapshot` skill:
    - Run the backend in the `dev` profile **and the frontend**.
    - Capture the **frontend UI**:
      - the pages affected by the change, at both viewports and both themes
      - if the code changes no page (backend logic, migrations, config), the main pages `/`, `/applied` and `/sources`, at desktop in light at minimum, and say so in the PR
    - **Optionally** add extra evidence: the API's JSON, H2 query results or a test report. These add to the UI shots and never replace them.
    - Review every image, including the privacy check.
    - Publish with `publish.mjs <OUTPUT_DIR> issue-<n>-<short-kebab-title>` and keep the printed `## Snapshots` block for the PR body.
    - Stop the app processes you started.
- Check each acceptance criterion against the actual result. Report failures as they are.

### e. Commit, push, open the PR
- Use small, focused commits with messages like `<area>: <what>`, followed by a blank line, `Refs #<n>`, and the co-author trailer from the session instructions.
- `git push -u origin issue-<n>-<short-kebab-title>`
- `gh pr create --base <base-branch> --title "<issue title>" --body-file <file>`. The body contains:
  - `Closes #<n>`
  - a summary of the change
  - the acceptance criteria as a checklist, with each item ticked or explained
  - how it was tested
  - `## Snapshots`: the block from `publish.mjs` with embedded images when app code changed, otherwise "None: no app code changed (…)"
  - follow-ups
  - the PR attribution line from the session instructions
  - for a stacked PR, the line "Stacked on #<pr> — merge that first."
- **Always open a PR and wait for merge approval.** Every change goes through a PR, including skills, docs and config. Never commit straight to `main`. After opening the PR, stop and report the link. Merge only when the user explicitly approves that PR (see step 5).

### f. If something goes wrong
If checks fail and you can't fix them, or the issue needs a decision from the user, **stop the batch**. Report what's finished, what's blocked and why, and what's still to do. Don't carry on to issues that depend on the failed one. Unrelated later issues can continue if the user agrees.

## 4. Report back
After the batch, give the user:
- a summary table: issue → PR link, status (done / partial / skipped / blocked), and test results
- any acceptance criteria not met
- the merge order for stacked PRs
- the next ready issue (found the same way as for `next`)

## 5. Merging (only when the user asks)
1. Check that the PR is open and mergeable: `gh pr view <pr> --json state,mergeable`.
   - For stacked PRs, merge the base PR first. Then retarget the next one with `gh pr edit <next> --base main`.
2. Merge with a merge commit:
   - First try `gh pr merge <pr> --merge`.
   - If the token isn't allowed to merge, merge locally and push instead. GitHub then marks the PR as merged.
     ```
     git checkout main && git pull --ff-only
     git merge --no-ff <branch> -m "Merge pull request #<pr> from eapenjohn/<branch>" -m "<PR title>"
     git push origin main
     ```
3. **Close every linked issue.** For each issue listed as `Closes #<n>` in the PR body:
   - Check it: `gh issue view <n> --json state`.
   - If it's still open, close it: `gh issue close <n> --reason completed --comment "Completed in #<pr>."`
   - Don't rely on the automatic close.
4. Check that the PR shows `MERGED` and that every linked issue shows `CLOSED`.
5. Report the merge commit, the closed issues, and the issues that are now unblocked.
