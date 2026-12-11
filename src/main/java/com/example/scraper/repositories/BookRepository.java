package com.example.scraper.repositories;

import com.example.scraper.entities.BookEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface BookRepository extends JpaRepository<BookEntity, Long> {

    Optional<BookEntity> findBySiteId(String siteId);

    @Query("""
            SELECT b.id FROM BookEntity b
            WHERE b.stand.id = :standId
            ORDER BY b.id
            """)
    List<Long> findIdsOfStand(@Param("standId") long standId);

    @Query("""
            SELECT DISTINCT b.id FROM BookEntity b
            JOIN b.categories c
            WHERE c.id = :categoryId
            OR c.parent.id = :categoryId
            ORDER BY b.id
            """)
    List<Long> findIdsOfCategory(@Param("categoryId") long categoryId);

    @Query("""
            SELECT b FROM BookEntity b
            JOIN FETCH b.stand
            LEFT JOIN FETCH b.categories c
            LEFT JOIN FETCH c.parent
            WHERE b.id IN :ids
            ORDER BY b.id
            """)
    List<BookEntity> findWithStandAndCategories(@Param("ids") List<Long> ids);
}
