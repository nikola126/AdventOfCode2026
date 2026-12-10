package com.example.scraper.services;

import com.example.scraper.dtos.Category;
import com.example.scraper.dtos.Stand;
import com.example.scraper.entities.CategoryEntity;
import com.example.scraper.entities.StandEntity;
import com.example.scraper.repositories.CategoryRepository;
import com.example.scraper.repositories.StandRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class PersistenceService {

    private final StandRepository standRepository;
    private final CategoryRepository categoryRepository;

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
}
