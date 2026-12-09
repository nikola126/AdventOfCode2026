package com.example.scraper.repositories;

import com.example.scraper.entities.StandEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StandRepository extends JpaRepository<StandEntity, Long> {
}
