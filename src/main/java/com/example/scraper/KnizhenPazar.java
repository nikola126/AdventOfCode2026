package com.example.scraper;

import com.example.scraper.dtos.Book;
import com.example.scraper.dtos.Category;
import com.example.scraper.dtos.Feature;
import com.example.scraper.dtos.Stand;
import com.example.scraper.entities.ImageEntity;
import com.example.scraper.entities.StandEntity;
import com.example.scraper.services.PersistenceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.time.DurationFormatUtils;
import org.jsoup.Connection;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class KnizhenPazar {

    private static final String STANDS_ROOT = "https://knizhen-pazar.net/stands";
    private static final String CATEGORIES_ROOT = "https://knizhen-pazar.net/published_books";
    private static final Pattern PRODUCT_ID = Pattern.compile("[?&]product_id=([^&#]+)");
    private static final Pattern IMAGE_SIZE = Pattern.compile("[?&]size=(\\d+)");

    private final PersistenceService persistenceService;
    private final Fetcher fetcher;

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
    public synchronized void scrapeAndSaveBooks(long standId, boolean downloadImages) {
        Optional<StandEntity> stand = persistenceService.findStand(standId);
        if (stand.isPresent()) {
            scrapeAndSaveBooks(stand.get(), downloadImages);
        }
    }

    List<Stand> scrapeStands() {
        Document scrapeRoot = fetcher.fetch(STANDS_ROOT);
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
                standList.add(Stand.fromLinkText(nameAndBookCount, url));
            }
        }

        log.info("Scraped {} stands in total from {}", standList.size(), STANDS_ROOT);
        return standList;
    }

    List<Category> scrapeCategories() {
        List<Category> categories = new ArrayList<>();

        Document document = fetcher.fetch(CATEGORIES_ROOT);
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
        Document page = fetcher.fetchWithRetry(bookUrl, FetchType.BOOK);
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

    private void scrapeAndSaveBooks(StandEntity stand, boolean downloadImages) {
        StopWatch stopWatch = new StopWatch();

        stopWatch.start();
        List<String> bookUrls = scrapeBookUrls(stand);
        stopWatch.stop();
        Duration urlsElapsed = Duration.ofNanos(stopWatch.lastTaskInfo().getTimeNanos());

        stopWatch.start();
        int savedCount = 0;
        int imageCount = 0;
        for (int i = 0; i < bookUrls.size(); i++) {
            log.info("Book {}/{} of stand {}", i + 1, bookUrls.size(), stand.getName());
            Book book = scrapeBook(bookUrls.get(i));
            if (book != null) {
                persistenceService.saveBook(book, stand.getId());
                savedCount++;
                if (downloadImages) {
                    imageCount += downloadImages(book);
                }
            }
        }
        stopWatch.stop();
        Duration totalElapsed = Duration.ofNanos(stopWatch.getTotalTimeNanos());

        int failedCount = bookUrls.size() - savedCount;
        String totalTime = toWords(totalElapsed);
        String urlsTime = toWords(urlsElapsed);
        log.info("Saved {} of {} books of stand {}, {} failed, {} images downloaded, in {} ({} collecting urls)", savedCount, bookUrls.size(), stand.getName(), failedCount, imageCount, totalTime, urlsTime);
    }

    private int downloadImages(Book book) {
        int downloadedCount = 0;
        for (ImageEntity image : persistenceService.findImagesToDownload(book.getSiteId())) {
            String imageUrl = image.getUrl();
            Connection.Response response = fetcher.downloadWithRetry(imageUrl, book.getUrl());
            if (response == null) {
                log.error("Could not download image {}", imageUrl);
                continue;
            }

            String contentType = response.contentType();
            byte[] bytes = response.bodyAsBytes();
            if (contentType == null || !contentType.startsWith("image/") || bytes.length == 0) {
                log.error("Not an image: {} ({}, {} bytes)", imageUrl, contentType, bytes.length);
                continue;
            }

            Matcher sizeMatcher = IMAGE_SIZE.matcher(imageUrl);
            if (sizeMatcher.find() && Long.parseLong(sizeMatcher.group(1)) != bytes.length) {
                log.warn("Image {} has {} bytes, its url says {}", imageUrl, bytes.length, sizeMatcher.group(1));
            }

            persistenceService.saveImageData(image.getId(), bytes, contentType);
            String size = FileUtils.byteCountToDisplaySize(bytes.length);
            log.info("Saved image {}: {}", imageUrl, size);
            downloadedCount++;
        }
        return downloadedCount;
    }

    private static String toWords(Duration duration) {
        return DurationFormatUtils.formatDurationWords(duration.toMillis(), true, true);
    }

    private List<String> scrapeBookUrls(StandEntity stand) {
        String pageUrl = stand.getUrl() + "?view=table";
        log.info("Scraping book urls of stand {} from {}", stand.getName(), pageUrl);

        Set<String> bookUrls = new LinkedHashSet<>();
        Set<String> visitedPages = new HashSet<>();
        int pageNumber = 0;

        while (pageUrl != null && visitedPages.add(pageUrl)) {
            pageNumber++;
            Document page = fetcher.fetchWithRetry(pageUrl);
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

}
