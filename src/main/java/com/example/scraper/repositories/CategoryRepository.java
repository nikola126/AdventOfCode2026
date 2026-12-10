package com.example.scraper.repositories;

import com.example.scraper.entities.CategoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface CategoryRepository extends JpaRepository<CategoryEntity, Long> {

    List<CategoryEntity> findByUrlIn(Collection<String> urls);
}
