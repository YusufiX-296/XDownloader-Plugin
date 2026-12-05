package com.xdownloader.undo;

import com.xdownloader.XDownloader;
import com.xdownloader.config.ConfigFile;
import com.xdownloader.config.Messages;
import com.xdownloader.config.PluginSettings;
import com.xdownloader.log.OperationLog;
import com.xdownloader.state.InstalledPlugin;
import com.xdownloader.state.PendingOperation;
import com.xdownloader.state.StateStore;
import com.xdownloader.util.Digests;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/**
 * Rolls back the most recent reversible action.
 *
 * <p>Jars are backed up before replacement. A jar the class loader still holds
 * is handled the same way as an update: queue the replacement and let the next
 * restart move the verified bytes into place.
 */
public final class UndoService {
    public static final String INSTALL = "install";
    public static final String REPLACE = "replace";
    public static final String STAGED = "staged";
    public static final String ALLOW_ADD = "allow-add";
    public static final String ALLOW_REMOVE = "allow-remove";
    public static final String CONFIG = "config";

    public record Outcome(String status, String kind, String subject, String reason, boolean reload) {
    }

    private final XDownloader plugin;
    private final PluginSettings settings;
    private final StateStore state;
    private final Messages messages;
    private final OperationLog log;
    private final UndoStore store;

    public UndoService(XDownloader plugin, PluginSettings settings, StateStore state, Messages messages,
            OperationLog log) {
        this.plugin = plugin;
        this.settings = settings;
        this.state = state;
        this.messages = messages;
        this.log = log;
        this.store = new UndoStore(plugin);
    }

    public String backup(Path jar) throws IOException {
        return store.backup(jar);
    }

    public void discard(String backupName) {
        store.release(backupName);
    }

    public void recordInstall(Path target, String backupName, InstalledPlugin previous, String registryKey,
            String name, String version) {
        if (target == null) {
            return;
        }
        boolean replaced = backupName != null && !backupName.isBlank();
        store.push(new UndoStore.Action(System.currentTimeMillis(),
                replaced ? REPLACE : INSTALL, "", target.toString(), value(backupName), value(registryKey),
                previous == null ? "" : previous.provider(), previous == null ? "" : previous.projectId(),
                previous == null ? "" : previous.slug(), name == null ? "" : name,
                previous == null ? value(version) : previous.version(),
                previous == null ? "" : previous.fileName(), previous == null ? "" : previous.sha256(),
                previous == null ? 0L : previous.size(), previous == null ? 0L : previous.installedAt(),
                previous != null, "", "", "", ""));
    }

    public void recordStaged(Path staged, Path target, InstalledPlugin previous, Path cleanupJar,
            Path cleanupFolder, String name, String version) {
        if (staged == null || target == null) {
            return;
        }
        store.push(new UndoStore.Action(System.currentTimeMillis(), STAGED, "", target.toString(),
                staged.toString(), previous == null ? "" : previous.key(),
                previous == null ? "" : previous.provider(), previous == null ? "" : previous.projectId(),
                previous == null ? "" : previous.slug(), name == null ? "" : name,
                previous == null ? value(version) : previous.version(),
                previous == null ? "" : previous.fileName(), previous == null ? "" : previous.sha256(),
                previous == null ? 0L : previous.size(), previous == null ? 0L : previous.installedAt(),
                previous != null, cleanupJar == null ? "" : cleanupJar.toString(),
                cleanupFolder == null ? "" : cleanupFolder.toString(), "", ""));
    }

    public void recordAllowAdd(String player) {
        store.push(new UndoStore.Action(System.currentTimeMillis(), ALLOW_ADD, player, "", "", "", "",
                "", "", player, "", "", "", 0L, 0L, false, "", "", "", ""));
    }

    public void recordAllowRemove(String player) {
        store.push(new UndoStore.Action(System.currentTimeMillis(), ALLOW_REMOVE, player, "", "", "", "",
                "", "", player, "", "", "", 0L, 0L, false, "", "", "", ""));
    }

    public void recordConfig(String key, String oldValue, String newValue) {
        store.push(new UndoStore.Action(System.currentTimeMillis(), CONFIG, key, "", "", "", "", "", "",
                key, "", "", "", 0L, 0L, false, "", "", value(oldValue),
                "sha256:" + Digests.sha256(newValue)));
    }

    public Outcome undoNext() {
        UndoStore.Action action = store.pop();
        if (action == null) {
            return new Outcome("none", "", "", "", false);
        }
        try {
            return switch (action.kind()) {
                case INSTALL -> undoInstall(action);
                case REPLACE -> undoReplace(action);
                case STAGED -> undoStaged(action);
                case ALLOW_ADD -> undoAllowAdd(action);
                case ALLOW_REMOVE -> undoAllowRemove(action);
                case CONFIG -> undoConfig(action);
                default -> new Outcome("stale", action.kind(), action.subject(), "unknown-action", false);
            };
        } catch (IOException | RuntimeException failure) {
            store.push(action);
            String reason = failure.getMessage() == null ? failure.getClass().getSimpleName()
                    : failure.getMessage();
            log.warn("Undo failed for " + action.kind() + " " + action.subject() + ": " + reason);
            return new Outcome("failed", action.kind(), action.subject(), reason, false);
        }
    }

    private Outcome undoInstall(UndoStore.Action action) throws IOException {
        Path target = Paths.get(action.targetPath()).toAbsolutePath().normalize();
        boolean restart = deleteOrQueue(target);
        if (action.registryKey() != null && !action.registryKey().isBlank()) {
            state.removeInstalled(action.registryKey());
        }
        recordHistory(action, target.toString(), restart ? "staged" : "ok");
        return new Outcome(restart ? "restart" : "ok", action.kind(), action.pluginName(), "", false);
    }

    private Outcome undoReplace(UndoStore.Action action) throws IOException {
        Path target = Paths.get(action.targetPath()).toAbsolutePath().normalize();
        Path backup = store.resolve(action.assetPath());
        if (backup == null || !Files.isRegularFile(backup)) {
            return new Outcome("stale", action.kind(), action.pluginName(), "backup-missing", false);
        }
        plugin.cleanup().cancelJar(target);
        boolean restart = restore(backup, target);
        restoreRegistry(action);
        store.release(action.assetPath());
        recordHistory(action, target.toString(), restart ? "staged" : "ok");
        return new Outcome(restart ? "restart" : "ok", action.kind(), action.pluginName(), "", false);
    }

    private Outcome undoStaged(UndoStore.Action action) throws IOException {
        Path target = Paths.get(action.targetPath()).toAbsolutePath().normalize();
        Path staged = action.assetPath() == null || action.assetPath().isBlank()
                ? null : Paths.get(action.assetPath()).toAbsolutePath().normalize();
        if (staged == null || !Files.isRegularFile(staged)) {
            return new Outcome("stale", action.kind(), action.pluginName(), "update-already-applied", false);
        }
        Files.deleteIfExists(staged);
        for (PendingOperation operation : state.pending()) {
            Path pendingTarget = Paths.get(operation.targetFile()).toAbsolutePath().normalize();
            if (pendingTarget.equals(target)) {
                state.removePending(operation);
            }
        }
        if (action.cleanupJar() != null && !action.cleanupJar().isBlank()) {
            plugin.cleanup().cancelJar(Paths.get(action.cleanupJar()));
        }
        if (action.cleanupFolder() != null && !action.cleanupFolder().isBlank()) {
            plugin.cleanup().cancelDataFolder(Paths.get(action.cleanupFolder()));
        }
        restoreRegistry(action);
        recordHistory(action, target.toString(), "ok");
        return new Outcome("ok", action.kind(), action.pluginName(), "", false);
    }

    private Outcome undoAllowAdd(UndoStore.Action action) {
        if (!state.isAllowed(action.subject())) {
            return new Outcome("stale", action.kind(), action.subject(), "not-present", false);
        }
        state.disallow(action.subject());
        plugin.history().record("undo", action.subject(), "-", "allowlist", "-", "ok");
        return new Outcome("ok", action.kind(), action.subject(), "", false);
    }

    private Outcome undoAllowRemove(UndoStore.Action action) {
        if (state.isAllowed(action.subject())) {
            return new Outcome("stale", action.kind(), action.subject(), "already-present", false);
        }
        state.allow(action.subject());
        plugin.history().record("undo", action.subject(), "-", "allowlist", "-", "ok");
        return new Outcome("ok", action.kind(), action.subject(), "", false);
    }

    private Outcome undoConfig(UndoStore.Action action) throws IOException {
        Path config = plugin.getDataFolder().toPath().resolve("config.yml");
        String current = ConfigFile.getString(config, action.subject());
        String expected = action.newValue() == null ? "" : action.newValue();
        String fingerprint = expected.startsWith("sha256:") ? expected
                : "sha256:" + Digests.sha256(expected);
        if (!("sha256:" + Digests.sha256(current)).equals(fingerprint)) {
            return new Outcome("stale", action.kind(), action.subject(), "config-changed", false);
        }
        ConfigFile.setString(config, action.subject(), action.oldValue());
        plugin.history().record("undo", "config.yml", "-", "config.yml", action.subject(), "ok");
        return new Outcome("ok", action.kind(), action.subject(), "", true);
    }

    private void restoreRegistry(UndoStore.Action action) {
        if (!action.hadPrevious()) {
            if (action.registryKey() != null && !action.registryKey().isBlank()) {
                state.removeInstalled(action.registryKey());
            }
            return;
        }
        state.putInstalled(new InstalledPlugin(action.provider(), action.projectId(), action.slug(),
                action.pluginName(), action.version(), action.fileName(), action.sha256(), action.size(),
                action.installedAt()));
    }

    private void recordHistory(UndoStore.Action action, String target, String status) {
        plugin.history().record("undo", action.pluginName(), action.version(), "undo", target, status);
    }

    private boolean deleteOrQueue(Path target) throws IOException {
        if (!Files.exists(target)) {
            return false;
        }
        try {
            Files.delete(target);
            return false;
        } catch (IOException locked) {
            plugin.cleanup().enqueueJar(target, "undo install");
            return true;
        }
    }

    private boolean restore(Path backup, Path target) throws IOException {
        try {
            Files.copy(backup, target, StandardCopyOption.REPLACE_EXISTING);
            return false;
        } catch (IOException locked) {
            Path staging = plugin.getDataFolder().toPath().resolve("staging");
            Files.createDirectories(staging);
            Path staged = staging.resolve("undo-" + UUID.randomUUID().toString().substring(0, 8) + ".jar");
            Files.copy(backup, staged, StandardCopyOption.REPLACE_EXISTING);
            for (PendingOperation operation : state.pending()) {
                Path pendingTarget = Paths.get(operation.targetFile()).toAbsolutePath().normalize();
                if (pendingTarget.equals(target.toAbsolutePath().normalize())) {
                    state.removePending(operation);
                }
            }
            state.addPending(new PendingOperation(staged.toString(), target.toString(), target.toString(), null,
                    System.currentTimeMillis(), 0));
            return true;
        }
    }

    private static String value(String value) {
        return value == null ? "" : value;
    }

    public int pending() {
        return store.size();
    }

    public Messages messages() {
        return messages;
    }

    public PluginSettings settings() {
        return settings;
    }
}
