package com.example.scraper.services;

import com.example.scraper.entities.BookEntity;
import com.example.scraper.entities.FeatureEntity;
import com.example.scraper.entities.ImageEntity;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.Map;

@Getter
@RequiredArgsConstructor
public class ExportBatch {

    private final List<BookEntity> books;
    private final Map<Long, List<FeatureEntity>> featuresByBookId;
    private final Map<Long, List<ImageEntity>> imagesByBookId;

    public List<FeatureEntity> featuresOf(BookEntity book) {
        return featuresByBookId.getOrDefault(book.getId(), List.of());
    }

    public List<ImageEntity> imagesOf(BookEntity book) {
        return imagesByBookId.getOrDefault(book.getId(), List.of());
    }
}
