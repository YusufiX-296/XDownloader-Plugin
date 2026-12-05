package com.xdownloader.cleanup;

import com.xdownloader.config.PluginSettings;
import com.xdownloader.deps.ManifestReader;
import com.xdownloader.deps.PluginManifest;
import com.xdownloader.log.OperationLog;
import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Durable queue for files and folders a running server cannot delete yet.
 *
 * <p>Windows keeps loaded jars and open data folders locked until shutdown.
 * The queue records the intent, then retries after the next startup when the
 * handles are gone. Entries survive restarts and are only dropped when the
 * target has actually disappeared; an active plugin folder is retained.
 */
public final class CleanupQueue {
    private static final String FILE_NAME = "pending-cleanup.yml";
    private static final int MAX_ENTRIES = 100;
    private static final int MAX_TREE_ENTRIES = 20_000;

    public record Entry(String path, String type, String reason, long createdAt, int attempts) {
    }

    private final JavaPlugin plugin;
    private final OperationLog log;
    private final File file;
    private final Path serverRoot;
    private final Path pluginsRoot;
    private final Path dataFolder;
    private final Object lock = new Object();
    private final List<Entry> entries = new ArrayList<>();

    public CleanupQueue(JavaPlugin plugin, PluginSettings settings, OperationLog log) {
        this.plugin = plugin;
        this.log = log;
        this.file = new File(plugin.getDataFolder(), FILE_NAME);
        this.serverRoot = settings.serverRoot().toAbsolutePath().normalize();
        this.pluginsRoot = plugin.getDataFolder().getParentFile().toPath().toAbsolutePath().normalize();
        this.dataFolder = plugin.getDataFolder().toPath().toAbsolutePath().normalize();
        load();
    }

    private void load() {
        synchronized (lock) {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            entries.clear();
            for (Map<?, ?> row : yaml.getMapList("entries")) {
                Object rawPath = row.get("path");
                Object rawType = row.get("type");
                if (!(rawPath instanceof String path) || path.isBlank()) {
                    continue;
                }
                String type = rawType instanceof String value ? value : "jar";
                entries.add(new Entry(path,
                        type.equalsIgnoreCase("directory") ? "directory" : "jar",
                        row.get("reason") instanceof String reason ? reason : "update",
                        row.get("created-at") instanceof Number stamp ? stamp.longValue() : 0L,
                        row.get("attempts") instanceof Number count ? count.intValue() : 0));
                if (entries.size() >= MAX_ENTRIES) {
                    break;
                }
            }
        }
    }

    private void save() {
        synchronized (lock) {
            YamlConfiguration yaml = new YamlConfiguration();
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Entry entry : entries) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("path", entry.path());
                row.put("type", entry.type());
                row.put("reason", entry.reason());
                row.put("created-at", entry.createdAt());
                row.put("attempts", entry.attempts());
                rows.add(row);
            }
            yaml.set("entries", rows);
            try {
                File parent = file.getParentFile();
                if (!parent.exists() && !parent.mkdirs()) {
                    log.warn("Cleanup could not create the plugin data directory");
                }
                File temp = new File(parent, FILE_NAME + ".tmp");
                yaml.save(temp);
                try {
                    Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException fallback) {
                    Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException failure) {
                log.warn("Cleanup could not save pending-cleanup.yml: " + failure.getMessage());
            }
        }
    }

    public void enqueueJar(Path jar, String reason) {
        if (jar == null) {
            return;
        }
        Path path = jar.toAbsolutePath().normalize();
        if (!path.startsWith(serverRoot) || !path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
            log.warn("Cleanup ignored an outside path: " + path);
            return;
        }
        if (path.equals(dataFolder) || path.startsWith(dataFolder)) {
            return;
        }
        enqueue(path, "jar", reason);
    }

    public void enqueueDataFolder(Path folder, String reason) {
        if (folder == null) {
            return;
        }
        Path path = folder.toAbsolutePath().normalize();
        if (!path.startsWith(pluginsRoot) || !pluginsRoot.equals(path.getParent())) {
            log.warn("Cleanup ignored a non-plugin data folder: " + path);
            return;
        }
        if (path.equals(dataFolder) || path.getFileName().toString().equalsIgnoreCase("XDownloader")) {
            return;
        }
        enqueue(path, "directory", reason);
    }

    private void enqueue(Path path, String type, String reason) {
        String key = path.toString();
        synchronized (lock) {
            for (Entry existing : entries) {
                if (existing.path().equals(key)) {
                    return;
                }
            }
            if (entries.size() >= MAX_ENTRIES) {
                log.warn("Cleanup queue is full; dropped " + path);
                return;
            }
            entries.add(new Entry(key, type, reason == null ? "update" : reason,
                    System.currentTimeMillis(), 0));
        }
        log.info("Cleanup queued " + type + " " + path + " (" + reason + ")");
        save();
    }

    /** Runs on the primary thread during onEnable, after staged jars are moved. */
    public void applyAll() {
        List<Entry> snapshot;
        synchronized (lock) {
            snapshot = new ArrayList<>(entries);
        }
        if (snapshot.isEmpty()) {
            return;
        }
        List<Entry> remaining = new ArrayList<>();
        for (Entry entry : snapshot) {
            try {
                Entry updated = process(entry);
                if (updated != null) {
                    remaining.add(updated);
                }
            } catch (RuntimeException failure) {
                log.warn("Cleanup dropped an unreadable entry " + entry.path() + ": "
                        + failure.getMessage());
            }
        }
        synchronized (lock) {
            entries.clear();
            entries.addAll(remaining);
        }
        save();
        if (remaining.isEmpty()) {
            log.info("Cleanup queue finished; " + snapshot.size() + " item(s) removed.");
        } else {
            log.warn("Cleanup queue retained " + remaining.size() + " item(s) for the next restart.");
        }
    }

    /** Returns the entry to keep, or null when it is resolved or deliberately dropped. */
    private Entry process(Entry entry) {
        Path path = Path.of(entry.path()).toAbsolutePath().normalize();
        if (!path.startsWith(serverRoot)) {
            log.warn("Cleanup dropped an outside path: " + path);
            return null;
        }
        if (!Files.exists(path)) {
            log.info("Cleanup already gone: " + path);
            return null;
        }
        if (entry.type().equals("directory")) {
            if (!pluginsRoot.equals(path.getParent()) || path.equals(dataFolder)) {
                log.warn("Cleanup dropped an unsafe data folder: " + path);
                return null;
            }
            if (isActivePluginFolder(path)) {
                log.warn("Cleanup kept active plugin data folder for the next restart: " + path);
                return entry;
            }
            try {
                deleteTree(path);
                log.info("Cleanup removed data folder: " + path);
                return null;
            } catch (IOException failure) {
                return retry(entry, "data folder " + path, failure);
            }
        }
        if (!path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
            log.warn("Cleanup dropped a non-jar path: " + path);
            return null;
        }
        try {
            Files.deleteIfExists(path);
            log.info("Cleanup removed jar: " + path);
            return null;
        } catch (IOException failure) {
            return retry(entry, "jar " + path, failure);
        }
    }

    private Entry retry(Entry entry, String label, IOException failure) {
        int attempts = entry.attempts() + 1;
        log.warn("Cleanup could not remove " + label + " (attempt " + attempts + "): "
                + failure.getMessage());
        return new Entry(entry.path(), entry.type(), entry.reason(), entry.createdAt(), attempts);
    }

    private boolean isActivePluginFolder(Path folder) {
        String name = folder.getFileName().toString();
        for (Plugin loaded : plugin.getServer().getPluginManager().getPlugins()) {
            if (loaded.getName().equalsIgnoreCase(name)) {
                return true;
            }
        }
        try (Stream<Path> jars = Files.list(pluginsRoot)) {
            for (Path jar : jars.toList()) {
                String file = jar.getFileName().toString();
                if (!file.toLowerCase(Locale.ROOT).endsWith(".jar")) {
                    continue;
                }
                String base = file.substring(0, file.length() - 4);
                if (base.equalsIgnoreCase(name)) {
                    return true;
                }
                PluginManifest manifest = ManifestReader.read(jar);
                if (manifest != null && manifest.name().equalsIgnoreCase(name)) {
                    return true;
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // A failed scan keeps the folder: deleting live data is worse than a retry.
            return true;
        }
        return false;
    }

    private static void deleteTree(Path root) throws IOException {
        final int[] visited = { 0 };
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                if (++visited[0] > MAX_TREE_ENTRIES) {
                    throw new IOException("too many entries");
                }
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path directory, IOException failure) throws IOException {
                if (failure != null) {
                    throw failure;
                }
                Files.delete(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    public int pending() {
        synchronized (lock) {
            return entries.size();
        }
    }

    /** Removes a queued jar when a rollback restores the previous file. */
    public void cancelJar(Path jar) {
        if (jar != null) {
            cancel(jar.toAbsolutePath().normalize().toString());
        }
    }

    /** Removes a queued data folder when a staged update is rolled back. */
    public void cancelDataFolder(Path folder) {
        if (folder != null) {
            cancel(folder.toAbsolutePath().normalize().toString());
        }
    }

    private void cancel(String path) {
        boolean removed;
        synchronized (lock) {
            removed = entries.removeIf(entry -> entry.path().equals(path));
        }
        if (removed) {
            log.info("Cleanup cancelled " + path + " (rollback/install)");
            save();
        }
    }
}
