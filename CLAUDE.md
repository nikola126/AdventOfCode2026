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
  - `GET /api/stands/{id}/book-urls`: synchronous; pages through the stand (`?view=table`, following the next-page link) and returns its book URLs.
  - `POST /api/stands/{id}/books/scrape`: `202 Accepted` (`404` if the stand isn't in the DB), then in the background collects the stand's book URLs, scrapes each book (`scrapeBook`) and saves it right away (`PersistenceService.saveBook`), so a crash mid-stand keeps what was saved.
- Long lines (up to ~160 chars) are fine; don't wrap log calls or other statements just for length.
- `KnizhenPazar` scrapes the site into DTOs and saves them through `services.PersistenceService`, which upserts them into entities (one service for all entities, not one per entity).
- `KnizhenPazar`'s public methods are `synchronized` so overlapping API calls don't share the session/referrer or double the request rate; a second call waits for the first.
- Every fetch sleeps a random `MIN_SLEEP_MILLIS`–`MAX_SLEEP_MILLIS` (1–3.5 s) afterwards; book pages use the shorter `BOOK_MAX_SLEEP_MILLIS` (2 s). Stand-page and book-page fetches go through `fetchWithRetry`: up to 5 retries with 2 s backoff quadrupling each time, no retry on 404. A failed stand page ends that stand's pagination (keeping what it has); a failed or unexpected book page is skipped (`scrapeBook` returns `null`).
- Entities:
  - `StandEntity`: a seller's stand (online bookshop) on knizhen-pazar.net, with its name, URL and number of listed books.
  - `CategoryEntity`: a book category from the site's thematic menu. Two levels: top-level categories have no URL; each child category has a URL and points at its parent via `parent_id`.
  - `BookEntity`: a book page, upserted by `site_id` (the site's product id from the guest cart form), belonging to the stand it was scraped from (`stand_id`). ISBN is taken from the `ISBN` feature. `description` (`TEXT`, optional) is the `[data-description-content]` text inside `#product-description`, read with `wholeText()` to keep its line breaks.
    - Categories: many-to-many through `book_category`, matched by URL from the book's `Категория` feature links against `category.url`; categories not in the DB are logged and skipped, so scrape categories first.
    - `FeatureEntity` (table `feature`): one row per `dt`/`dd` pair on the book page; a re-scrape replaces a book's features.
    - `ImageEntity` (table `image`): one row per image URL, unique per book. A re-scrape matches images by URL (keeps existing rows, adds new, removes gone) instead of replacing them, so downloaded bytes survive.
    - `ImageDataEntity` (table `image_data`): the downloaded bytes (`bytea`), keyed by `image_id`, kept separate so loading images never loads bytes. Not filled yet; `ImageEntity` doesn't reference it, so fetch it explicitly.
- Don't fetch the live site; the user runs the scraper.
- DB: local PostgreSQL, schema `knizhen_pazar`. Credentials live in the gitignored `application-local.properties` (`local` is the default profile); don't commit it.
- **Liquibase owns the schema** (Hibernate only validates). Entity changes need a new plain SQL file under `db/changelog/changes/` plus a `changeSet` with `sqlFile` in `db.changelog-master.yaml`. Never edit an applied changeset.

#### Findings (first full stand run: 262/262 books saved, 0 failed, ~8 min)
- Book pages are served in ~30 ms (occasionally ~250 ms); the post-fetch sleep is ~98% of each book's time.
- At ~1.5 s per book, the largest stand (~48k books) would take ~20 h; the whole site, weeks. Request rate is the main lever.
- The site has no real `robots.txt` (it shows setup instructions), so no stated crawl delay or disallow rules; pick a polite rate ourselves.

#### Next steps
1. **Adaptive delay**: sleep based on the last response time (e.g. a multiple of latency) with a floor, replacing the fixed random range for book pages; keep the existing retry backoff for errors.
2. **Image bytes + hash**: download each image without bytes yet, store the bytes in `image_data` and a content hash (new column), skip downloads for images that already have data, and use the hash to detect duplicates/changes.
3. **Zip export**: an endpoint that streams a zip of saved books, organised either by stand or by category, with a folder per book holding its data (fields, features, description) and its images.
