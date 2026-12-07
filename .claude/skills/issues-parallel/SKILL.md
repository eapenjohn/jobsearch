---
name: issues-parallel
description: Work on several GitHub issues from eapenjohn/jobsearch at the same time. Independent issues are handed to parallel sub-agents, each in its own git worktree, branch, ports and data folder, and each follows the /issue workflow to open its own PR. Dependent issues run in later waves, stacked on their dependency's branch. Afterwards, the combined result is trial-merged and verified. Accepts the same arguments as /issue (e.g. "33,34,36", "10-12", "next 3"). Use when asked to handle, work on or implement issues simultaneously, in parallel, or concurrently.
argument-hint: "<n,m,...> | <a-b> | next <count>"
---

# Work on issues in parallel

This skill orchestrates. The per-issue work is the `/issue` workflow in `.claude/skills/issue/SKILL.md`, steps 3a–3e. Read it first. This skill only adds what's needed to run several issues at once safely.

## 1. Parse and load
- **Argument:** parse it like `/issue`, step 1. `next <count>` picks up to `<count>` ready issues, the way `/issue next` picks one.
- **Load and table:** load every issue (`gh issue view`) and show the table from `/issue`, step 2: issue, title, state, dependencies, ready or blocked.
- **Skip:** issues that are closed, assigned to someone else, or blocked by an open issue *outside* the batch, unless the user says otherwise. Ask the user, as `/issue` does.
- **Spike issues** (label `spike`) need the user's decisions, so **never hand them to a sub-agent**. Do them yourself, one at a time, before or after the parallel waves.

## 2. Plan the waves
1. **Build the dependency graph** from each issue's `**Depends on:**` line.
2. **Split into waves:**
   - **Wave 1** holds issues whose dependencies are all closed.
   - **Wave N+1** holds issues whose remaining dependencies are all in waves 1 to N. They are **stacked**: branched from their dependency's branch, with the PR based on it.
   - If an issue depends on two batch issues, stack it on one and say so in its PR. Merging the other into its branch is left for when both are merged.
3. **Limit concurrency to at most 4 agents per wave.** Split bigger waves.
4. **Plan shared resources up front**, so parallel branches don't collide:

   | Resource | Rule |
   |---|---|
   | Flyway migrations | Find the highest `V<n>__` on `main` (`backend/repository/src/main/resources/db/migration`). **Assign each issue that needs a migration its own version** in issue order: V3, V4, and so on. |
   | Backend port | Agent *k* uses `8081 + k`. Run with `--server.port=<port>`. Port 8080 may be the user's running app. |
   | Frontend port | Agent *k* uses `5174 + k`. Run with `npm run dev -- --port <port>` and `BACKEND_URL=http://localhost:<backend port>`. |
   | Data folder | `JOBSEARCH_DATA_DIR=<scratchpad>/parallel/issue-<n>/data` |
   | Snapshot output | `<scratchpad>/parallel/issue-<n>/snaps` |
   | Shared files | Enums (`SourceType`, `JobSourceType`), `application.yml`, `linkedin.yml`, `.gitignore`, `docs/github-issues.md`, the READMEs, `AppRoutes.tsx`. Tell each agent to **keep edits to these small and additive**: add, don't rewrite or reorder. Put new settings in new keys or files where possible. List in the prompt which other issues in the wave touch the same area. |

5. **Show the plan and wait for the user's OK.** Show the waves, which PRs are stacked, the assigned migration versions and ports, and any likely overlaps. Then start.

## 3. Run a wave
- **Launch one sub-agent per issue in the wave, in one message**, so they run in parallel.
  - Use the `Agent` tool with `subagent_type: "general-purpose"` and `isolation: "worktree"`.
  - Give each a short `description`, for example "Issue 34: LinkedIn settings sync".
  - Set no `model` or `effort` unless the user asked for them.
- **The prompt must stand alone,** because the agent starts with no memory of this conversation. Include:
  1. the repo (`eapenjohn/jobsearch`) and the **issue number and title**, plus the instruction to read the issue with `gh issue view <n>` and to follow `.claude/skills/issue/SKILL.md` steps **3a–3e** for this single issue
  2. the **base branch**: `main`, or the dependency's branch for a stacked issue. Include the branch name `issue-<n>-<short-kebab-title>` and, if stacked, the PR it's stacked on
  3. the **assigned resources**: migration version, backend port, frontend port, data folder, snapshot folder
  4. the **other issues in the same wave** and which shared files they may touch, plus the rule to keep shared-file edits small and additive
  5. the environment details:
     - JDK 17 at `C:\Program Files\Java\jdk-17`, so set `JAVA_HOME` for `./mvnw`
     - Git Bash needs `MSYS_NO_PATHCONV=1` for snapshot paths that start with `/`
     - pushing works through Git Credential Manager
     - the `gh` token can create PRs and issues but **can't merge**
  6. the rules:
     - **never merge** PRs, and **never** push to `main`. Every change goes through its PR, and the user approves merges.
     - **UI snapshots only when the PR changes app code**, using the path rules in `/issue` step 3d. When needed, run the backend (`dev` profile) and the frontend on the assigned ports and capture the frontend pages. Otherwise the PR says "None: no app code changed".
     - tests, H2 and API images are only extra evidence
     - **stop the app processes you started** before finishing
     - if the issue is ambiguous or needs a product decision, **stop and report the question** instead of guessing, because you can't ask the user
  7. what to **report back**: the PR URL, the branch, build and test results with counts, each acceptance criterion and whether it was met, the files changed (especially shared files and migrations), open questions, and follow-ups
- **While a wave runs,** don't start dependent waves. Answer the user's questions with the status so far, without guessing results. A notification arrives as each agent finishes.
- **If an agent reports a question or failure,** stop the issues that depend on it. Bring the question to the user, then resume that issue with `SendMessage` to the same agent, or a new agent.

## 4. After each wave: integration check
Parallel branches can each pass their tests and still break together.
1. Fetch, then create a throwaway branch from `main`, for example `tmp-parallel-check`, and **merge every PR branch from this wave**, plus earlier waves not yet merged, in issue order.
2. **On conflicts:**
   - **Trivial** conflicts, such as two additions to the same list or settings block: fix them **on the later issue's branch**. Merge the earlier branch into it, resolve, run the checks, and push. Note this in its PR, for example "Merged #X's branch to resolve a conflict in `SourceType.kt`. Merge #X first."
   - **Real** conflicts, where both change the same logic: stop and report them to the user with the files involved.
3. **Run the full checks on the combined code:** `cd backend && ./mvnw clean verify`, and the frontend checks when `frontend/` changed.
4. Delete the throwaway branch, and never push it.
5. Only then start the next wave. Stacked issues branch from their dependency's **updated** branch.

## 5. Report back
- **Summary table:** issue, PR, base branch (stacked or not), status (done / partial / blocked / skipped), test counts, and acceptance criteria met.
- **Integration result:** the combined build and tests, and any conflicts resolved, with where.
- **Merge order:** stacked PRs follow their bases. Independent PRs can go in any order unless an integration fix requires an order. List the migration versions so they're applied in order.
- **Open questions** from agents, follow-ups, and the next ready issues (as in `/issue next`).

Merging still happens only when the user asks, using `/issue`, step 5. For stacked PRs, merge the base first, then retarget.

## Notes
- **Worktrees:** worktree isolation gives each agent its own checkout, so `git checkout` in one agent never disturbs another or the user's working copy. Worktrees left unchanged are cleaned up automatically. Remove leftover worktrees under the scratchpad with `git worktree remove --force <path>` (Windows long paths: `Remove-Item -LiteralPath "\\?\<path>" -Recurse -Force`), then `git worktree prune`.
- **Cost:** each agent starts cold and rebuilds context. Use this skill for **3 or more independent issues**. For one or two, `/issue` in the main session is cheaper.
- **Snapshots:** `publish.mjs` commits to the shared `pr-snapshots` branch, so two agents pushing at the same moment can race. If a publish fails with a non-fast-forward error, run it again.
