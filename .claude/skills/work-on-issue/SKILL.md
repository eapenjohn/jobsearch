---
name: work-on-issue
description: Pick up a GitHub issue from eapenjohn/jobsearch and take it end to end — read the issue, check its dependencies, branch, implement using the backend-dev/frontend-dev/design skills, test, commit, push, and open a pull request that closes it. Use when asked to work on, implement, start, or fix an issue (e.g. "work on #8", "/work-on-issue 8", "pick the next issue").
argument-hint: "<issue-number> | next"
---

# Work on an issue

Argument: an issue number (`8`, `#8`), or `next` to pick the next ready issue.

## 1. Choose the issue
- **Number given:** `gh issue view <n> --json number,title,body,labels,milestone,state,assignees`
- **`next`:** list open issues (`gh issue list --state open --json number,title,milestone,labels,body --limit 100`). Pick the lowest-numbered issue in the earliest open milestone whose dependencies are all closed and that has no assignee. Tell the user which one you picked and why.
- If the issue is closed, or is already assigned to someone else, stop and ask the user before doing anything.

## 2. Check dependencies
- Read the `**Depends on:** #a, #b` line at the top of the issue body.
- For each dependency, run `gh issue view <dep> --json state,title`.
- If any dependency is still open, tell the user which ones and ask whether to go ahead anyway or switch to that dependency first. Don't silently build on missing foundations.

## 3. Plan
- Restate the goal, then go through the issue's **Tasks** checklist and **Acceptance criteria**.
- Read the code involved. Load the matching skill:
  - `backend` label → `backend-dev`
  - `frontend` label → `frontend-dev`
  - UI layout or style work → `design`
- For `spike` issues, the deliverable is a written decision, such as an ADR under `docs/adr/`, not code. Research it and present the options to the user before writing the decision down.
- If the issue is ambiguous or conflicts with what's already in the code, ask the user before writing code.

## 4. Branch
```
git checkout main && git pull --ff-only
git checkout -b issue-<n>-<short-kebab-title>
```
Assign the issue to yourself as the user: `gh issue edit <n> --add-assignee @me`.

## 5. Implement
- Work through the task checklist in order. Keep the change limited to this issue. Note any unrelated problems you find for a follow-up instead of fixing them here.
- Follow the conventions in the loaded skills and the repo: Maven modules dto → repository → service → controller → app, and the React app in `frontend/`.
- Add or update tests for every acceptance criterion.

## 6. Verify
- **Backend:** `cd backend && ./mvnw verify`
- **Frontend:** `cd frontend && npm run lint && npm run typecheck && npm test && npm run build`
- **UI changes:** use the `app-snapshot` skill and look at the screenshots.
- Check each acceptance criterion against the actual result. Report failures as they are. Don't open the PR with failing checks unless the user agrees, and then say so in the PR.

## 7. Commit, push, open the PR
- Use small, focused commits with messages like `<area>: <what>`, followed by a blank line, `Refs #<n>`, and the co-author trailer from the session instructions.
- `git push -u origin issue-<n>-<short-kebab-title>`
- `gh pr create --title "<issue title>" --body-file <file>`. The body contains:
  - `Closes #<n>`
  - a short summary of the change
  - the issue's acceptance criteria as a checklist, with each item ticked or explained
  - how it was tested
  - any follow-ups or decisions the reviewer should know about
  - the PR attribution line from the session instructions
- Never merge the PR yourself.

## 8. Report back
Give the user:
- the PR link
- what was done
- the test results
- any acceptance criteria not met
- the next ready issue (found the same way as for `next`)
