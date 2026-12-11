package com.example.scraper.repositories;

import com.example.scraper.entities.ImageDataEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ImageDataRepository extends JpaRepository<ImageDataEntity, Long> {
}
