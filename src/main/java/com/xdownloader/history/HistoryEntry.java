package com.xdownloader.history;

/** One recorded download, update, link or repair outcome. */
public record HistoryEntry(
        long timestamp,
        String action,
        String name,
        String version,
        String source,
        String target,
        String status) {
}
