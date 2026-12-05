package com.xdownloader.catalog;

/** One downloadable release returned by a marketplace. */
public record VersionRef(
        String version,
        String downloadUrl,
        String fileName,
        String sha256,
        long size,
        String published,
        String gameVersions,
        String loader) {
}
