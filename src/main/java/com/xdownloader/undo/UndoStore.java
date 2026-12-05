package com.xdownloader.undo;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/** Persists the reversible action stack and its jar backups. */
public final class UndoStore {
    private static final String FILE_NAME = "undo.yml";
    private static final int MAX_ACTIONS = 20;
    private static final long MAX_BACKUP_BYTES = 512L * 1024L * 1024L;

    public record Action(
            long createdAt,
            String kind,
            String subject,
            String targetPath,
            String assetPath,
            String registryKey,
            String provider,
            String projectId,
            String slug,
            String pluginName,
            String version,
            String fileName,
            String sha256,
            long size,
            long installedAt,
            boolean hadPrevious,
            String cleanupJar,
            String cleanupFolder,
            String oldValue,
            String newValue) {
    }

    private final JavaPlugin plugin;
    private final File file;
    private final Path backupDir;
    private final Object lock = new Object();
    private final List<Action> actions = new ArrayList<>();

    public UndoStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), FILE_NAME);
        this.backupDir = plugin.getDataFolder().toPath().resolve("undo");
        load();
        prune();
    }

    private void prune() {
        synchronized (lock) {
            if (!Files.isDirectory(backupDir)) {
                return;
            }
            Set<String> used = new HashSet<>();
            for (Action action : actions) {
                used.add(action.assetPath());
            }
            try (Stream<Path> stream = Files.list(backupDir)) {
                stream.filter(Files::isRegularFile)
                        .filter(path -> {
                            String name = path.getFileName().toString();
                            return name.startsWith("backup-") && name.endsWith(".jar") && !used.contains(name);
                        })
                        .forEach(path -> {
                            try {
                                Files.deleteIfExists(path);
                            } catch (IOException failure) {
                                plugin.getLogger().warning("Could not prune undo backup: " + failure.getMessage());
                            }
                        });
            } catch (IOException failure) {
                plugin.getLogger().warning("Could not list undo backups: " + failure.getMessage());
            }
        }
    }

    private void load() {
        synchronized (lock) {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            actions.clear();
            for (Map<?, ?> row : yaml.getMapList("actions")) {
                Action action = read(row);
                if (action != null) {
                    actions.add(action);
                }
                if (actions.size() >= MAX_ACTIONS) {
                    break;
                }
            }
        }
    }

    private static Action read(Map<?, ?> row) {
        Object kind = row.get("kind");
        if (!(kind instanceof String kindText) || kindText.isBlank()) {
            return null;
        }
        return new Action(
                number(row.get("created-at")),
                kindText,
                text(row.get("subject")),
                text(row.get("target-path")),
                text(row.get("asset-path")),
                text(row.get("registry-key")),
                text(row.get("provider")),
                text(row.get("project-id")),
                text(row.get("slug")),
                text(row.get("plugin-name")),
                text(row.get("version")),
                text(row.get("file-name")),
                text(row.get("sha256")),
                number(row.get("size")),
                number(row.get("installed-at")),
                Boolean.TRUE.equals(row.get("had-previous")),
                text(row.get("cleanup-jar")),
                text(row.get("cleanup-folder")),
                text(row.get("old-value")),
                text(row.get("new-value")));
    }

    private static String text(Object value) {
        return value instanceof String text ? text : "";
    }

    private static long number(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private void save() {
        synchronized (lock) {
            YamlConfiguration yaml = new YamlConfiguration();
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Action action : actions) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("created-at", action.createdAt());
                row.put("kind", action.kind());
                put(row, "subject", action.subject());
                put(row, "target-path", action.targetPath());
                put(row, "asset-path", action.assetPath());
                put(row, "registry-key", action.registryKey());
                put(row, "provider", action.provider());
                put(row, "project-id", action.projectId());
                put(row, "slug", action.slug());
                put(row, "plugin-name", action.pluginName());
                put(row, "version", action.version());
                put(row, "file-name", action.fileName());
                put(row, "sha256", action.sha256());
                row.put("size", action.size());
                row.put("installed-at", action.installedAt());
                row.put("had-previous", action.hadPrevious());
                put(row, "cleanup-jar", action.cleanupJar());
                put(row, "cleanup-folder", action.cleanupFolder());
                put(row, "old-value", action.oldValue());
                put(row, "new-value", action.newValue());
                rows.add(row);
            }
            yaml.set("actions", rows);
            try {
                File parent = file.getParentFile();
                if (!parent.exists() && !parent.mkdirs()) {
                    plugin.getLogger().warning("Could not create the plugin data directory for undo state");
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
                plugin.getLogger().warning("Could not save undo.yml: " + failure.getMessage());
            }
        }
    }

    private static void put(Map<String, Object> row, String key, String value) {
        if (value != null && !value.isEmpty()) {
            row.put(key, value);
        }
    }

    /** Copies a jar that an undo may need to restore. */
    public String backup(Path source) throws IOException {
        if (source == null || !Files.isRegularFile(source)) {
            return "";
        }
        if (Files.size(source) > MAX_BACKUP_BYTES) {
            throw new IOException("backup-too-large");
        }
        synchronized (lock) {
            Files.createDirectories(backupDir);
            String name = "backup-" + System.currentTimeMillis() + "-"
                    + UUID.randomUUID().toString().substring(0, 8) + ".jar";
            Path target = backupDir.resolve(name).normalize();
            if (!target.startsWith(backupDir)) {
                throw new IOException("unsafe-backup-path");
            }
            Path temp = target.resolveSibling(name + ".tmp");
            Files.copy(source, temp, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException fallback) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return name;
        }
    }

    public Path resolve(String backupName) {
        if (backupName == null || backupName.isBlank()) {
            return null;
        }
        Path path = backupDir.resolve(backupName).normalize();
        return path.startsWith(backupDir) ? path : null;
    }

    public void release(String backupName) {
        Path path = resolve(backupName);
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException failure) {
            plugin.getLogger().warning("Could not delete undo backup: " + failure.getMessage());
        }
    }

    public void push(Action action) {
        if (action == null) {
            return;
        }
        String dropped = null;
        synchronized (lock) {
            actions.add(action);
            while (actions.size() > MAX_ACTIONS) {
                Action oldest = actions.remove(0);
                if (oldest.assetPath() != null && !oldest.assetPath().isBlank()) {
                    dropped = oldest.assetPath();
                }
            }
        }
        if (dropped != null) {
            release(dropped);
        }
        save();
    }

    public Action pop() {
        synchronized (lock) {
            if (actions.isEmpty()) {
                return null;
            }
            Action action = actions.remove(actions.size() - 1);
            save();
            return action;
        }
    }

    public int size() {
        synchronized (lock) {
            return actions.size();
        }
    }
}
