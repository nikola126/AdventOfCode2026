package com.example.scraper.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

@Entity
@Table(name = "image")
@Getter
@Setter
@NoArgsConstructor
public class ImageEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id")
    private BookEntity book;

    @Column(nullable = false, length = 1024)
    private String url;

    @Column(length = 64)
    private String sha256;

    @Column(name = "content_type", length = 100)
    private String contentType;

    @Column(name = "downloaded_at")
    private OffsetDateTime downloadedAt;
}
