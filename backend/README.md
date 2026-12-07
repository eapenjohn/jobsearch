# jobsearch backend

Kotlin and Spring Boot 4 backend, built with Maven as a multi-module project.

## Modules

```
app ──► controller ──► service ──► repository
                 │           └───► dto
                 └───► dto
```

| Module | Artifact | Responsibility |
|---|---|---|
| `dto` | `jobsearch-dto` | Request and response data classes. No Spring or JPA dependencies. |
| `repository` | `jobsearch-repository` | JPA entities and Spring Data repositories. Depends on no internal module. |
| `service` | `jobsearch-service` | Business logic, job source adapters and scheduling. |
| `controller` | `jobsearch-controller` | REST controllers. Uses DTOs only, never entities. |
| `app` | `jobsearch-app` | `@SpringBootApplication` entry point and `application.yml`. Packages everything into a runnable jar. |

Dependencies only point downward. A lower layer must never depend on a higher one.

Packages follow the pattern `com.jobsearch.<module>`. The app scans `com.jobsearch`, so beans in any module are picked up.

## Prerequisites
- JDK 17 or newer, on `PATH` or set as `JAVA_HOME`
- No Maven install needed, because the wrapper (`mvnw` / `mvnw.cmd`) downloads Maven 3.9.16

## Build and test
Run these from `backend/`:

```bash
./mvnw clean verify          # compile and test all modules
```

On Windows, use `mvnw.cmd` instead of `./mvnw`.

## Run
```bash
./mvnw install -DskipTests   # install the modules so the app module can resolve them
./mvnw -pl app spring-boot:run
```

Or run the packaged jar:

```bash
java -jar app/target/jobsearch-app-0.1.0-SNAPSHOT.jar
```

The app listens on **http://localhost:8080**. To check that it's running:

```bash
curl http://localhost:8080/actuator/health   # {"status":"UP",...}
```

## Settings
All settings, including the LinkedIn searches and poll interval in `app/src/main/resources/linkedin.yml` and how to override them, are described in the [root README](../README.md#2-settings).

## LinkedIn browser
The LinkedIn source drives a Chromium browser with [Playwright for Java](https://playwright.dev/java/) (pinned in `service/pom.xml`). See [ADR 001](../docs/adr/001-linkedin-source.md).

### 1. Install the browser (once)
Run from `backend/`, after `./mvnw install -DskipTests`:

```bash
./mvnw -pl service exec:java -e -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="install chromium"
```

This downloads the Chromium build that matches the pinned Playwright version into Playwright's cache (`%LOCALAPPDATA%\ms-playwright` on Windows, `~/.cache/ms-playwright` on Linux, `~/Library/Caches/ms-playwright` on macOS). Run it again after upgrading Playwright. The app never downloads a browser on its own. Without one it still starts, and only the LinkedIn browser fails, with a message that names this command.

### 2. Sign in once with `linkedin-login`
```bash
./mvnw -pl app spring-boot:run -Dspring-boot.run.arguments=--linkedin-login
# or, with the packaged jar:
java -jar app/target/jobsearch-app-0.1.0-SNAPSHOT.jar --linkedin-login
```

- A **visible** Chromium window opens at the LinkedIn login page, using the app's browser profile.
- Sign in there by hand, including any two-step check. The app never asks for, sees or stores your password.
- Once a LinkedIn page such as your feed opens, the window closes and the command exits with code `0`. If you close the window first, or don't sign in within 10 minutes (`login-timeout`), it exits with code `1`.
- It starts no web server and no polling, so it can run next to a running app. Stop the app first, though, if it's already using the browser (polling), because a profile can only be open in one browser at a time.
- Run it again whenever LinkedIn signs you out.

Later polls open the same profile headless, so they reuse the session.

### Settings (`app/src/main/resources/linkedin.yml`, under `jobsearch.sources.linkedin.browser`)
| Setting | Default | What it does |
|---|---|---|
| `profile-dir` | `${jobsearch.data-dir}/browser/linkedin` | Persistent browser profile |
| `headless` | `true` | Polls run without a window. `linkedin-login` is always visible. |
| `navigation-timeout` | `PT30S` | Timeout for each page load |
| `login-url` | `https://www.linkedin.com/login` | Page `linkedin-login` opens |
| `login-success-url` | LinkedIn feed, jobs, network or profile pages (regex) | When `linkedin-login` treats the sign-in as done |
| `login-timeout` | `PT10M` | How long `linkedin-login` waits |

> 🔒 **The profile folder holds your LinkedIn session cookies.** Anyone with a copy can use your LinkedIn account. It sits under the git-ignored data folder: never commit, share, upload or screenshot it. To sign out completely, stop the app and delete the folder.

### Tests
`LinkedInBrowserTest` drives a real headless Chromium against local `file://` pages only, never linkedin.com and with no network. It is skipped, not failed, when the browser isn't installed. The real LinkedIn sign-in can only be checked by hand, with step 2.

## Database
The app stores its data in a **local H2 database file**, so it survives restarts. **Flyway** manages the schema.

| Setting | Value |
|---|---|
| Location | `<working dir>/data/jobsearch.mv.db`. That's `backend/app/data/` when you use `spring-boot:run`. Override it with the `JOBSEARCH_DATA_DIR` environment variable. |
| JDBC URL | `jdbc:h2:file:./data/jobsearch;AUTO_SERVER=TRUE` |
| Credentials | user `sa`, empty password |
| Migrations | `repository/src/main/resources/db/migration` (`V<n>__<description>.sql`) |

`data/` is git-ignored. Hibernate runs with `ddl-auto=validate`, so every schema change must go in a new migration. Never edit a migration that has already been applied.

### H2 console (dev only)
Run with the `dev` profile:

```bash
./mvnw -pl app spring-boot:run -Dspring-boot.run.profiles=dev
```

Then open **http://localhost:8080/h2-console** and connect with the JDBC URL and credentials above. The console is off in every other profile.

### Reset or back up
- **Back up:** stop the app, then copy the `data/` folder.
- **Reset:** stop the app, then delete the `data/` folder. Flyway recreates the schema on the next start.

### Tests
Tests use the `test` profile (`app/src/test/resources/application-test.yml`). Each Spring context gets a fresh in-memory database (`jdbc:h2:mem:test-<uuid>`).
