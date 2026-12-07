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
