package com.example.scraper.repositories;

import com.example.scraper.entities.BookEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface BookRepository extends JpaRepository<BookEntity, Long> {

    Optional<BookEntity> findBySiteId(String siteId);
}
