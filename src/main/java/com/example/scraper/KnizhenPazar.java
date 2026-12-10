package com.example.scraper;

import com.example.scraper.dtos.Category;
import com.example.scraper.dtos.Stand;
import com.example.scraper.entities.StandEntity;
import com.example.scraper.services.PersistenceService;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Connection;
import org.jsoup.HttpStatusException;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Component
@RequiredArgsConstructor
public class KnizhenPazar {

    private static final String STANDS_ROOT = "https://knizhen-pazar.net/stands";
    private static final String CATEGORIES_ROOT = "https://knizhen-pazar.net/published_books";
    private static final int MAX_RETRIES = 5;
    private static final long INITIAL_BACKOFF_MILLIS = 2_000;

    private final PersistenceService persistenceService;

    private final Connection session = Jsoup.newSession()
            .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36")
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8")
            .header("Accept-Language", "bg-BG,bg;q=0.9,en-US;q=0.8,en;q=0.7")
            .header("Upgrade-Insecure-Requests", "1")
            .timeout(30_000);

    private String previousUrl;

    @Async
    public synchronized void scrapeAndSaveStands() {
        persistenceService.saveStands(scrapeStands());
    }

    @Async
    public synchronized void scrapeAndSaveCategories() {
        persistenceService.saveCategories(scrapeCategories());
    }

    public synchronized Optional<List<String>> scrapeBookUrls(long standId) {
        return persistenceService.findStand(standId).map(this::scrapeBookUrls);
    }

    List<Stand> scrapeStands() {
        Document scrapeRoot = fetch(STANDS_ROOT);
        Element tabsElement = scrapeRoot.getElementsByClass("tabs-_t t--classic").first();
        Elements sections = tabsElement.getElementsByTag("section");
        log.info("Found {} sections on {}", sections.size(), STANDS_ROOT);

        List<Stand> standList = new ArrayList<>();

        for (Element section : sections) {
            Element ol = section.getElementsByTag("ol").first();
            Elements links = ol.getElementsByTag("a");
            log.info("Found {} links in section {}", links.size(), section.id());

            for (Element link : links) {
                String url = link.absUrl("href");
                String nameAndBookCount = link.ownText().trim(); // Книжна вселена (48 398)
                standList.add(toStand(nameAndBookCount, url));
            }
        }

        log.info("Scraped {} stands in total from {}", standList.size(), STANDS_ROOT);
        return standList;
    }

    List<Category> scrapeCategories() {
        List<Category> categories = new ArrayList<>();

        Document document = fetch(CATEGORIES_ROOT);
        Element menuFixed = document.getElementById("js_menu_fixed");

        Element fixedOl = menuFixed.getElementsByTag("ol").first();
        Element thematicSection = fixedOl.getElementsByTag("section").first();
        Element ol = thematicSection.getElementsByTag("ol").first();
        log.info("Found {} parent categories on {}", ol.children().size(), CATEGORIES_ROOT);

        int categoryCount = 0;
        for (Element li : ol.children()) {
            Element h2 = li.getElementsByTag("h2").last();
            Element b = h2.getElementsByClass("b").first();

            String parentCategoryName = b.ownText().trim();
            categories.add(new Category(parentCategoryName, null, null));

            Elements items = li.getElementsByClass("men__item");
            log.info("  {} ({} categories)", parentCategoryName, items.size());

            for (Element item : items) {
                Element a = item.getElementsByTag("a").first();
                String categoryUrl = a.absUrl("href");
                String categoryName = a.ownText().trim();
                log.info("    {} -> {}", categoryName, categoryUrl);
                categories.add(new Category(categoryName, categoryUrl, parentCategoryName));
                categoryCount++;
            }
        }

        log.info("Scraped {} categories in total from {}", categoryCount, CATEGORIES_ROOT);
        return categories;
    }

    private List<String> scrapeBookUrls(StandEntity stand) {
        String pageUrl = stand.getUrl() + "?view=table";
        log.info("Scraping book urls of stand {} from {}", stand.getName(), pageUrl);

        Set<String> bookUrls = new LinkedHashSet<>();
        Set<String> visitedPages = new HashSet<>();
        int pageNumber = 0;

        while (pageUrl != null && visitedPages.add(pageUrl)) {
            pageNumber++;
            Document page = fetchWithRetry(pageUrl);
            if (page == null) {
                break;
            }

            Element bookTable = page.selectFirst(".table-_tbl.tbl--css");
            if (bookTable == null) {
                log.warn("No book table on page {} of stand {}: {}", pageNumber, stand.getName(), pageUrl);
                break;
            }

            int pageBookCount = 0;
            for (Element bookLink : bookTable.select(".prl__title a")) {
                bookUrls.add(bookLink.absUrl("href"));
                pageBookCount++;
            }
            log.info("Page {} of stand {}: {} books, {} in total", pageNumber, stand.getName(), pageBookCount, bookUrls.size());

            pageUrl = nextPageUrl(page);
        }

        log.info("Scraped {} book urls from {} pages of stand {}, {} expected",
                bookUrls.size(), pageNumber, stand.getName(), stand.getBookCount());
        return List.copyOf(bookUrls);
    }

    private String nextPageUrl(Document page) {
        // Pagination cannot be trusted, so just follow the next page link
        Element nextPageLink = page.selectFirst("[role=navigation] .p__right a");
        return nextPageLink == null ? null : nextPageLink.absUrl("href");
    }

    private Document fetchWithRetry(String url) {
        long backoffMillis = INITIAL_BACKOFF_MILLIS;
        for (int retry = 1; ; retry++) {
            try {
                return fetch(url);
            } catch (Exception e) {
                if (e instanceof HttpStatusException status && status.getStatusCode() == 404) {
                    log.warn("Not found: {}", url);
                    return null;
                }
                if (retry > MAX_RETRIES) {
                    log.error("Giving up on {} after {} retries", url, MAX_RETRIES, e);
                    return null;
                }
                log.warn("Fetching {} failed: {}. Retry {}/{} in {} s", url, e, retry, MAX_RETRIES, backoffMillis / 1000);
                sleep(backoffMillis);
                backoffMillis *= 4;
            }
        }
    }

    @SneakyThrows
    private Document fetch(String url) {
        log.info("Fetching {}", url);
        long start = System.nanoTime();
        Connection request = session.newRequest(url);
        if (previousUrl != null) {
            request.referrer(previousUrl);
        }
        Document document = request.get();
        previousUrl = url;
        log.info("Fetched {} in {} ms", url, (System.nanoTime() - start) / 1_000_000);
        sleep(ThreadLocalRandom.current().nextLong(1500, 3501));
        return document;
    }

    @SneakyThrows
    private void sleep(long millis) {
        Thread.sleep(millis);
    }

    private Stand toStand(String nameAndBookCount, String url) {
        int open = nameAndBookCount.lastIndexOf('(');
        if (open < 0) {
            return new Stand(nameAndBookCount, url, null);
        }
        String name = nameAndBookCount.substring(0, open).trim();
        String digits = nameAndBookCount.substring(open).replaceAll("\\D", "");
        Integer bookCount = digits.isEmpty() ? null : Integer.valueOf(digits);
        return new Stand(name, url, bookCount);
    }
}
