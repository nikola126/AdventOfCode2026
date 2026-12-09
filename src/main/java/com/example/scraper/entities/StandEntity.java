package com.example.scraper.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

@Entity
@Table(name = "stand")
@Getter
@Setter
@NoArgsConstructor
public class StandEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true, length = 1024)
    private String url;

    @Column(name = "book_count")
    private Integer bookCount;

    @Column(name = "scraped_at", nullable = false)
    private OffsetDateTime scrapedAt;
}
