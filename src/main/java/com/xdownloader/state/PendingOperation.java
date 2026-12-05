package com.xdownloader.state;

/**
 * A file swap that must happen while no plugin class loader is holding the jar.
 * Executed by {@code StartupReconciler} before the server finishes enabling.
 */
public record PendingOperation(
        String stagedFile,
        String targetFile,
        String previousFile,
        String dataFolder,
        long createdAt,
        int attempts) {

    public PendingOperation withAttempt() {
        return new PendingOperation(stagedFile, targetFile, previousFile, dataFolder, createdAt, attempts + 1);
    }
}
