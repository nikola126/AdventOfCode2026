package com.example.scraper;

import com.example.scraper.dtos.Category;
import com.example.scraper.dtos.Stand;
import com.example.scraper.services.PersistenceService;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Component
@RequiredArgsConstructor
public class KnizhenPazar {

    private static final String STANDS_ROOT = "https://knizhen-pazar.net/stands";
    private static final String CATEGORIES_ROOT = "https://knizhen-pazar.net/published_books";

    private final PersistenceService persistenceService;

    private final Connection session = Jsoup.newSession()
            .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36")
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8")
            .header("Accept-Language", "bg-BG,bg;q=0.9,en-US;q=0.8,en;q=0.7")
            .header("Upgrade-Insecure-Requests", "1")
            .timeout(30_000);

    private String previousUrl;

    public void run() {
        List<Stand> stands = scrapeStands();
        persistenceService.saveStands(stands);

        List<Category> categories = scrapeCategories();
        persistenceService.saveCategories(categories);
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
        Thread.sleep(ThreadLocalRandom.current().nextLong(1500, 3501));
        return document;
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
