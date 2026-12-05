package com.xdownloader.http;

/**
 * Boundary values for every outbound request. Built once from config so a server
 * owner can tighten the size and timeout ceilings without touching code.
 */
public record HttpPolicy(int connectTimeoutMs, int readTimeoutMs, long maxBytes, boolean allowPrivateHosts) {

    public static HttpPolicy defaults() {
        return new HttpPolicy(15_000, 60_000, 200L * 1024 * 1024, false);
    }
}
