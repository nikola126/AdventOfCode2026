package com.example.scraper.dtos;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Stand {
    private String name;
    private String url;
    private Integer bookCount;

    public static Stand fromLinkText(String nameAndBookCount, String url) {
        int open = nameAndBookCount.lastIndexOf('(');
        if (open < 0) {
            return new Stand(nameAndBookCount, url, null);
        }
        String name = nameAndBookCount.substring(0, open).trim();
        String digits = nameAndBookCount.substring(open).replaceAll("\\D", "");
        Integer bookCount = digits.isEmpty() ? null : Integer.valueOf(digits);
        return new Stand(name, url, bookCount);
    }
}
