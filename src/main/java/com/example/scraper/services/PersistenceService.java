package com.example.scraper.services;

import com.example.scraper.dtos.Book;
import com.example.scraper.dtos.Category;
import com.example.scraper.dtos.Feature;
import com.example.scraper.dtos.Stand;
import com.example.scraper.entities.BookEntity;
import com.example.scraper.entities.CategoryEntity;
import com.example.scraper.entities.FeatureEntity;
import com.example.scraper.entities.ImageDataEntity;
import com.example.scraper.entities.ImageEntity;
import com.example.scraper.entities.StandEntity;
import com.example.scraper.repositories.BookRepository;
import com.example.scraper.repositories.CategoryRepository;
import com.example.scraper.repositories.FeatureRepository;
import com.example.scraper.repositories.ImageDataRepository;
import com.example.scraper.repositories.ImageRepository;
import com.example.scraper.repositories.StandRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PersistenceService {

    private final StandRepository standRepository;
    private final CategoryRepository categoryRepository;
    private final BookRepository bookRepository;
    private final FeatureRepository featureRepository;
    private final ImageRepository imageRepository;
    private final ImageDataRepository imageDataRepository;

    @Transactional(readOnly = true)
    public List<StandEntity> findStands() {
        return standRepository.findAll();
    }

    @Transactional(readOnly = true)
    public Optional<StandEntity> findStand(long id) {
        return standRepository.findById(id);
    }

    @Transactional
    public void saveStands(List<Stand> stands) {
        OffsetDateTime now = OffsetDateTime.now();

        Map<String, StandEntity> standsByUrl = new HashMap<>();
        for (StandEntity entity : standRepository.findAll()) {
            standsByUrl.put(entity.getUrl(), entity);
        }

        for (Stand stand : stands) {
            saveStand(stand, standsByUrl, now);
        }

        log.info("Saved {} stands, {} total in DB", stands.size(), standsByUrl.size());
    }

    private void saveStand(Stand stand, Map<String, StandEntity> standsByUrl, OffsetDateTime now) {
        StandEntity entity = standsByUrl.get(stand.getUrl());
        if (entity == null) {
            entity = new StandEntity();
            standsByUrl.put(stand.getUrl(), entity);
            log.info("New stand: {}", stand);
        } else if (!toStand(entity).equals(stand)) {
            log.info("Updated stand: {} -> {}", toStand(entity), stand);
        }

        entity.setName(stand.getName());
        entity.setUrl(stand.getUrl());
        entity.setBookCount(stand.getBookCount());
        entity.setScrapedAt(now);
        standRepository.save(entity);
    }

    private Stand toStand(StandEntity entity) {
        return new Stand(entity.getName(), entity.getUrl(), entity.getBookCount());
    }

    @Transactional
    public void saveCategories(List<Category> categories) {
        OffsetDateTime now = OffsetDateTime.now();

        Map<String, CategoryEntity> topLevelByName = new HashMap<>();
        Map<String, CategoryEntity> childrenByUrl = new HashMap<>();
        for (CategoryEntity entity : categoryRepository.findAll()) {
            if (entity.getParent() == null) {
                topLevelByName.put(entity.getName(), entity);
            } else {
                childrenByUrl.put(entity.getUrl(), entity);
            }
        }

        for (Category category : categories) {
            if (category.getParentName() == null) {
                saveCategory(category, category.getName(), topLevelByName, null, now);
            }
        }

        for (Category category : categories) {
            if (category.getParentName() != null) {
                CategoryEntity parent = topLevelByName.get(category.getParentName());
                saveCategory(category, category.getUrl(), childrenByUrl, parent, now);
            }
        }

        log.info("Saved {} categories, {} total in DB",
                categories.size(), topLevelByName.size() + childrenByUrl.size());
    }

    private void saveCategory(Category category, String key, Map<String, CategoryEntity> existing,
                              CategoryEntity parent, OffsetDateTime now) {
        CategoryEntity entity = existing.get(key);
        if (entity == null) {
            entity = new CategoryEntity();
            existing.put(key, entity);
            log.info("New category: {}", category);
        } else if (!toCategory(entity).equals(category)) {
            log.info("Updated category: {} -> {}", toCategory(entity), category);
        }

        entity.setName(category.getName());
        entity.setUrl(category.getUrl());
        entity.setParent(parent);
        entity.setScrapedAt(now);
        categoryRepository.save(entity);
    }

    private Category toCategory(CategoryEntity entity) {
        String parentName = entity.getParent() == null ? null : entity.getParent().getName();
        return new Category(entity.getName(), entity.getUrl(), parentName);
    }

    @Transactional
    public void saveBook(Book book, long standId) {
        BookEntity entity = bookRepository.findBySiteId(book.getSiteId()).orElse(null);
        if (entity == null) {
            entity = new BookEntity();
            log.info("New book: {} ({})", book.getTitle(), book.getSiteId());
        } else {
            log.info("Updating book: {} ({})", book.getTitle(), book.getSiteId());
        }

        entity.setSiteId(book.getSiteId());
        entity.setStand(standRepository.getReferenceById(standId));
        entity.setTitle(book.getTitle());
        entity.setSubtitle(book.getSubtitle());
        entity.setUrl(book.getUrl());
        entity.setIsbn(book.getIsbn());
        entity.setDescription(book.getDescription());
        entity.setScrapedAt(OffsetDateTime.now());

        entity.getFeatures().clear();
        for (Feature feature : book.getFeatures()) {
            FeatureEntity featureEntity = new FeatureEntity();
            featureEntity.setBook(entity);
            featureEntity.setName(feature.getName());
            featureEntity.setText(feature.getText());
            featureEntity.setUrl(feature.getUrl());
            entity.getFeatures().add(featureEntity);
        }

        Set<String> imageUrls = new LinkedHashSet<>(book.getImageUrls());
        entity.getImages().removeIf(image -> !imageUrls.contains(image.getUrl()));
        Set<String> savedImageUrls = entity.getImages().stream().map(ImageEntity::getUrl).collect(Collectors.toSet());
        for (String imageUrl : imageUrls) {
            if (savedImageUrls.add(imageUrl)) {
                ImageEntity imageEntity = new ImageEntity();
                imageEntity.setBook(entity);
                imageEntity.setUrl(imageUrl);
                entity.getImages().add(imageEntity);
            }
        }

        List<CategoryEntity> categories = categoryRepository.findByUrlIn(book.getCategoryUrls());
        if (categories.size() < book.getCategoryUrls().size()) {
            Set<String> knownUrls = categories.stream().map(CategoryEntity::getUrl).collect(Collectors.toSet());
            List<String> unknownUrls = book.getCategoryUrls().stream().filter(url -> !knownUrls.contains(url)).toList();
            log.warn("Unknown categories for book {} ({}): {}", book.getTitle(), book.getSiteId(), unknownUrls);
        }
        entity.getCategories().clear();
        entity.getCategories().addAll(categories);

        bookRepository.save(entity);
    }

    @Transactional(readOnly = true)
    public Optional<CategoryEntity> findCategory(long id) {
        return categoryRepository.findById(id);
    }

    @Transactional(readOnly = true)
    public List<Long> findBookIdsOfStand(long standId) {
        return bookRepository.findIdsOfStand(standId);
    }

    @Transactional(readOnly = true)
    public List<Long> findBookIdsOfCategory(long categoryId) {
        return bookRepository.findIdsOfCategory(categoryId);
    }

    @Transactional(readOnly = true)
    public ExportBatch findExportBatch(List<Long> bookIds) {
        List<BookEntity> books = bookRepository.findWithStandAndCategories(bookIds);

        Map<Long, List<FeatureEntity>> featuresByBookId = new HashMap<>();
        for (FeatureEntity feature : featureRepository.findOfBooks(bookIds)) {
            Long bookId = feature.getBook().getId();
            if (!featuresByBookId.containsKey(bookId)) {
                featuresByBookId.put(bookId, new ArrayList<>());
            }
            featuresByBookId.get(bookId).add(feature);
        }

        Map<Long, List<ImageEntity>> imagesByBookId = new HashMap<>();
        for (ImageEntity image : imageRepository.findOfBooks(bookIds)) {
            Long bookId = image.getBook().getId();
            if (!imagesByBookId.containsKey(bookId)) {
                imagesByBookId.put(bookId, new ArrayList<>());
            }
            imagesByBookId.get(bookId).add(image);
        }

        return new ExportBatch(books, featuresByBookId, imagesByBookId);
    }

    @Transactional(readOnly = true)
    public byte[] findImageData(long imageId) {
        Optional<ImageDataEntity> imageData = imageDataRepository.findById(imageId);
        if (imageData.isEmpty()) {
            return null;
        }
        return imageData.get().getData();
    }

    @Transactional(readOnly = true)
    public List<ImageEntity> findImagesToDownload(String bookSiteId) {
        return imageRepository.findNotDownloaded(bookSiteId);
    }

    @Transactional
    public void saveImageData(long imageId, byte[] data, String contentType) {
        ImageEntity image = imageRepository.findById(imageId).orElseThrow();
        image.setSha256(DigestUtils.sha256Hex(data));
        image.setContentType(contentType);
        image.setDownloadedAt(OffsetDateTime.now());

        ImageDataEntity imageData = new ImageDataEntity();
        imageData.setImage(image);
        imageData.setData(data);
        imageDataRepository.save(imageData);
    }
}
