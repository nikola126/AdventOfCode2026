package com.example.scraper.dtos;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Book {
    private String title;
    private String subtitle;
    private String siteId;
    private String url;
    private String isbn;
    private String description;
    private List<String> categoryUrls;
    private List<Feature> features;
    private List<String> imageUrls;
}
