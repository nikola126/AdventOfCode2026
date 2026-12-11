package com.example.scraper.controllers;

import com.example.scraper.KnizhenPazar;
import com.example.scraper.entities.CategoryEntity;
import com.example.scraper.entities.StandEntity;
import com.example.scraper.services.ExportService;
import com.example.scraper.services.PersistenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ScraperController {

    private final KnizhenPazar knizhenPazar;
    private final PersistenceService persistenceService;
    private final ExportService exportService;

    @GetMapping("/stands")
    public List<StandEntity> stands() {
        return persistenceService.findStands();
    }

    @PostMapping("/stands/scrape")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void scrapeStands() {
        knizhenPazar.scrapeAndSaveStands();
    }

    @PostMapping("/categories/scrape")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void scrapeCategories() {
        knizhenPazar.scrapeAndSaveCategories();
    }

    @GetMapping("/stands/{id}/book-urls")
    public List<String> bookUrls(@PathVariable long id) {
        return knizhenPazar.scrapeBookUrls(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No stand with id " + id));
    }

    @PostMapping("/stands/{id}/books/scrape")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void scrapeBooks(@PathVariable long id, @RequestParam(defaultValue = "false") boolean images) {
        if (persistenceService.findStand(id).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No stand with id " + id);
        }
        knizhenPazar.scrapeAndSaveBooks(id, images);
    }

    @PostMapping("/stands/{id}/export")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void exportStand(@PathVariable long id, @RequestParam(required = false) String password) {
        Optional<StandEntity> stand = persistenceService.findStand(id);
        if (stand.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No stand with id " + id);
        }
        exportService.exportStand(id, stand.get().getName(), password);
    }

    @PostMapping("/categories/{id}/export")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void exportCategory(@PathVariable long id, @RequestParam(required = false) String password) {
        Optional<CategoryEntity> category = persistenceService.findCategory(id);
        if (category.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No category with id " + id);
        }
        exportService.exportCategory(id, category.get().getName(), password);
    }
}
