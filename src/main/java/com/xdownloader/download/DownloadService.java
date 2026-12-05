package com.xdownloader.download;

import com.xdownloader.XDownloader;
import com.xdownloader.catalog.CatalogEntry;
import com.xdownloader.catalog.VersionRef;
import com.xdownloader.config.Messages;
import com.xdownloader.config.PluginSettings;
import com.xdownloader.deps.ManifestReader;
import com.xdownloader.deps.PluginManifest;
import com.xdownloader.log.OperationLog;
import com.xdownloader.state.InstalledPlugin;
import com.xdownloader.state.PendingOperation;
import com.xdownloader.state.StateStore;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.ProgressView;
import com.xdownloader.ui.Theme;
import com.xdownloader.util.FileNames;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.bukkit.command.CommandSender;

/**
 * Owns every byte that reaches the server disk.
 *
 * <p>Workers are daemon threads so a reload never blocks shutdown; each transfer is
 * keyed so a double-click cannot start the same file twice. Chat callbacks are
 * handed back to the primary thread by {@link ProgressView}.
 */
public final class DownloadService {
    private final XDownloader plugin;
    private final PluginSettings settings;
    private final StateStore state;
    private final Messages messages;
    private final OperationLog log;
    private final DownloadEngine engine;
    private final ExecutorService pool;
    private final Set<String> inFlight = ConcurrentHashMap.newKeySet();

    public DownloadService(XDownloader plugin, PluginSettings settings, StateStore state, Messages messages,
            OperationLog log) {
        this.plugin = plugin;
        this.settings = settings;
        this.state = state;
        this.messages = messages;
        this.log = log;
        this.engine = new DownloadEngine(settings);
        this.pool = Executors.newFixedThreadPool(2, runnable -> {
            Thread thread = new Thread(runnable, "XDownloader-IO");
            thread.setDaemon(true);
            return thread;
        });
    }

    public void install(CommandSender requester, CatalogEntry entry, VersionRef version, boolean update) {
        if (version == null || version.downloadUrl() == null || version.downloadUrl().isBlank()) {
            Chat.send(requester, Chat.text(messages.get("download.no-version"), Theme.ERROR));
            return;
        }
        InstalledPlugin existing = state.findByKey(entry.provider() + ":" + entry.id());
        if (!update && existing != null && existing.version().equalsIgnoreCase(version.version())) {
            try {
                Path existingFile = settings.targetFolder(state).resolve(existing.fileName()).normalize();
                if (Files.isRegularFile(existingFile)) {
                    Chat.send(requester, Chat.text(messages.get("update.current", "name", entry.displayName(),
                            "version", existing.version()), Theme.OK));
                    return;
                }
            } catch (RuntimeException ignored) {
                // A broken folder setting should fall through to the normal error path.
            }
        }
        // A registered jar may be loaded and locked on Windows. Route it through
        // the staging path so the swap happens after the server releases it.
        boolean staged = update || existing != null;
        String key = entry.provider() + ":" + entry.id() + (staged ? ":update" : "");
        if (!inFlight.add(key)) {
            Chat.send(requester, Chat.text(messages.get("download.already-running", "plugin", entry.displayName()),
                    Theme.WARN));
            return;
        }
        String fileName = FileNames.jarName(version.fileName(), entry.slug(), version.version());
        ProgressView view = new ProgressView(plugin, messages, settings, requester, entry.displayName(),
                version.version());
        view.start();
        pool.submit(() -> {
            try {
                transfer(requester, view, entry, version, fileName, staged, update);
            } finally {
                inFlight.remove(key);
            }
        });
    }

    /** Fetch a direct link or a resolved marketplace URL outside the registry flow. */
    public void direct(CommandSender requester, String url, String suggestedName) {
        String key = "link:" + url;
        if (!inFlight.add(key)) {
            Chat.send(requester, Chat.text(messages.get("download.already-running", "plugin", suggestedName),
                    Theme.WARN));
            return;
        }
        ProgressView view = new ProgressView(plugin, messages, settings, requester, suggestedName, "link");
        view.start();
        pool.submit(() -> {
            Path target = null;
            String displayName = suggestedName;
            String versionLabel = "link";
            String backup = "";
            String linkKey = "link:" + Integer.toHexString(url.hashCode());
            InstalledPlugin previous = state.findByKey(linkKey);
            try {
                Path folder = settings.targetFolder(state);
                Files.createDirectories(folder);
                String fileName = FileNames.jarName(suggestedName, "download", "link");
                target = folder.resolve(fileName).normalize();
                plugin.cleanup().cancelJar(target);
                if (Files.isRegularFile(target)) {
                    backup = plugin.undo().backup(target);
                }
                DownloadEngine.Fetched fetched = engine.fetch(url, target, null, view::progress);
                displayName = fetched.pluginName() == null ? stripExtension(fileName)
                        : fetched.pluginName();
                versionLabel = fetched.pluginVersion() == null ? "linked" : fetched.pluginVersion();
                state.putInstalled(new InstalledPlugin("link", Integer.toHexString(url.hashCode()),
                        stripExtension(fileName), displayName, versionLabel, fileName, fetched.sha256(),
                        fetched.size(), System.currentTimeMillis()));
                cancelDataFolder(displayName);
                plugin.undo().recordInstall(target, backup, previous, linkKey, displayName, versionLabel);
                log.info("Linked file installed: " + fileName + " from " + url);
                plugin.history().record("link", displayName, versionLabel, url, target.toString(), "ok");
                view.complete(fileName, fetched.size(), false);
            } catch (IOException failure) {
                plugin.undo().discard(backup);
                log.warn("Link download failed for " + url + ": " + failure.getMessage());
                plugin.history().record("link", displayName, versionLabel, url,
                        target == null ? "-" : target.toString(), "failed");
                view.fail(describe(failure));
            } catch (RuntimeException failure) {
                plugin.undo().discard(backup);
                log.error("Link download crashed for " + url, failure);
                plugin.history().record("link", displayName, versionLabel, url,
                        target == null ? "-" : target.toString(), "failed");
                view.fail(describe(failure));
            } finally {
                inFlight.remove(key);
            }
        });
    }

    private void transfer(CommandSender requester, ProgressView view, CatalogEntry entry, VersionRef version,
            String fileName, boolean staged, boolean update) {
        Path target = null;
        String backup = "";
        String action = update ? "update" : "download";
        String source = entry.pageUrl() == null || entry.pageUrl().isBlank()
                ? version.downloadUrl() : entry.pageUrl();
        try {
            Path folder = settings.targetFolder(state);
            Files.createDirectories(folder);
            target = folder.resolve(fileName).normalize();
            plugin.cleanup().cancelJar(target);
            long now = System.currentTimeMillis();
            if (staged) {
                Path staging = plugin.getDataFolder().toPath().resolve("staging");
                Files.createDirectories(staging);
                Path stagedFile = staging.resolve(fileName).normalize();
                DownloadEngine.Fetched fetched = engine.fetch(version.downloadUrl(), stagedFile, version.sha256(),
                        view::progress);
                InstalledPlugin previous = state.findByKey(entry.provider() + ":" + entry.id());
                String previousFile = previous == null ? null : folder.resolve(previous.fileName()).toString();
                Path queuedJar = null;
                Path queuedFolder = null;
                if (previous != null) {
                    Path previousPath = folder.resolve(previous.fileName()).toAbsolutePath().normalize();
                    if (!previousPath.equals(target)) {
                        plugin.cleanup().enqueueJar(previousPath, "replaced by " + fileName);
                        queuedJar = previousPath;
                        queuedFolder = queueOldDataFolder(previousPath, fetched.pluginName(), fileName);
                    }
                }
                state.addPending(new PendingOperation(stagedFile.toString(), target.toString(), previousFile,
                        null, now, 0));
                state.putInstalled(new InstalledPlugin(entry.provider(), entry.id(), entry.slug(),
                        entry.displayName(), version.version(), fileName, fetched.sha256(), fetched.size(), now));
                cancelDataFolder(entry.displayName());
                plugin.undo().recordStaged(stagedFile, target, previous, queuedJar, queuedFolder,
                        entry.displayName(), version.version());
                plugin.updates().forget(entry.provider() + ":" + entry.id());
                log.info("Staged update for " + entry.displayName() + " " + version.version());
                plugin.history().record(action, entry.displayName(), version.version(), source,
                        target.toString(), "staged");
                view.complete(fileName, fetched.size(), true);
                return;
            }
            if (Files.isRegularFile(target)) {
                backup = plugin.undo().backup(target);
            }
            DownloadEngine.Fetched fetched = engine.fetch(version.downloadUrl(), target, version.sha256(),
                    view::progress);
            state.putInstalled(new InstalledPlugin(entry.provider(), entry.id(), entry.slug(), entry.displayName(),
                    version.version(), fileName, fetched.sha256(), fetched.size(), now));
            cancelDataFolder(entry.displayName());
            plugin.undo().recordInstall(target, backup, null, entry.provider() + ":" + entry.id(),
                    entry.displayName(), version.version());
            plugin.updates().forget(entry.provider() + ":" + entry.id());
            log.info("Installed " + entry.displayName() + " " + version.version() + " as " + fileName);
            plugin.history().record(action, entry.displayName(), version.version(), source,
                    target.toString(), "ok");
            view.complete(fileName, fetched.size(), false);
        } catch (IOException failure) {
            plugin.undo().discard(backup);
            log.warn("Download failed for " + entry.displayName() + ": " + failure.getMessage());
            plugin.history().record(action, entry.displayName(), version.version(), source,
                    target == null ? "-" : target.toString(), "failed");
            view.fail(describe(failure));
        } catch (RuntimeException failure) {
            plugin.undo().discard(backup);
            log.error("Download crashed for " + entry.displayName(), failure);
            plugin.history().record(action, entry.displayName(), version.version(), source,
                    target == null ? "-" : target.toString(), "failed");
            view.fail(describe(failure));
        }
    }

    private void cancelDataFolder(String name) {
        if (name == null || name.isBlank()) {
            return;
        }
        Path plugins = plugin.getDataFolder().getParentFile().toPath();
        plugin.cleanup().cancelDataFolder(plugins.resolve(name));
    }

    /** Queues the old data folder only when a renamed jar changes its folder name. */
    public Path queueOldDataFolder(Path oldJar, String newName, String fileName) {
        if (!Files.isRegularFile(oldJar)) {
            return null;
        }
        PluginManifest manifest = ManifestReader.read(oldJar);
        if (manifest == null || manifest.name() == null || manifest.name().isBlank()) {
            return null;
        }
        String replacement = newName == null || newName.isBlank() ? stripExtension(fileName) : newName;
        if (manifest.name().equalsIgnoreCase(replacement)) {
            return null;
        }
        Path plugins = plugin.getDataFolder().getParentFile().toPath();
        Path folder = plugins.resolve(manifest.name());
        plugin.cleanup().enqueueDataFolder(folder, "renamed to " + replacement);
        return folder;
    }

    private String describe(Throwable failure) {
        String message = failure.getMessage();
        if (message == null || message.isBlank()) {
            return failure.getClass().getSimpleName();
        }
        if (message.startsWith("invalid-jar")) {
            return messages.get("download.invalid-jar");
        }
        if (message.startsWith("checksum-mismatch")) {
            return messages.get("download.checksum");
        }
        return message.length() > 140 ? message.substring(0, 140) : message;
    }

    private static String stripExtension(String fileName) {
        int dot = fileName.toLowerCase(Locale.ROOT).lastIndexOf(".jar");
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    public void shutdown() {
        pool.shutdownNow();
        try {
            pool.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
