# LinkedIn page fixtures

Hand-written, **anonymised** HTML modelled on LinkedIn's job-search pages (ADR 001, #53). They contain no real
names, profile links, tracking ids or cookies. Job ids, titles and companies are made up.

| File | Models |
|---|---|
| `results-guest.html` | signed-out results list (`base-card` markup, `data-entity-urn`) |
| `results-signed-in.html` | signed-in two-pane results (`data-occludable-job-id`, `job-card-container`) |
| `no-results.html` | a search with no matches |
| `login-wall.html` | the sign-in page / auth wall |
| `checkpoint.html` | a security check with a CAPTCHA frame |
| `results-lazy.html` | signed-in virtualised list: 25 cards, filled by a script only once scrolled into view |
| `unrecognised.html` | a loaded page with no job cards and no known banner (a layout change) |

When LinkedIn changes its markup: save a real results page from your own signed-in browser, **remove all
personal data**, add it here, and update `LinkedInResultsParser.Selectors` until the tests pass.
