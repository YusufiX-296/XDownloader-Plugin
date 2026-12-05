package com.xdownloader.state;

import com.xdownloader.config.AccessMode;
import com.xdownloader.config.Language;
import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Durable plugin state: setup answers, the installed registry and pending restarts.
 *
 * <p>Kept apart from {@code config.yml} so a server owner editing config never
 * clobbers the wizard answers or the registry.
 */
public final class StateStore {
    private static final String FILE_NAME = "state.yml";

    private final JavaPlugin plugin;
    private final File file;
    private final Object lock = new Object();

    private Language language;
    private boolean completed;
    private AccessMode mode = AccessMode.DEFAULT;
    private final Set<String> allowed = new LinkedHashSet<>();
    private String targetFolder = "plugins";
    private boolean noticeDelivered;
    private final Map<String, InstalledPlugin> installed = new LinkedHashMap<>();
    private final List<PendingOperation> pending = new ArrayList<>();

    public StateStore(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), FILE_NAME);
        load();
    }

    private void load() {
        synchronized (lock) {
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            language = Language.byCode(yaml.getString("language", ""));
            completed = yaml.getBoolean("setup-completed", false);
            mode = AccessMode.parse(yaml.getString("access-mode", "DEFAULT"));
            targetFolder = yaml.getString("target-folder", "plugins");
            if (targetFolder == null || targetFolder.isBlank()) {
                targetFolder = "plugins";
            }
            noticeDelivered = yaml.getBoolean("first-install-notice-delivered", false);
            allowed.clear();
            for (String name : yaml.getStringList("allowed-players")) {
                if (name != null && !name.isBlank()) {
                    allowed.add(name.trim().toLowerCase(Locale.ROOT));
                }
            }
            installed.clear();
            ConfigurationSection registry = yaml.getConfigurationSection("installed");
            if (registry != null) {
                for (String key : registry.getKeys(false)) {
                    ConfigurationSection row = registry.getConfigurationSection(key);
                    if (row == null) {
                        continue;
                    }
                    InstalledPlugin record = new InstalledPlugin(
                            row.getString("provider", ""),
                            row.getString("project-id", ""),
                            row.getString("slug", ""),
                            row.getString("name", key),
                            row.getString("version", ""),
                            row.getString("file", ""),
                            row.getString("sha256", ""),
                            row.getLong("size", 0L),
                            row.getLong("installed-at", 0L));
                    installed.put(record.key(), record);
                }
            }
            pending.clear();
            for (Map<?, ?> row : yaml.getMapList("pending")) {
                Object staged = row.get("staged");
                Object target = row.get("target");
                if (!(staged instanceof String stagedPath) || !(target instanceof String targetPath)) {
                    continue;
                }
                Object data = row.get("data-folder");
                Object previous = row.get("previous-file");
                pending.add(new PendingOperation(stagedPath, targetPath,
                        previous instanceof String previousPath ? previousPath : null,
                        data instanceof String name ? name : null,
                        row.get("created-at") instanceof Number stamp ? stamp.longValue() : 0L,
                        row.get("attempts") instanceof Number count ? count.intValue() : 0));
            }
        }
    }

    public void save() {
        synchronized (lock) {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.set("language", language == null ? null : language.code());
            yaml.set("setup-completed", completed);
            yaml.set("access-mode", mode.name());
            yaml.set("target-folder", targetFolder);
            yaml.set("first-install-notice-delivered", noticeDelivered);
            yaml.set("allowed-players", new ArrayList<>(allowed));
            for (InstalledPlugin record : installed.values()) {
                String base = "installed." + safeKey(record.key());
                yaml.set(base + ".provider", record.provider());
                yaml.set(base + ".project-id", record.projectId());
                yaml.set(base + ".slug", record.slug());
                yaml.set(base + ".name", record.name());
                yaml.set(base + ".version", record.version());
                yaml.set(base + ".file", record.fileName());
                yaml.set(base + ".sha256", record.sha256());
                yaml.set(base + ".size", record.size());
                yaml.set(base + ".installed-at", record.installedAt());
            }
            List<Map<String, Object>> rows = new ArrayList<>();
            for (PendingOperation operation : pending) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("staged", operation.stagedFile());
                row.put("target", operation.targetFile());
                if (operation.previousFile() != null) {
                    row.put("previous-file", operation.previousFile());
                }
                if (operation.dataFolder() != null) {
                    row.put("data-folder", operation.dataFolder());
                }
                row.put("created-at", operation.createdAt());
                row.put("attempts", operation.attempts());
                rows.add(row);
            }
            yaml.set("pending", rows);
            try {
                if (!file.getParentFile().exists() && !file.getParentFile().mkdirs()) {
                    plugin.getLogger().warning("Could not create the plugin data directory");
                }
                File temp = new File(file.getParentFile(), FILE_NAME + ".tmp");
                yaml.save(temp);
                try {
                    Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException fallback) {
                    Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException failure) {
                plugin.getLogger().warning("Could not save state.yml: " + failure.getMessage());
            }
        }
    }

    private static String safeKey(String raw) {
        return raw.replace('.', '_').replace(':', '_');
    }

    public Language language() {
        synchronized (lock) {
            return language;
        }
    }

    public void setLanguage(Language value) {
        synchronized (lock) {
            language = value;
        }
        save();
    }

    public boolean completed() {
        synchronized (lock) {
            return completed;
        }
    }

    public void setCompleted(boolean value) {
        synchronized (lock) {
            completed = value;
        }
        save();
    }

    public AccessMode mode() {
        synchronized (lock) {
            return mode;
        }
    }

    public void setMode(AccessMode value) {
        synchronized (lock) {
            mode = value;
        }
        save();
    }

    public boolean isAllowed(String name) {
        if (name == null) {
            return false;
        }
        synchronized (lock) {
            return allowed.contains(name.trim().toLowerCase(Locale.ROOT));
        }
    }

    public boolean allow(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        boolean added;
        synchronized (lock) {
            added = allowed.add(name.trim().toLowerCase(Locale.ROOT));
        }
        if (added) {
            save();
        }
        return added;
    }

    public boolean disallow(String name) {
        if (name == null) {
            return false;
        }
        boolean removed;
        synchronized (lock) {
            removed = allowed.remove(name.trim().toLowerCase(Locale.ROOT));
        }
        if (removed) {
            save();
        }
        return removed;
    }

    public List<String> allowedPlayers() {
        synchronized (lock) {
            return List.copyOf(allowed);
        }
    }

    public String targetFolder() {
        synchronized (lock) {
            return targetFolder;
        }
    }

    public void setTargetFolder(String value) {
        synchronized (lock) {
            targetFolder = value;
        }
        save();
    }

    public boolean noticeDelivered() {
        synchronized (lock) {
            return noticeDelivered;
        }
    }

    public void markNoticeDelivered() {
        synchronized (lock) {
            noticeDelivered = true;
        }
        save();
    }

    public Collection<InstalledPlugin> installed() {
        synchronized (lock) {
            return List.copyOf(installed.values());
        }
    }

    public InstalledPlugin findInstalled(String nameOrSlug) {
        if (nameOrSlug == null) {
            return null;
        }
        String needle = nameOrSlug.trim().toLowerCase(Locale.ROOT);
        synchronized (lock) {
            for (InstalledPlugin record : installed.values()) {
                if (record.name().toLowerCase(Locale.ROOT).equals(needle)
                        || record.slug().toLowerCase(Locale.ROOT).equals(needle)
                        || record.fileName().toLowerCase(Locale.ROOT).equals(needle)
                        || record.key().equalsIgnoreCase(needle)) {
                    return record;
                }
            }
            for (InstalledPlugin record : installed.values()) {
                if (record.name().toLowerCase(Locale.ROOT).contains(needle)) {
                    return record;
                }
            }
            return null;
        }
    }

    public InstalledPlugin findByKey(String key) {
        synchronized (lock) {
            return installed.get(key);
        }
    }

    public void putInstalled(InstalledPlugin record) {
        synchronized (lock) {
            installed.put(record.key(), record);
        }
        save();
    }

    public void removeInstalled(String key) {
        synchronized (lock) {
            installed.remove(key);
        }
        save();
    }

    public List<PendingOperation> pending() {
        synchronized (lock) {
            return List.copyOf(pending);
        }
    }

    public void addPending(PendingOperation operation) {
        synchronized (lock) {
            pending.add(operation);
        }
        save();
    }

    public void removePending(PendingOperation operation) {
        synchronized (lock) {
            pending.remove(operation);
        }
        save();
    }

    public void replacePending(PendingOperation operation, PendingOperation replacement) {
        synchronized (lock) {
            int index = pending.indexOf(operation);
            if (index >= 0) {
                pending.set(index, replacement);
            }
        }
        save();
    }

    public Map<String, InstalledPlugin> installedSnapshot() {
        synchronized (lock) {
            return Collections.unmodifiableMap(new LinkedHashMap<>(installed));
        }
    }
}
