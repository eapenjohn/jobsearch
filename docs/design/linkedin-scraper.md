# Design: fetching jobs from a LinkedIn search URL by scraping the page

- **Status:** Draft
- **Date:** 2026-12-07
- **Implements:** [ADR 001](../adr/001-linkedin-source.md) (why browser automation), issue #53 (populate the database from LinkedIn)
- **Code:** `backend/service/src/main/kotlin/com/jobsearch/service/source/linkedin/`

ADR 001 decided *that* the app reads LinkedIn by driving a real browser. This document describes *how*: what
happens between "a search URL in `linkedin.yml`" and "rows in `job_posting`", and the rules each step follows.

## 1. Goal and scope

**Input: the search URLs from the config.** The scraper never builds a URL itself. Each search is a LinkedIn
job-search URL you copy from the browser's address bar into `searches[]` under `jobsearch.sources.linkedin`:

```yaml
jobsearch:
  sources:
    linkedin:
      searches:
        - name: kotlin-berlin        # unique; identifies the search
          url: https://www.linkedin.com/jobs/search/?keywords=kotlin&location=Berlin&sortBy=DD
```

- **Where the config lives:** the bundled `backend/app/src/main/resources/linkedin.yml` ships with no searches.
  Your own searches go in the git-ignored `backend/app/config/linkedin.yml`, which overrides it, or in environment
  variables such as `JOBSEARCH_SOURCES_LINKEDIN_SEARCHES_0_URL`.
- **Validated at startup:** `https`, host `www.linkedin.com`, path `/jobs/search` or `/jobs/search-results`, at most
  2048 characters, and a unique `name` made of lowercase letters, digits and `-`. At most `max-searches` are used.
- **How it reaches the scraper:** at startup, `LinkedInSettingsSync` copies each search into a `search_query` row,
  keyed by `name`, with the URL in `search_url`. The adapter reads `query.searchUrl` and opens it exactly as written
  (section 4.3). To change a search, edit the config and restart. A search removed from the config is disabled,
  not deleted.

**Output:** one `FetchedJob` per job card on the first results page, which the existing poller de-duplicates on
(`source`, `externalId`) and stores with `discoveredAt = now`.

| In scope | Out of scope |
|---|---|
| The first results page of each configured URL | Pagination (`&start=25`, …) |
| Card fields: job ID, title, company, location, "posted" time | Opening job detail pages, descriptions, salaries |
| Reusing an already signed-in browser session | Signing in to LinkedIn; entering or storing credentials |
| Detecting a signed-out session, checkpoints, empty and unrecognised pages | Solving CAPTCHAs, stealth, proxies, multiple accounts |
| Rate limiting and pausing the source | Reading profiles, people or messages |

## 2. Components

```mermaid
flowchart LR
    yml["linkedin.yml<br/>searches[name, url]"] -->|startup| sync[LinkedInSettingsSync]
    sync --> db[("job_source LINKEDIN<br/>search_query.search_url")]
    sched[PollingScheduler] --> poll[JobPollingService]
    db --> poll
    poll -->|"fetch(query)"| adapter[LinkedInJobSourceAdapter]
    adapter --> loader[BrowserPageLoader]
    loader --> browser["LinkedInBrowser<br/>persistent Chromium profile"]
    browser -->|"HTML + final URL"| loader
    adapter --> parser[LinkedInResultsParser]
    parser -->|"kind + FetchedJob[]"| adapter
    adapter -->|"signed out / checkpoint"| status[SourceStatusService.pause]
    adapter -->|"FetchedJob[]"| poll
    poll -->|"dedupe + save"| postings[("job_posting")]
```

| Component | Responsibility | Talks to LinkedIn? |
|---|---|---|
| `LinkedInSettingsSync` | Syncs `searches[]` into one `LINKEDIN` source and one `search_query` per name, URL in `search_url` | no |
| `JobPollingService` (existing) | Picks due queries, calls the adapter outside a transaction, de-duplicates, saves | no |
| `LinkedInJobSourceAdapter` | Orchestrates one search: guards, rate limit, load, parse, react to the page kind | no (through the loader) |
| `LinkedInPageLoader` / `BrowserPageLoader` | Navigates to the URL and returns `LoadedPage(html, finalUrl)` | **yes, the only class that does** |
| `LinkedInBrowser` | Opens the already signed-in persistent Chromium profile per call, closes it afterwards | yes |
| `LinkedInResultsParser` | Pure function `parse(html, url, now)` → `LinkedInParseResult(kind, jobs, skippedCards)` | no |

Keeping network access in one small interface (`LinkedInPageLoader`) and parsing in a pure function is what makes
the whole pipeline testable without LinkedIn.

## 3. One search, step by step

```mermaid
sequenceDiagram
    participant P as JobPollingService
    participant A as LinkedInJobSourceAdapter
    participant L as BrowserPageLoader
    participant B as Chromium (profile)
    participant X as LinkedInResultsParser
    P->>A: fetch(query, lastPolledAt)
    A->>A: source still ACTIVE? last poll ≥ 5 min ago? search_url set?
    A->>A: sleep until pause-between-searches has passed
    A->>L: load(search_url)
    L->>B: launch profile, navigate(url)
    L->>B: wait for READY selector (cards | no-results | signed out | checkpoint), max navigation-timeout
    L->>B: scroll the results list to render lazy cards (see 4.2)
    B-->>L: page.content(), page.url()
    L-->>A: LoadedPage(html, finalUrl)
    A->>X: parse(html, finalUrl, now)
    X-->>A: kind, jobs, skippedCards
    alt LOGIN_WALL / CHECKPOINT
        A->>A: SourceStatusService.pause(...) and throw
    else RESULTS / NO_RESULTS / UNKNOWN
        A-->>P: jobs (possibly empty, with a warning for UNKNOWN)
    end
    P->>P: one transaction: skip known (LINKEDIN, externalId), insert new, set last_polled_at
```

## 4. Loading the page

### 4.1 Browser session
- **Already signed-in session.** The scraper reuses an existing browser profile (`browser.profile-dir`, default
  `${jobsearch.data-dir}/browser/linkedin`) that is already signed in to LinkedIn. The app has no sign-in step: it
  never opens a login page, and never enters, stores or sees credentials. It only uses the session cookies already
  in that profile, headless.
- **Launched per poll and closed afterwards** (about 200–400 MB while open, nothing between polls). Calls are
  `@Synchronized`, because Chromium allows one browser per profile folder.
- **Plain Playwright Chromium.** No user-agent spoofing, stealth plugins or fingerprint tricks (ADR 001).
- Chromium is installed explicitly once; `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1` stops silent downloads at runtime.

### 4.2 When is the page "ready"?
LinkedIn's search page is a single-page app: `navigate()` returns before the cards exist. The loader waits for the
**first** of these selectors, then captures the DOM:

| Selector (from `LinkedInResultsParser.Selectors`) | Means |
|---|---|
| `JOB_LINK` `a[href*=/jobs/view/]` | results rendered |
| `NO_RESULTS` | empty search |
| `LOGIN_FORM` | session not signed in (auth wall) |
| `CHECKPOINT` | CAPTCHA or security challenge |

If none appears within `navigation-timeout` (30 s), the loader still returns whatever loaded, and the parser reports
`UNKNOWN`. It never throws for "slow page", so the warning path is the same as "markup changed".

Only timeouts are tolerated here. Any other browser error, such as an invalid selector, fails the load, so a broken
selector can't pass silently as a slow page. The selectors must be valid browser CSS as well as jsoup CSS: for
example, attribute values containing `/` are quoted (`a[href*='/jobs/view/']`).

**Lazy cards.** In the signed-in layout the result list is virtualised: all ~25 `<li data-occludable-job-id>`
elements exist, but only the first 7–10 have content until they're scrolled into view. Unscrolled, they would be
`skippedCards`. So when job cards are shown, the loader (`BrowserPageLoader.scrollResultsList`):
1. finds the first scrollable results list container (`Selectors.RESULTS_LIST`: `.jobs-search-results-list`,
   `.scaffold-layout__list`, then `main`), falling back to the document;
2. scrolls it down one viewport at a time, pausing 400 ms per step, until the bottom or **at most 10 steps**;
3. then calls `page.content()`.

This is the same thing a person does when reading the page, stays one page load per search, and is bounded. The
guest layout renders all cards at once, so the step is a no-op there.

### 4.3 Accepted URL shapes
`LinkedInProperties` validates that each URL is `https://www.linkedin.com/jobs/search/?…` or the newer
`/jobs/search-results/?…`. The adapter opens it **as-is**: it never rewrites keywords, filters or paging.

Recommendations for URLs, documented in `linkedin.yml` rather than enforced:
- `sortBy=DD` (Most recent), so the first page holds the newest postings;
- `f_TPR=r86400` (past 24 hours) or shorter, so the page isn't filled with old postings.

## 5. Parsing the page

`LinkedInResultsParser` uses jsoup on the captured HTML. All selectors live in one `Selectors` object, so a
LinkedIn markup change is a one-place fix plus a new fixture.

### 5.1 Classify the page first
Order matters:
1. **`LOGIN_WALL`** (the session is no longer signed in): the final URL matches `/login`, `/authwall`, `/signup`,
   or a sign-in form is present and no job links are. Checked first because LinkedIn's sign-in form posts to
   `/checkpoint/lg/login-submit`. The scraper only detects this page; it never fills in the form.
2. **`CHECKPOINT`**: final URL under `/checkpoint/` or `/captcha/`, or a CAPTCHA iframe / challenge form.
3. Otherwise look for cards. At least one parsed → **`RESULTS`**; none and the no-results banner → **`NO_RESULTS`**;
   none and no banner → **`UNKNOWN`**.

### 5.2 Find the cards
- Prefer elements carrying an ID: `[data-job-id]`, `[data-occludable-job-id]`, `[data-entity-urn*=jobPosting]`,
  keeping only the outermost one when they nest.
- Otherwise, the nearest `<li>` around each `a[href*=/jobs/view/]`.

### 5.3 Fields from each card (first match wins)

| `FetchedJob` field | Source, in order | Required |
|---|---|---|
| `externalId` | `data-job-id` → `data-occludable-job-id` → `urn:li:jobPosting:<id>` → `/jobs/view/<id>` in a link | **yes** (card skipped otherwise) |
| `url` | built: `https://www.linkedin.com/jobs/view/<id>/`; no tracking parameters kept | yes |
| `title` | title-class elements → link `aria-label` → link text; " with verification" suffix removed | **yes** (counted in `skippedCards`) |
| `company` | subtitle / primary-description / company-name elements | no |
| `location` | location / metadata-item / lockup caption elements | no |
| `postedAt` | relative text ("5 minutes ago", "Reposted 2 days ago", "just now") → `<time datetime>` date at 00:00 UTC | no |
| `description` | not read (would need a detail page) | no |

Whitespace is collapsed. Duplicate IDs on one page keep the first card.

### 5.4 Time semantics
- `postedAt` is **approximate** (LinkedIn rounds: "1 hour ago" can mean 60–119 minutes) and only used for display.
- The "last 1 / 5 / 10 minutes" filters use **`discoveredAt`**, set by the poller the first time it stores the
  (`LINKEDIN`, `externalId`) pair. A repost with the same job ID is not new; one with a new ID is.

## 6. Rate limits and politeness

### 6.1 Why rate limits
The limits keep the app's traffic to LinkedIn close to one person browsing by hand:

1. **Protecting the account.** Automated access is against LinkedIn's User Agreement (ADR 001, Risks). LinkedIn
   spots bots mostly by behaviour: many page loads, loads in bursts, the same rhythm around the clock. If it notices,
   it shows CAPTCHAs and security checks first, and can then restrict or ban the account.
2. **No tight retry loops.** A failed search is retried once, then waits a full interval. A signed-out page or security
   check pauses the source until you deal with it. Without this, a broken session or a CAPTCHA would be hit again
   every few seconds, which is what turns a warning into a restriction.
3. **Local resources.** Each poll starts Chromium (about 200–400 MB). Serial searches and spaced polls stop the app
   from running several browsers at once or holding the memory permanently.

The 5-minute floor also applies to a manual "Poll now", so clicking it repeatedly can't get around the limit.

**Cost: freshness.** A new posting reaches the app within about one poll interval (10 minutes by default, 5 at the
fastest). The "last 1 / 5 minutes" filters therefore show what the most recent poll found, not jobs posted on
LinkedIn in the last minute.

### 6.2 Rules

| Rule | Where | Value |
|---|---|---|
| Interval between polls of one search | `poll-interval`, `LinkedInProperties` | default 10 min, raised to at least 5 min |
| Hard floor, also for manual "Poll now" | adapter `MIN_INTERVAL` check on `query.lastPolledAt` | 5 min |
| Searches run one at a time | poller lock + `@Synchronized` browser | always |
| Gap between two page loads | `pause-between-searches` | 5 s |
| Number of searches | `max-searches` | 10; extras ignored with a warning |
| Retries per search | adapter `loadWithRetry` | one retry after 5 s, then the poll fails for that search |
| Pages per search | design | 1 (no pagination, no detail pages) |

Worst case with defaults: 10 page loads every 10 minutes, about one a minute, which is in the range of normal
manual browsing.

## 7. Failures

| Situation | Detected by | Result |
|---|---|---|
| Session no longer signed in (cookies expired) | parser `LOGIN_WALL` | source → `NEEDS_LOGIN` with a reason; remaining searches skipped. The app does not sign in: restore a signed-in session in the profile outside the app, then resume the source |
| CAPTCHA / security check | parser `CHECKPOINT` | source → `PAUSED_CHECKPOINT`; nothing retried until you resume it |
| Markup changed, cards not found | parser `UNKNOWN` | warning naming `LinkedInResultsParser.Selectors`; empty result; source stays active |
| Some cards without a title | `skippedCards > 0` | warning with the count; the other cards are saved |
| Network error, timeout, browser crash | exception in `loader.load` | one retry; then the poller logs it and marks the query polled (no tight loop) |
| Chromium not installed | `LinkedInBrowser.launch` | `IllegalStateException` with the install command |
| `search_url` missing | adapter | exception: "set it in linkedin.yml" |

The adapter re-reads the source status before every search, so once one search pauses the source, the others in
the same poll do nothing.

**Repeated `UNKNOWN`:** after 3 consecutive polls of a search returning `UNKNOWN`, the adapter logs at `ERROR` once
and shows a warning on the Sources page, so a broken parser isn't silent for days. The warning is the source's
`statusReason`, set by `SourceStatusService.warn` while the source stays `ACTIVE` and keeps polling. It's cleared
once the searches' pages are recognised again. The counter is kept in memory per search, so there's no schema
change. A warning never overwrites the reason a source was paused for.

**Minimum interval:** the 5-minute floor is measured from the last time the adapter actually loaded that search,
kept in memory. It falls back to `last_polled_at` after a restart. `last_polled_at` alone isn't enough, because the
poller also updates it when the adapter skips a search, which would push the next real load further out.
