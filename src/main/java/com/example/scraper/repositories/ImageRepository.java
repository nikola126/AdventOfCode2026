package com.example.scraper.repositories;

import com.example.scraper.entities.ImageEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ImageRepository extends JpaRepository<ImageEntity, Long> {

    @Query("""
            SELECT i FROM ImageEntity i
            WHERE i.book.siteId = :bookSiteId 
            AND i.downloadedAt IS NULL
            ORDER BY i.id
            """)
    List<ImageEntity> findNotDownloaded(@Param("bookSiteId") String bookSiteId);

    @Query("""
            SELECT i FROM ImageEntity i
            WHERE i.book.id IN :bookIds
            ORDER BY i.book.id, i.id
            """)
    List<ImageEntity> findOfBooks(@Param("bookIds") List<Long> bookIds);
}
