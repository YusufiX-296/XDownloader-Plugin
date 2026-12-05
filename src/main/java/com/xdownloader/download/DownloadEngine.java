package com.xdownloader.download;

import com.xdownloader.config.PluginSettings;
import com.xdownloader.http.Http;
import com.xdownloader.util.Digests;
import com.xdownloader.util.JarInspector;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;

/**
 * Fetch and verify one archive.
 *
 * <p>Bytes land in a sibling {@code .download} file, are checked for a Bukkit
 * descriptor and an optional SHA-256, and only then replace the destination. A
 * failed check never leaves a corrupt jar under the final name.
 */
public final class DownloadEngine {
    public record Fetched(Path file, long size, String sha256, String pluginName, String pluginVersion) {
    }

    private final PluginSettings settings;

    public DownloadEngine(PluginSettings settings) {
        this.settings = settings;
    }

    public Fetched fetch(String url, Path destination, String expectedSha256, Http.Progress progress)
            throws IOException {
        Path target = destination.toAbsolutePath().normalize();
        Path parent = target.getParent();
        if (parent == null) {
            throw new IOException("Destination has no parent folder");
        }
        Files.createDirectories(parent);
        Path temp = parent.resolve(target.getFileName().toString() + ".download");
        try {
            Http.download(url, temp, Map.of(), settings.httpPolicy(), progress);
            JarInspector.Result inspection = JarInspector.inspect(temp);
            if (!inspection.valid()) {
                throw new IOException("invalid-jar:" + inspection.reason());
            }
            String digest = Digests.sha256(temp);
            if (expectedSha256 != null && !expectedSha256.isBlank()
                    && !expectedSha256.equalsIgnoreCase(digest)) {
                throw new IOException("checksum-mismatch");
            }
            replace(temp, target);
            return new Fetched(target, inspection.size(), digest, inspection.pluginName(),
                    inspection.pluginVersion());
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /**
     * A loaded plugin jar cannot be renamed over on Windows. The JVM opens jars
     * with write sharing, so a stream truncation is the last safe placement step;
     * the previous bytes are kept until the new digest has been read back.
     */
    private static void replace(Path temp, Path target) throws IOException {
        try {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return;
        } catch (AtomicMoveNotSupportedException fallback) {
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (IOException locked) {
                overwrite(temp, target);
                return;
            }
        } catch (IOException locked) {
            overwrite(temp, target);
        }
    }

    private static void overwrite(Path temp, Path target) throws IOException {
        if (!Files.isRegularFile(target)) {
            Files.copy(temp, target, StandardCopyOption.REPLACE_EXISTING);
            return;
        }
        Path rollback = target.resolveSibling(target.getFileName().toString() + ".rollback");
        Files.copy(target, rollback, StandardCopyOption.REPLACE_EXISTING);
        String wanted = Digests.sha256(temp);
        try {
            try (InputStream input = Files.newInputStream(temp);
                    OutputStream output = Files.newOutputStream(target,
                            java.nio.file.StandardOpenOption.WRITE,
                            java.nio.file.StandardOpenOption.CREATE,
                            java.nio.file.StandardOpenOption.TRUNCATE_EXISTING)) {
                input.transferTo(output);
            }
            if (!wanted.equalsIgnoreCase(Digests.sha256(target))) {
                throw new IOException("overwrite-verification-failed");
            }
        } catch (IOException failure) {
            try (InputStream input = Files.newInputStream(rollback);
                    OutputStream output = Files.newOutputStream(target,
                            java.nio.file.StandardOpenOption.WRITE,
                            java.nio.file.StandardOpenOption.TRUNCATE_EXISTING)) {
                input.transferTo(output);
            } catch (IOException restoreFailure) {
                failure.addSuppressed(restoreFailure);
            }
            throw failure;
        } finally {
            try {
                Files.deleteIfExists(rollback);
            } catch (IOException ignored) {
                // A leftover .rollback file is inert and never loaded.
            }
        }
    }
}
