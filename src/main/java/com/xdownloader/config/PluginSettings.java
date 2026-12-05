package com.xdownloader.config;

import com.xdownloader.http.HttpPolicy;
import com.xdownloader.state.StateStore;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Typed view of {@code config.yml}. Values are re-read on {@code /xd reload}.
 */
public final class PluginSettings {
    private final JavaPlugin plugin;

    private volatile HttpPolicy httpPolicy = HttpPolicy.defaults();
    private volatile int pageSize = 8;
    private volatile int historyPageSize = 7;
    private volatile int progressBarSegments = 20;
    private volatile int progressUpdateMillis = 400;
    private volatile int logBufferLines = 500;
    private volatile int updateIntervalMinutes = 180;
    private volatile boolean notifyOnJoin = true;
    private volatile boolean automaticUpdateChecks = true;
    private volatile String defaultTargetFolder = "plugins";
    private volatile boolean modrinthEnabled = true;
    private volatile String modrinthBase = "https://api.modrinth.com/v2";
    private volatile boolean hangarEnabled = true;
    private volatile String hangarBase = "https://hangar.papermc.io/api/v1";
    private volatile boolean curseForgeEnabled = true;
    private volatile String curseForgeBase = "https://api.curseforge.com/v1";
    private volatile String curseForgeKey = "";

    public PluginSettings(JavaPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        plugin.reloadConfig();
        FileConfiguration config = plugin.getConfig();
        int connectSeconds = clamp(config.getInt("http.connect-timeout-seconds", 15), 1, 120);
        int readSeconds = clamp(config.getInt("http.read-timeout-seconds", 60), 5, 600);
        long maxMegabytes = clamp(config.getLong("http.max-download-mb", 200L), 1L, 2048L);
        boolean allowPrivate = config.getBoolean("http.allow-private-hosts", false);
        httpPolicy = new HttpPolicy(connectSeconds * 1000, readSeconds * 1000, maxMegabytes * 1024L * 1024L,
                allowPrivate);
        pageSize = clamp(config.getInt("ui.page-size", 8), 3, 20);
        historyPageSize = clamp(config.getInt("ui.history-page-size", 7), 3, 20);
        progressBarSegments = clamp(config.getInt("ui.progress-bar-segments", 20), 8, 40);
        progressUpdateMillis = clamp(config.getInt("ui.progress-update-millis", 400), 150, 5000);
        logBufferLines = clamp(config.getInt("logging.buffer-lines", 500), 50, 5000);
        updateIntervalMinutes = clamp(config.getInt("updates.check-interval-minutes", 180), 5, 1440);
        notifyOnJoin = config.getBoolean("updates.notify-on-join", true);
        automaticUpdateChecks = config.getBoolean("updates.enabled", true);
        defaultTargetFolder = config.getString("download.target-folder", "plugins");
        if (defaultTargetFolder == null || defaultTargetFolder.isBlank()) {
            defaultTargetFolder = "plugins";
        }
        modrinthEnabled = config.getBoolean("providers.modrinth.enabled", true);
        modrinthBase = trimSlash(config.getString("providers.modrinth.base-url", "https://api.modrinth.com/v2"));
        hangarEnabled = config.getBoolean("providers.hangar.enabled", true);
        hangarBase = trimSlash(config.getString("providers.hangar.base-url", "https://hangar.papermc.io/api/v1"));
        curseForgeEnabled = config.getBoolean("providers.curseforge.enabled", true);
        curseForgeBase = trimSlash(config.getString("providers.curseforge.base-url", "https://api.curseforge.com/v1"));
        curseForgeKey = config.getString("providers.curseforge.api-key", "");
        if (curseForgeKey == null) {
            curseForgeKey = "";
        }
    }

    private static String trimSlash(String value) {
        String result = value == null || value.isBlank() ? "" : value.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private static long clamp(long value, long minimum, long maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    public Path serverRoot() {
        // Bukkit may hand back a relative data folder; resolve it before
        // walking up or downloads land under plugins/XDownloader/plugins.
        Path data = plugin.getDataFolder().toPath().toAbsolutePath().normalize();
        Path plugins = data.getParent();
        Path root = plugins == null ? null : plugins.getParent();
        return root == null ? data : root;
    }

    public Path resolveFolder(String configured) {
        String value = configured == null || configured.isBlank() ? defaultTargetFolder : configured.trim();
        Path candidate = Paths.get(value);
        Path root = serverRoot();
        Path resolved = (candidate.isAbsolute() ? candidate : root.resolve(candidate)).normalize();
        if (!resolved.startsWith(root)) {
            throw new IllegalArgumentException("Target folder escapes the server root");
        }
        return resolved;
    }

    public Path targetFolder(StateStore state) {
        return resolveFolder(state.targetFolder());
    }

    public HttpPolicy httpPolicy() {
        return httpPolicy;
    }

    public int pageSize() {
        return pageSize;
    }

    public int historyPageSize() {
        return historyPageSize;
    }

    public int progressBarSegments() {
        return progressBarSegments;
    }

    public int progressUpdateMillis() {
        return progressUpdateMillis;
    }

    public int logBufferLines() {
        return logBufferLines;
    }

    public int updateIntervalMinutes() {
        return updateIntervalMinutes;
    }

    public boolean notifyOnJoin() {
        return notifyOnJoin;
    }

    public boolean automaticUpdateChecks() {
        return automaticUpdateChecks;
    }

    public String defaultTargetFolder() {
        return defaultTargetFolder;
    }

    public boolean modrinthEnabled() {
        return modrinthEnabled;
    }

    public String modrinthBase() {
        return modrinthBase;
    }

    public boolean hangarEnabled() {
        return hangarEnabled;
    }

    public String hangarBase() {
        return hangarBase;
    }

    public boolean curseForgeEnabled() {
        return curseForgeEnabled;
    }

    public String curseForgeBase() {
        return curseForgeBase;
    }

    public String curseForgeKey() {
        return curseForgeKey;
    }
}
