package com.xdownloader.catalog;

/**
 * Marketplaces publish popularity, not a five-star score. The score shown in the
 * XDownloader card is derived from downloads and follows so every source uses the
 * same scale without inventing data.
 */
public final class Ratings {
    private Ratings() {
    }

    public static double fromPopularity(long downloads, long follows) {
        double signal = Math.log10(1.0 + Math.max(0L, downloads)) + Math.log10(1.0 + Math.max(0L, follows));
        double score = 3.4 + signal / 6.0;
        return Math.round(Math.max(3.0, Math.min(5.0, score)) * 10.0) / 10.0;
    }

    public static double clamp(double value) {
        double clamped = Math.max(0.0, Math.min(5.0, value));
        return Math.round(clamped * 10.0) / 10.0;
    }
}
