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

One Maven module holding two unrelated programs that share the pom (Spring Boot 3.5 parent, Lombok, jsoup, commons-io/lang3/codec/csv, zip4j):

### `com.example.adventofcode`: Advent of Code solutions (plain Java, no Spring)
- `AdventOfCode.main` instantiates `DayN` classes; each day's constructor runs `partOne()` / `partTwo()` and prints the answers.
- Inputs are read via a **relative path** `./src/main/resources/dayN.txt`, so the working directory must be the project root.
- Puzzle inputs `src/main/resources/day*.txt` are gitignored (not to be shared). Don't commit them.
- Commit convention: `Day N Part M Complete`.

### `com.example.scraper`: knizhen-pazar.net scraper (Spring Boot + PostgreSQL + Liquibase)
Scrapes the Bulgarian used-book site knizhen-pazar.net (stands = sellers' online shops, categories, books with features and images) into a local database, and exports it as zipped CSVs with images.

#### API (`controllers.ScraperController`, port 8080)
Long-running calls return `202 Accepted` and run in the background (`@Async`); progress and errors are only in the logs.
- `GET /api/stands`: stands from the DB.
- `POST /api/stands/scrape`, `POST /api/categories/scrape`: scrape the stand list / category menu. Scrape categories before books.
- `GET /api/stands/{id}/book-urls`: synchronous; returns a stand's book URLs.
- `POST /api/stands/{id}/books/scrape[?images=true]`: scrape and save every book of a stand, optionally downloading its images.
- `POST /api/stands/{id}/export[?password=...]`, `POST /api/categories/{id}/export[?password=...]`: write a zip export (a category includes its subcategories).

#### Components
- `KnizhenPazar`: what to fetch and how to read the pages into DTOs. Saves each book (and its images) right away, so a crash or cancel keeps what was saved, and a re-run skips images that already have data.
- `Fetcher`: all HTTP. One jsoup session with a browser-like referrer chain, retries with backoff (no retry on 404), and a polite sleep after every request: random 1–3.5 s for listing pages, adaptive (a multiple of the response time, 0.5–10 s) for book pages and images.
- `services.PersistenceService`: the one service for all DB reads and upserts.
- `services.ExportService`: builds the export zip (see below).
- Public methods of `KnizhenPazar` and `Fetcher` are `synchronized`, so overlapping calls queue up instead of sharing the session or doubling the request rate.

#### Data model
- `stand`, `category` (two levels: parents without URL, children with URL and `parent_id`), `book` (upserted by the site's product id `site_id`, belongs to a stand, many-to-many with categories).
- `feature`: one row per name/value pair on a book page; replaced on re-scrape.
- `image`: one row per image URL per book, plus download metadata (`sha256`, `content_type`, `downloaded_at`, `null` = not downloaded). URLs end in `?size=<bytes>`, which acts as a version, so the full URL identifies the content and a changed image gets a new row.
- `image_data`: the image bytes (`bytea`), kept in a separate table so loading images never loads bytes.

#### Export
- Written to `exports/<name>_<timestamp>.zip` (gitignored; `.zip.part` while in progress): `books.csv` (one row per book), `features.csv` (one row per feature, linked by `site_id`), `images/<site_id>/<original file name>`.
- CSVs target Excel: `;` separator, UTF-8 with BOM. The user's Excel defaults to `,` and needs a manual import; that's accepted, keep `;`.
- Optional password: AES-256 (opens in 7-Zip/WinRAR, not Windows Explorer). Zip encryption covers file contents only; entry names (site ids, image file names) stay visible, which is accepted.
- Reads books in batches and image bytes one at a time, so memory stays flat for large stands.

#### Rules
- Don't fetch the live site; the user runs the scraper.
- DB: local PostgreSQL, schema `knizhen_pazar`. Credentials live in the gitignored `application-local.properties` (`local` is the default profile); don't commit it.
- **Liquibase owns the schema** (Hibernate only validates). Entity changes need a new plain SQL file under `db/changelog/changes/` plus a `changeSet` with `sqlFile` in `db.changelog-master.yaml`. Never edit an applied changeset.
- Code style: plain methods and loops (no lambdas, `Callable`/functional-interface parameters or inline function arguments in new code); compute derived log arguments into local variables first; long lines (up to ~160 chars) are fine, don't wrap just for length.

#### Findings
- Pages are served in ~50 ms, images in ~75–140 ms; the sleep dominates each request's time, so request rate is the main lever.
- Measured: ~1.5 s per book without images, ~1.9 s with (before images got their lower multiplier). The largest stand (~48k books) takes most of a day; the whole site, weeks.
- Images are ~20–50 KB, and their byte count has always matched the URL's `size`.
- The site has no real `robots.txt`, so no stated crawl delay or disallow rules; we pick a polite rate ourselves.

#### Next steps
1. **Shutdown handling** (deferred): currently a shutdown waits for the running scrape (Spring waits up to 30 s, then the interrupt is swallowed as a failed fetch), so stopping needs a second "Stop" in IntelliJ. Fix: stop scrape loops between books on `ContextClosedEvent`, and stop retrying in `Fetcher` on `InterruptedException`.
