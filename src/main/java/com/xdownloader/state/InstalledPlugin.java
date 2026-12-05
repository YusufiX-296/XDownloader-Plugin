package com.xdownloader.state;

public record InstalledPlugin(
        String provider,
        String projectId,
        String slug,
        String name,
        String version,
        String fileName,
        String sha256,
        long size,
        long installedAt) {

    public String key() {
        return provider + ":" + projectId;
    }
}
