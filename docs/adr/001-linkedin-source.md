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

- **Session:** the browser uses a **dedicated persistent profile** (for example `${JOBSEARCH_DATA_DIR}/browser/linkedin`, git-ignored).
  - You log in **once, by hand**, in a visible browser window opened by a setup command. The app never stores your LinkedIn password.
  - Polling then runs headless, reusing that profile's session.
- **One search per `SearchQuery`:** the adapter opens LinkedIn's normal job-search URL, built from the query:
  - `keywords` and `location`
  - the remote filter when `remote = true`
  - sorted by **most recent**
  - restricted to roughly the last day (`f_TPR`)

  It reads only the **first page** of results.
- **Parsing:** for each job card, it reads:
  - the **LinkedIn job ID**, which becomes `externalId`, from the card's job link or data attribute; `url` is the canonical `https://www.linkedin.com/jobs/view/<id>/`
  - **title, company and location**
  - the "posted" text (for example "5 minutes ago"), converted to an approximate `postedAt` when it can be read

  Job detail pages are not opened, so it's one page load per query per poll. Cards that are already stored are skipped by the duplicate check (#8).
- **Polling rate (conservative by design):**
  - **every 10 minutes per source by default** (`poll_interval_seconds = 600`)
  - **minimum 5 minutes**, enforced by the adapter even if the source is set lower
  - queries are run **one after another**, never in parallel, with a pause of a few seconds between them
  - **at most 10 enabled LinkedIn queries**
- **Stop, don't push through:** if LinkedIn shows a login page, a security checkpoint, a CAPTCHA or an unusual-activity warning, the adapter:
  1. stops polling that source, saving a status such as `NEEDS_ATTENTION` with the reason
  2. logs a warning
  3. leaves it to you to sign in again, or wait, through the setup command

  It **never** tries to solve CAPTCHAs, hide that it's automated, or rotate IP addresses or accounts.
- **No personal data collected:** it reads only job-card fields. It never touches profiles, messages or people data.
- **Configuration:** profile path, headless flag, timeouts and the query limit go under `jobsearch.sources.linkedin.*` in `application.yml`. The browser is installed by the setup step and isn't bundled.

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
  - the search URL builder and the results-page parser, with snapshot tests
  - pausing on checkpoints or login walls
  - enforcing the polling rate

  "Rate limits" in #7 means the 5-minute minimum interval, queries run one at a time, and backing off once a checkpoint is detected.
- **New dependency:** `com.microsoft.playwright:playwright` in the `service` module, plus a one-off browser install (`mvn exec:java -e -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="install chromium"`), to be documented in the backend README.
- **Schema:** pausing needs per-source status fields (`status`, `status_reason`, `last_polled_at`). These come in a migration in #8, which already plans `last_polled_at`.
- **Privacy:** the browser profile holds your LinkedIn session cookies. It stays in the local, git-ignored data folder and must never be committed, shared or published in snapshots.

## References
- LinkedIn Job Posting API overview (partner-only, closed to new partners): https://learn.microsoft.com/en-us/linkedin/talent/job-postings/api/overview
- Job alerts on LinkedIn (daily or weekly): https://www.linkedin.com/help/linkedin/answer/a511279
- LinkedIn User Agreement, section on prohibited automated access: https://www.linkedin.com/legal/user-agreement
- Overview of third-party LinkedIn jobs APIs: https://coldiq.com/blog/best-linkedin-jobs-apis
- Playwright for Java: https://playwright.dev/java/
