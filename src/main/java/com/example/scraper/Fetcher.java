package com.example.scraper;

import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Connection;
import org.jsoup.HttpStatusException;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Component
class Fetcher {

    private static final int MAX_RETRIES = 5;
    private static final long INITIAL_BACKOFF_MILLIS = 2_000;
    private static final long MIN_SLEEP_MILLIS = 1_000;
    private static final long MAX_SLEEP_MILLIS = 3_500;
    private static final long ADAPTIVE_MIN_SLEEP_MILLIS = 500;
    private static final long ADAPTIVE_MAX_SLEEP_MILLIS = 10_000;
    private static final long BOOK_LATENCY_MULTIPLIER = 10;
    private static final long IMAGE_LATENCY_MULTIPLIER = 5;
    private static final String IMAGE_ACCEPT = "image/avif,image/webp,image/apng,image/*,*/*;q=0.8";

    private final Connection session = Jsoup.newSession()
            .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36")
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8")
            .header("Accept-Language", "bg-BG,bg;q=0.9,en-US;q=0.8,en;q=0.7")
            .header("Upgrade-Insecure-Requests", "1")
            .timeout(30_000);

    private String previousUrl;

    @SneakyThrows
    synchronized Document fetch(String url) {
        Connection.Response response = execute(url, previousUrl, FetchType.LISTING);
        previousUrl = url;
        return parse(response);
    }

    synchronized Document fetchWithRetry(String url) {
        return fetchWithRetry(url, FetchType.LISTING);
    }

    synchronized Document fetchWithRetry(String url, FetchType type) {
        Connection.Response response = executeWithRetry(url, previousUrl, type);
        if (response == null) {
            return null;
        }
        previousUrl = url;
        return parse(response);
    }

    synchronized Connection.Response downloadWithRetry(String url, String referrer) {
        return executeWithRetry(url, referrer, FetchType.IMAGE);
    }

    private Connection.Response executeWithRetry(String url, String referrer, FetchType type) {
        long backoffMillis = INITIAL_BACKOFF_MILLIS;
        for (int retry = 1; ; retry++) {
            try {
                return execute(url, referrer, type);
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

    private Connection.Response execute(String url, String referrer, FetchType type) throws IOException {
        Connection request = session.newRequest(url);
        if (referrer != null) {
            request.referrer(referrer);
        }
        if (type == FetchType.IMAGE) {
            request.header("Accept", IMAGE_ACCEPT).ignoreContentType(true).maxBodySize(0);
        }

        long start = System.nanoTime();
        Connection.Response response = request.execute();
        response.bodyAsBytes(); // buffers the whole body, so the latency includes it and parse() can still read it
        long latencyMillis = Duration.ofNanos(System.nanoTime() - start).toMillis();

        long sleepMillis = sleepMillis(type, latencyMillis);
        log.info("Fetched {} in {} ms, sleeping {} ms", url, latencyMillis, sleepMillis);
        sleep(sleepMillis);
        return response;
    }

    @SneakyThrows
    private static Document parse(Connection.Response response) {
        return response.parse();
    }

    private static long sleepMillis(FetchType type, long latencyMillis) {
        if (type == FetchType.LISTING) {
            return ThreadLocalRandom.current().nextLong(MIN_SLEEP_MILLIS, MAX_SLEEP_MILLIS + 1);
        }
        long multiplier = type == FetchType.IMAGE ? IMAGE_LATENCY_MULTIPLIER : BOOK_LATENCY_MULTIPLIER;
        long base = Math.clamp(latencyMillis * multiplier, ADAPTIVE_MIN_SLEEP_MILLIS, ADAPTIVE_MAX_SLEEP_MILLIS);
        return base + ThreadLocalRandom.current().nextLong(base / 2 + 1);
    }

    @SneakyThrows
    private static void sleep(long millis) {
        Thread.sleep(millis);
    }
}
