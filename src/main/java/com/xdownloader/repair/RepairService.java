package com.xdownloader.repair;

import com.xdownloader.XDownloader;
import com.xdownloader.catalog.CatalogEntry;
import com.xdownloader.catalog.CatalogService;
import com.xdownloader.catalog.PluginProvider;
import com.xdownloader.catalog.VersionRef;
import com.xdownloader.config.Messages;
import com.xdownloader.config.PluginSettings;
import com.xdownloader.download.DownloadEngine;
import com.xdownloader.log.OperationLog;
import com.xdownloader.state.InstalledPlugin;
import com.xdownloader.state.PendingOperation;
import com.xdownloader.state.StateStore;
import com.xdownloader.update.UpdateService;
import com.xdownloader.util.Digests;
import com.xdownloader.util.FileNames;
import com.xdownloader.util.JarInspector;
import com.xdownloader.util.Schedules;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Verifies every registered jar and replaces anything that is missing, truncated or
 * fails its recorded digest. Re-downloads go through the same verified path as a
 * first install.
 */
public final class RepairService {
    public static final String OK = "ok";
    public static final String REPAIRED = "repaired";
    public static final String FAILED = "failed";
    public static final String PENDING = "pending";

    public record Outcome(String name, String fileName, String status, String detail) {
    }

    private final XDownloader plugin;
    private final PluginSettings settings;
    private final StateStore state;
    private final CatalogService catalog;
    private final Messages messages;
    private final OperationLog log;
    private final DownloadEngine engine;

    public RepairService(XDownloader plugin, PluginSettings settings, StateStore state, CatalogService catalog,
            Messages messages, OperationLog log) {
        this.plugin = plugin;
        this.settings = settings;
        this.state = state;
        this.catalog = catalog;
        this.messages = messages;
        this.log = log;
        this.engine = new DownloadEngine(settings);
    }

    public void repairAsync(Consumer<List<Outcome>> callback) {
        Schedules.async(plugin, () -> {
            List<Outcome> outcomes = new ArrayList<>();
            Path folder;
            try {
                folder = settings.targetFolder(state);
                Files.createDirectories(folder);
            } catch (IOException | RuntimeException failure) {
                log.error("Repair could not open the target folder: " + failure.getMessage());
                Schedules.sync(plugin, () -> callback.accept(outcomes));
                return;
            }
            Set<String> pendingTargets = new HashSet<>();
            for (PendingOperation operation : state.pending()) {
                pendingTargets.add(Paths.get(operation.targetFile()).toAbsolutePath().normalize().toString());
            }
            for (InstalledPlugin installed : state.installed()) {
                outcomes.add(repairOne(installed, folder, pendingTargets));
            }
            Schedules.sync(plugin, () -> callback.accept(outcomes));
        });
    }

    private Outcome repairOne(InstalledPlugin installed, Path folder, Set<String> pendingTargets) {
        Path file = folder.resolve(installed.fileName()).toAbsolutePath().normalize();
        if (pendingTargets.contains(file.toString())) {
            return new Outcome(installed.name(), installed.fileName(), PENDING, "");
        }
        JarInspector.Result inspection = JarInspector.inspect(file);
        boolean valid = inspection.valid();
        if (valid && installed.size() > 0L && installed.size() != inspection.size()) {
            valid = false;
        }
        if (valid && installed.sha256() != null && !installed.sha256().isBlank()) {
            try {
                valid = installed.sha256().equalsIgnoreCase(Digests.sha256(file));
            } catch (IOException failure) {
                valid = false;
            }
        }
        if (valid) {
            return new Outcome(installed.name(), installed.fileName(), OK, "");
        }
        String reason = inspection.valid() ? "checksum-or-size-mismatch" : inspection.reason();
        log.warn("Repairing " + installed.fileName() + " (" + reason + ")");
        Path target = file;
        String backup = "";
        try {
            PluginProvider provider = catalog.provider(installed.provider());
            if (provider == null || !provider.enabled()) {
                return new Outcome(installed.name(), installed.fileName(), FAILED, "source-unavailable");
            }
            CatalogEntry entry = provider.lookup(installed.projectId());
            VersionRef latest = UpdateService.latest(provider.versions(entry));
            if (latest == null) {
                throw new IOException("no-download");
            }
            String fileName = FileNames.jarName(latest.fileName(), entry.slug(), latest.version());
            target = folder.resolve(fileName).normalize();
            plugin.cleanup().cancelJar(target);
            if (Files.isRegularFile(file)) {
                backup = plugin.undo().backup(file);
            }
            DownloadEngine.Fetched fetched = engine.fetch(latest.downloadUrl(), target, latest.sha256(), null);
            if (!target.equals(file)) {
                plugin.cleanup().enqueueJar(file, "replaced by repair " + fileName);
                plugin.downloads().queueOldDataFolder(file, fetched.pluginName(), fileName);
            }
            state.putInstalled(new InstalledPlugin(installed.provider(), installed.projectId(), installed.slug(),
                    installed.name(), latest.version(), fileName, fetched.sha256(), fetched.size(),
                    System.currentTimeMillis()));
            cancelDataFolder(installed.name());
            InstalledPlugin previous = new InstalledPlugin(installed.provider(), installed.projectId(),
                    installed.slug(), installed.name(), installed.version(), target.getFileName().toString(),
                    installed.sha256(), installed.size(), installed.installedAt());
            plugin.undo().recordInstall(target, backup, previous, installed.key(), installed.name(),
                    latest.version());
            log.info("Repaired " + installed.name() + " as " + fileName);
            plugin.history().record("repair", installed.name(), latest.version(), latest.downloadUrl(),
                    target.toString(), REPAIRED);
            return new Outcome(installed.name(), fileName, REPAIRED, latest.version());
        } catch (IOException | RuntimeException failure) {
            plugin.undo().discard(backup);
            String detail = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
            log.error("Repair failed for " + installed.name() + ": " + detail);
            plugin.history().record("repair", installed.name(), installed.version(),
                    installed.provider() + ":" + installed.projectId(), target.toString(), FAILED);
            return new Outcome(installed.name(), installed.fileName(), FAILED, detail);
        }
    }

    private void cancelDataFolder(String name) {
        if (name == null || name.isBlank()) {
            return;
        }
        Path plugins = plugin.getDataFolder().getParentFile().toPath();
        plugin.cleanup().cancelDataFolder(plugins.resolve(name));
    }
}
