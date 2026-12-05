package com.xdownloader.catalog;

public record CatalogEntry(
        String provider,
        String id,
        String slug,
        String name,
        String description,
        long downloads,
        double rating,
        String iconUrl,
        String pageUrl,
        String latestVersion,
        String author) {

    public String displayName() {
        return name == null || name.isBlank() ? slug : name;
    }
}
