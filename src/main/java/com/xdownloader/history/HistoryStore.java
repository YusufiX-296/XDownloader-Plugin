package com.xdownloader.history;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Bounded download ledger persisted next to state.yml.
 *
 * <p>Newest first. Sources are stripped of query strings before storage so
 * signed marketplace URLs never leave credentials in a readable file.
 */
public final class HistoryStore {
    private static final String FILE_NAME = "history.yml";
    private static final int MAX_ENTRIES = 500;
    private static final int MAX_FIELD = 300;

    public record Page(List<HistoryEntry> entries, int page, int pages, int total) {
    }

    private final JavaPlugin plugin;
    private final File file;
    private final Object lock = new Object();
    private final List<HistoryEntry> entries = new ArrayList<>();

    public HistoryStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), FILE_NAME);
        load();
    }

    private void load() {
        synchronized (lock) {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            entries.clear();
            for (Map<?, ?> row : yaml.getMapList("entries")) {
                if (entries.size() >= MAX_ENTRIES) {
                    break;
                }
                entries.add(new HistoryEntry(
                        row.get("time") instanceof Number stamp ? stamp.longValue() : 0L,
                        text(row.get("action"), "download"),
                        text(row.get("name"), "unknown"),
                        text(row.get("version"), "-"),
                        text(row.get("source"), "-"),
                        text(row.get("target"), "-"),
                        text(row.get("status"), "ok")));
            }
        }
    }

    private static String text(Object raw, String fallback) {
        if (raw instanceof String value && !value.isBlank()) {
            return limit(value, MAX_FIELD);
        }
        return fallback;
    }

    public void record(String action, String name, String version, String source, String target, String status) {
        HistoryEntry entry = new HistoryEntry(
                System.currentTimeMillis(),
                limit(action, 32),
                limit(name, 120),
                limit(version, 64),
                sanitizeSource(source),
                limit(target, MAX_FIELD),
                limit(status, 32));
        synchronized (lock) {
            entries.add(0, entry);
            while (entries.size() > MAX_ENTRIES) {
                entries.remove(entries.size() - 1);
            }
        }
        save();
    }

    public Page page(int requested, int pageSize) {
        int size = Math.max(1, Math.min(20, pageSize));
        synchronized (lock) {
            int total = entries.size();
            int pages = Math.max(1, (total + size - 1) / size);
            int current = Math.max(1, Math.min(pages, requested));
            int from = Math.min(total, (current - 1) * size);
            int to = Math.min(total, from + size);
            return new Page(List.copyOf(entries.subList(from, to)), current, pages, total);
        }
    }

    public List<HistoryEntry> snapshot() {
        synchronized (lock) {
            return Collections.unmodifiableList(new ArrayList<>(entries));
        }
    }

    private void save() {
        synchronized (lock) {
            YamlConfiguration yaml = new YamlConfiguration();
            List<Map<String, Object>> rows = new ArrayList<>();
            for (HistoryEntry entry : entries) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("time", entry.timestamp());
                row.put("action", entry.action());
                row.put("name", entry.name());
                row.put("version", entry.version());
                row.put("source", entry.source());
                row.put("target", entry.target());
                row.put("status", entry.status());
                rows.add(row);
            }
            yaml.set("entries", rows);
            try {
                File parent = file.getParentFile();
                if (!parent.exists() && !parent.mkdirs()) {
                    plugin.getLogger().warning("Could not create the plugin data directory");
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
                plugin.getLogger().warning("Could not save history.yml: " + failure.getMessage());
            }
        }
    }

    private static String limit(String value, int maximum) {
        if (value == null) {
            return "-";
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return "-";
        }
        return trimmed.length() <= maximum ? trimmed : trimmed.substring(0, maximum - 1) + "\u2026";
    }

    private static String sanitizeSource(String raw) {
        String value = limit(raw, MAX_FIELD);
        if (value.equals("-")) {
            return value;
        }
        try {
            URI uri = new URI(value);
            String scheme = uri.getScheme();
            if (scheme != null && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
                return new URI(scheme, null, uri.getHost(), uri.getPort(), uri.getPath(), null, null).toString();
            }
        } catch (Exception ignored) {
            // Fall through to the manual strip for malformed URLs.
        }
        if (value.startsWith("http://") || value.startsWith("https://")) {
            int cut = value.length();
            int query = value.indexOf('?');
            int fragment = value.indexOf('#');
            if (query >= 0) {
                cut = Math.min(cut, query);
            }
            if (fragment >= 0) {
                cut = Math.min(cut, fragment);
            }
            return value.substring(0, cut);
        }
        return value;
    }
}
