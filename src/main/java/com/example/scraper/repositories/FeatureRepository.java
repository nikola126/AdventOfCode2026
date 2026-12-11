package com.example.scraper.repositories;

import com.example.scraper.entities.FeatureEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface FeatureRepository extends JpaRepository<FeatureEntity, Long> {

    @Query("""
            SELECT f FROM FeatureEntity f
            WHERE f.book.id IN :bookIds
            ORDER BY f.book.id, f.id
            """)
    List<FeatureEntity> findOfBooks(@Param("bookIds") List<Long> bookIds);
}
