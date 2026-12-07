# ADR 001: How the app gets LinkedIn job openings

- **Status:** Accepted
- **Date:** 2026-12-07
- **Issue:** #5. This shapes #7, the LinkedIn adapter.

## Context
The app's main goal is to track new LinkedIn job openings and filter them by when they were discovered: the last 1, 5 or 10 minutes. Source adapters (#6) poll on a schedule (#8), and each posting is stored once per (`source`, `externalId`).

What's available for LinkedIn as of December 2026:

1. **Official LinkedIn APIs.** There is no public job-*search* API. The Job Posting API is for ATS partners to *publish* jobs, and LinkedIn isn't accepting new partners for it.
2. **Job-alert emails.** Daily or weekly only, with no instant option.
3. **Third-party "LinkedIn Jobs" APIs.** Examples are SearchAPI, Coresignal, Bright Data and Apify. They're fresh, but paid per request and dependent on how each vendor collects the data.
4. **Manual import.** You paste a job URL.
5. **Browser automation.** The app drives a real browser through LinkedIn's normal job-search page and reads the results.

Each option was scored as follows:

| Option | Within LinkedIn's terms | Freshness | Effort | Cost |
|---|---|---|---|---|
| Official API | yes | n/a (no access) | n/a | n/a |
| Job-alert emails | yes | daily | medium | free |
| Third-party API | depends on the vendor | minutes | low | paid |
| Manual import | yes | when you add it | low | free |
| **Browser automation** | **no** (see Risks) | **minutes** | medium | free |

You rejected email alerts and chose browser automation, because it's the only free option fresh enough for the minute filters.

## Decision
### 1. Browser-driven LinkedIn search (automatic)
The `LINKEDIN` source adapter (#7) uses **Playwright for Java** with Chromium to run LinkedIn job searches and save the results.

- **Amended 2026-12-07: no sign-in in the app.** The app has no `linkedin-login` command and never opens a login page. It only uses a browser profile that is **already signed in**, which you sign in yourself, outside the app (backend README, "LinkedIn browser"). A signed-out session still pauses the source as `NEEDS_LOGIN`. Where the points below mention the setup command, read "sign the profile in again outside the app". The details are in [the scraper design](../design/linkedin-scraper.md).
- **Session:** the browser uses a **dedicated persistent profile** (for example `${JOBSEARCH_DATA_DIR}/browser/linkedin`, git-ignored).
  - You log in **once, by hand**, in a visible browser window opened by a setup command. The app never stores your LinkedIn password.
  - Polling then runs headless, reusing that profile's session.
- **Searches are configured as URLs in the app settings,** not built from database rows. You open LinkedIn's job search, set keywords, location and filters, and **copy the URL** into `linkedin.yml` (see "Settings" below). The adapter opens each URL as-is and reads only the **first page** of results.
- **Parsing:** for each job card, it reads:
  - the **LinkedIn job ID**, which becomes `externalId`, from the card's job link or data attribute; `url` is the canonical `https://www.linkedin.com/jobs/view/<id>/`
  - **title, company and location**
  - the "posted" text (for example "5 minutes ago"), converted to an approximate `postedAt` when it can be read

  Job detail pages are not opened, so it's one page load per query per poll. Cards that are already stored are skipped by the duplicate check (#8).
- **Polling rate (conservative by design):**
  - **every 10 minutes by default** (`poll-interval: PT10M`)
  - **minimum 5 minutes**; a lower setting is raised to 5 minutes
  - searches are run **one after another**, never in parallel, with a pause between them (`pause-between-searches`, default 5 seconds)
  - **at most 10 searches** (`max-searches`)
- **Stop, don't push through:** if LinkedIn shows a login page, a security checkpoint, a CAPTCHA or an unusual-activity warning, the adapter:
  1. stops polling that source, saving a status such as `NEEDS_ATTENTION` with the reason
  2. logs a warning
  3. leaves it to you to sign in again, or wait, through the setup command

  It **never** tries to solve CAPTCHAs, hide that it's automated, or rotate IP addresses or accounts.
- **No personal data collected:** it reads only job-card fields. It never touches profiles, messages or people data.
- **Settings (amended 2026-12-07):** every LinkedIn setting lives in **`backend/app/src/main/resources/linkedin.yml`**, under `jobsearch.sources.linkedin`, which `application.yml` imports.

  | Setting | Default | Meaning |
  |---|---|---|
  | `enabled` | `false` | turn on after signing in with `linkedin-login` |
  | `poll-interval` | `PT10M` | how often every search runs; minimum `PT5M` |
  | `pause-between-searches` | `PT5S` | gap between two searches in one poll |
  | `max-searches` | `10` | extra searches are ignored with a warning |
  | `searches[]` | none | `name` (unique) and `url` (a `linkedin.com/jobs/search` URL) |
  | `profile-dir`, `headless`, `navigation-timeout` | see #33 | browser settings |

  - **Overriding without a rebuild:** an edited copy at `./config/linkedin.yml` next to the running app overrides the bundled file. Environment variables also work, for example `JOBSEARCH_SOURCES_LINKEDIN_POLLINTERVAL=PT15M`.
  - **Startup sync:** at startup, the configured searches are **synced into the database**.
    - There is one `LINKEDIN` `job_source`, whose `poll_interval_seconds` comes from `poll-interval` and whose `enabled` flag comes from `enabled`.
    - There is one `search_query` per search, keyed by `name`, with the URL stored in a new `search_url` column.
    - A search removed from the settings is **disabled, not deleted**, so its postings keep their link.
  - **Why sync into the database:** the poller (#8), duplicate check and job links keep working unchanged.
  - **The settings file is the source of truth for LinkedIn.** Its source and queries are read-only in the API and UI.
- The browser is installed by the setup step and isn't bundled.

### 2. Manual import (fallback)
- **API:** an endpoint, part of #11, accepts a LinkedIn job URL plus title, company and location typed in by you. It extracts the job ID and saves the posting under the LinkedIn source with the same duplicate check. It doesn't fetch the page.
- **When it helps:** while the automatic source is paused or not set up.

### 3. Email goes out from the app, not in from LinkedIn
The app never reads LinkedIn's emails. Email works the other way round: the app **sends** notification emails about new openings, built from **its own database**. That means postings found by the browser search above, and later by any other source. This is a separate feature, tracked as its own issue. Points it needs to settle:
- **Trigger, as you chose:** a **digest on a schedule**. One email every N minutes or hours, configurable, listing everything new since the last digest. No email is sent when nothing is new.
- **Content:** new postings since the last email (title, company, location, link), grouped by source.
- **Sending:** SMTP through Spring Mail, with credentials only in environment variables. Only to recipients you configure.
- **Tracking:** what has already been emailed, so nothing is sent twice. Either a `notified_at` column on `job_posting` or a small log table.

### Rejected
- **Reading LinkedIn job-alert emails:** you rejected this. The app sends its own emails instead (section 3).
- **Official API:** not available.
- **Third-party API:** not adopted now because of cost. The adapter framework (#6) keeps it open as a separate `SourceType` (for example `LINKEDIN_API`) if browser polling proves unreliable.

## Risks
- **Terms of service.** LinkedIn's User Agreement forbids automated access, including bots and scraping of its pages. Using it this way can lead to **warnings, CAPTCHAs, or a temporary or permanent restriction of the LinkedIn account in use**.
  - This app is for one person's job search, and the polling limits above keep the volume close to normal manual browsing. That lowers the risk but doesn't remove it.
  - You accept this risk. Consider whether to use your main LinkedIn account.
- **Fragility.** LinkedIn changes its page markup often, and the selectors will break from time to time.
  - #7 must keep parsing in one class, test it against **saved, anonymised HTML snapshots** of a results page in `src/test/resources` (no live LinkedIn calls in CI), and report "page loaded but 0 cards parsed" as a warning.
- **Resources.** A headless Chromium uses roughly 200–400 MB while polling. It's launched for each poll and closed afterwards, rather than kept open.

## Consequences
- **The minute filters work for LinkedIn.**
  - `discoveredAt` is when a poll first saw the card. With 10-minute polling, a new LinkedIn posting appears within about 10 minutes of being listed.
  - The 1 and 5-minute filters therefore show the postings found by the most recent poll.
  - The UI (#16) should show when each source was last polled, so the filters can be read correctly.
- **#7's scope:**
  - Playwright browser management and a **`linkedin-login` setup command** that opens a visible browser on the persistent profile
  - opening the configured search URLs (#34 owns the settings and the startup sync into the database), and the results-page parser, with snapshot tests
  - pausing on checkpoints or login walls
  - enforcing the polling rate

  "Rate limits" in #7 means the 5-minute minimum interval, queries run one at a time, and backing off once a checkpoint is detected.
- **New dependency:** `com.microsoft.playwright:playwright` in the `service` module, plus a one-off browser install (`mvn exec:java -e -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="install chromium"`), to be documented in the backend README.
- **Schema:**
  - Pausing needs per-source status fields (`status`, `status_reason`), added in #36.
  - `last_polled_at` is tracked per search query (#8).
  - The configured search URL needs `search_query.search_url` and a unique `config_key`, both added in #34.
- **Privacy:** the browser profile holds your LinkedIn session cookies. It stays in the local, git-ignored data folder and must never be committed, shared or published in snapshots.

## References
- LinkedIn Job Posting API overview (partner-only, closed to new partners): https://learn.microsoft.com/en-us/linkedin/talent/job-postings/api/overview
- Job alerts on LinkedIn (daily or weekly): https://www.linkedin.com/help/linkedin/answer/a511279
- LinkedIn User Agreement, section on prohibited automated access: https://www.linkedin.com/legal/user-agreement
- Overview of third-party LinkedIn jobs APIs: https://coldiq.com/blog/best-linkedin-jobs-apis
- Playwright for Java: https://playwright.dev/java/
