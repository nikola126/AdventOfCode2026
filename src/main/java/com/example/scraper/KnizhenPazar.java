package com.example.scraper;

import com.example.scraper.dtos.Book;
import com.example.scraper.dtos.Category;
import com.example.scraper.dtos.Feature;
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
import org.springframework.util.StopWatch;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class KnizhenPazar {

    private static final String STANDS_ROOT = "https://knizhen-pazar.net/stands";
    private static final String CATEGORIES_ROOT = "https://knizhen-pazar.net/published_books";
    private static final int MAX_RETRIES = 5;
    private static final long INITIAL_BACKOFF_MILLIS = 2_000;
    private static final long MIN_SLEEP_MILLIS = 1_000;
    private static final long MAX_SLEEP_MILLIS = 3_500;
    private static final long BOOK_MAX_SLEEP_MILLIS = 2_000;
    private static final Pattern PRODUCT_ID = Pattern.compile("[?&]product_id=([^&#]+)");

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

    @Async
    public synchronized void scrapeAndSaveBooks(long standId) {
        persistenceService.findStand(standId).ifPresent(this::scrapeAndSaveBooks);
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

    Book scrapeBook(String bookUrl) {
        Document page = fetchWithRetry(bookUrl, MIN_SLEEP_MILLIS, BOOK_MAX_SLEEP_MILLIS);
        if (page == null) {
            log.error("Could not fetch book {}", bookUrl);
            return null;
        }

        Element productPage = page.getElementById("product-page");
        Element bookSection = productPage != null ? productPage.getElementsByTag("section").first() : null;
        if (bookSection == null) {
            log.error("No book section on {}", bookUrl);
            return null;
        }

        Element productGuestForm = page.getElementById("product-guest-cart");
        String actionPath = productGuestForm != null ? productGuestForm.attr("action") : ""; // action="/product_guest_cart?product_id=2988173"
        Matcher productIdMatcher = PRODUCT_ID.matcher(actionPath);
        if (!productIdMatcher.find()) {
            log.error("No product id in guest cart form action '{}' on {}", actionPath, bookUrl);
            return null;
        }
        String siteId = productIdMatcher.group(1);

        Elements fieldSets = bookSection.getElementsByTag("fieldset");

        if (fieldSets.size() < 2) {
            log.error("Expected at least 2 fieldsets, found {} on {}", fieldSets.size(), bookUrl);
            return null;
        }

        Element imageBox = fieldSets.get(0);
        Element detailsBox = fieldSets.get(1);

        // Collect Title and Subtitle
        Element titleElement = bookSection.getElementsByClass("m-0 text-center font-serif text-2xl text-brown-line").first();
        Element subtitleElement = bookSection.getElementsByClass("mt-2 text-center font-serif text-xl text-brown-line").first(); // could be null
        String title = titleElement != null ? titleElement.text() : null;
        String subtitle = subtitleElement != null ? subtitleElement.text() : null;

        if (title == null) {
            log.error("No title on {}", bookUrl);
            return null;
        }

        // Collect Description
        Element descriptionElement = detailsBox.getElementById("product-description");
        Element descriptionContent = descriptionElement != null ? descriptionElement.selectFirst("[data-description-content]") : null;
        String description = descriptionContent != null ? cleanDescription(descriptionContent.wholeText()) : null;

        // Collect Images
        List<String> imageUrls = new ArrayList<>();
        for (Element img : imageBox.getElementsByTag("img")) {
            String imageUrl = img.absUrl("src");
            if (!imageUrl.isEmpty()) {
                imageUrls.add(imageUrl);
            }
        }

        // Collect Features
        Element dl = detailsBox.getElementsByTag("dl").first();
        if (dl == null) {
            log.error("No feature list on {}", bookUrl);
            return null;
        }

        Elements dts = dl.getElementsByTag("dt");
        Elements dds = dl.getElementsByTag("dd");

        if (dts.isEmpty() || dts.size() != dds.size()) {
            log.error("Expected matching feature names and values, found {} names and {} values on {}", dts.size(), dds.size(), bookUrl);
            return null;
        }

        List<Feature> features = new ArrayList<>();
        Set<String> categoryUrls = new LinkedHashSet<>();
        String isbn = null;
        for (int i = 0; i < dts.size(); i++) {
            Element dt = dts.get(i);
            Element dd = dds.get(i);
            Element featureLink = dd.getElementsByTag("a").first();

            String featureName = dt.ownText().trim().replaceFirst(":$", "");
            String featureText = dd.text().trim();
            String featureUrl = featureLink != null && !featureLink.absUrl("href").isEmpty() ? featureLink.absUrl("href") : null;
            features.add(new Feature(featureName, featureText, featureUrl));

            if (featureName.equalsIgnoreCase("категория")) {
                for (Element categoryLink : dd.getElementsByTag("a")) {
                    String categoryUrl = categoryLink.absUrl("href");
                    if (!categoryUrl.isEmpty()) {
                        categoryUrls.add(categoryUrl);
                    }
                }
            } else if (featureName.equalsIgnoreCase("isbn")) {
                isbn = featureText;
            }
        }

        Book book = new Book(title, subtitle, siteId, bookUrl, isbn, description, List.copyOf(categoryUrls), features, imageUrls);
        log.info("Scraped book {} ({}) from {}: {} features, {} categories, {} images, description {}", title, siteId, bookUrl, features.size(), categoryUrls.size(), imageUrls.size(), description != null ? description.length() + " chars" : "none");
        return book;
    }

    private String cleanDescription(String raw) {
        String text = raw.lines().map(String::stripTrailing).collect(Collectors.joining("\n")).strip();
        return text.isEmpty() ? null : text;
    }

    private void scrapeAndSaveBooks(StandEntity stand) {
        StopWatch stopWatch = new StopWatch();

        stopWatch.start();
        List<String> bookUrls = scrapeBookUrls(stand);
        stopWatch.stop();
        Duration urlsElapsed = Duration.ofNanos(stopWatch.lastTaskInfo().getTimeNanos());

        stopWatch.start();
        int savedCount = 0;
        for (int i = 0; i < bookUrls.size(); i++) {
            log.info("Book {}/{} of stand {}", i + 1, bookUrls.size(), stand.getName());
            Book book = scrapeBook(bookUrls.get(i));
            if (book != null) {
                persistenceService.saveBook(book, stand.getId());
                savedCount++;
            }
        }
        stopWatch.stop();
        Duration totalElapsed = Duration.ofNanos(stopWatch.getTotalTimeNanos());

        log.info("Saved {} of {} books of stand {}, {} failed, in {} min ({} min collecting urls)", savedCount, bookUrls.size(), stand.getName(), bookUrls.size() - savedCount, toMinutesRoundedUp(totalElapsed), toMinutesRoundedUp(urlsElapsed));
    }

    private static long toMinutesRoundedUp(Duration duration) {
        return Math.ceilDiv(duration.toNanos(), Duration.ofMinutes(1).toNanos());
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

            Elements bookTables = page.select(".table-_tbl.tbl--css");
            if (bookTables.isEmpty()) {
                log.warn("No book table on page {} of stand {}: {}", pageNumber, stand.getName(), pageUrl);
                break;
            }

            int pageBookCount = 0;
            for (Element bookTable : bookTables) {
                for (Element bookLink : bookTable.select(".prl__title a")) {
                    String bookUrl = bookLink.absUrl("href");
                    if (bookUrl.isEmpty()) {
                        log.warn("Book link without a usable href on page {} of stand {}: {}", pageNumber, stand.getName(), bookLink);
                        continue;
                    }
                    bookUrls.add(bookUrl);
                    pageBookCount++;
                }
            }
            log.info("Page {} of stand {}: {} books in {} tables, {} in total", pageNumber, stand.getName(), pageBookCount, bookTables.size(), bookUrls.size());

            pageUrl = nextPageUrl(page);
        }

        log.info("Scraped {} book urls from {} pages of stand {}, {} expected", bookUrls.size(), pageNumber, stand.getName(), stand.getBookCount());
        return List.copyOf(bookUrls);
    }

    private String nextPageUrl(Document page) {
        // Pagination cannot be trusted, so just follow the next page link
        Element nextPageLink = page.selectFirst("[role=navigation] .p__right a");
        return nextPageLink == null ? null : nextPageLink.absUrl("href");
    }

    private Document fetchWithRetry(String url) {
        return fetchWithRetry(url, MIN_SLEEP_MILLIS, MAX_SLEEP_MILLIS);
    }

    private Document fetchWithRetry(String url, long minSleepMillis, long maxSleepMillis) {
        long backoffMillis = INITIAL_BACKOFF_MILLIS;
        for (int retry = 1; ; retry++) {
            try {
                return fetch(url, minSleepMillis, maxSleepMillis);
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

    private Document fetch(String url) {
        return fetch(url, MIN_SLEEP_MILLIS, MAX_SLEEP_MILLIS);
    }

    @SneakyThrows
    private Document fetch(String url, long minSleepMillis, long maxSleepMillis) {
        long start = System.nanoTime();
        Connection request = session.newRequest(url);
        if (previousUrl != null) {
            request.referrer(previousUrl);
        }
        Document document = request.get();
        previousUrl = url;
        log.info("Fetched {} in {} ms", url, Duration.ofNanos(System.nanoTime() - start).toMillis());
        sleep(ThreadLocalRandom.current().nextLong(minSleepMillis, maxSleepMillis + 1));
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
