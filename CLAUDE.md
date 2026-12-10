# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Commands

Maven wrapper, Java 21 target. `JAVA_HOME` is not set globally; JDKs live under `C:\Users\Nikola\.jdks\` (e.g. `openjdk-25.0.2`), so set it first:

```powershell
$env:JAVA_HOME = "C:\Users\Nikola\.jdks\openjdk-25.0.2"
.\mvnw.cmd -q compile
```

There is no test suite (`src/test` does not exist) and no linter configured. The `spring-boot-maven-plugin` is not in the pom, so the apps are normally run from the IDE (IntelliJ) via their `main` methods.

## Architecture

One Maven module holding two unrelated programs that share the pom (Spring Boot 3.5 parent, Lombok, jsoup):

### `com.example.adventofcode`: Advent of Code solutions (plain Java, no Spring)
- `AdventOfCode.main` instantiates `DayN` classes; each day's constructor runs `partOne()` / `partTwo()` and prints the answers.
- Inputs are read via a **relative path** `./src/main/resources/dayN.txt`, so the working directory must be the project root.
- Puzzle inputs `src/main/resources/day*.txt` are gitignored (not to be shared). Don't commit them.
- Commit convention: `Day N Part M Complete`.

### `com.example.scraper`: knizhen-pazar.net scraper (Spring Boot + PostgreSQL + Liquibase)
- `ScraperApplication` is a separate `@SpringBootApplication` scanning only `com.example.scraper`; it starts a web server (port 8080, `@EnableAsync`) and does nothing until called.
- `controllers.ScraperController` is a thin API over `KnizhenPazar` (plus reads via `PersistenceService`):
  - `GET /api/stands`: stands from the DB.
  - `POST /api/stands/scrape`, `POST /api/categories/scrape`: return `202 Accepted`; scrape and save run in the background (`@Async`), so progress and errors are only in the logs.
  - `GET /api/stands/{id}/book-urls`: synchronous; pages through the stand (`?view=table`, following the next-page link) and returns its book URLs. Not persisted yet.
- `KnizhenPazar` scrapes the site into DTOs and saves them through `services.PersistenceService`, which upserts them into entities (one service for all entities, not one per entity).
- `KnizhenPazar`'s public methods are `synchronized` so overlapping API calls don't share the session/referrer or double the request rate; a second call waits for the first.
- Every fetch sleeps 1.5–3.5 s afterwards. Book-page fetches go through `fetchWithRetry`: up to 5 retries with 2 s backoff quadrupling each time, no retry on 404; on giving up the stand's scrape stops and keeps what it has.
- Entities:
  - `StandEntity`: a seller's stand (online bookshop) on knizhen-pazar.net, with its name, URL and number of listed books.
  - `CategoryEntity`: a book category from the site's thematic menu. Two levels: top-level categories have no URL; each child category has a URL and points at its parent via `parent_id`.
- Don't fetch the live site; the user runs the scraper.
- DB: local PostgreSQL, schema `knizhen_pazar`. Credentials live in the gitignored `application-local.properties` (`local` is the default profile); don't commit it.
- **Liquibase owns the schema** (Hibernate only validates). Entity changes need a new plain SQL file under `db/changelog/changes/` plus a `changeSet` with `sqlFile` in `db.changelog-master.yaml`. Never edit an applied changeset.
