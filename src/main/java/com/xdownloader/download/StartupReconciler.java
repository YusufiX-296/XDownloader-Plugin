package com.xdownloader.download;

import com.xdownloader.cleanup.CleanupQueue;
import com.xdownloader.log.OperationLog;
import com.xdownloader.state.PendingOperation;
import com.xdownloader.state.StateStore;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.List;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Applies queued swaps during startup, while the old plugin is not running and
 * its jar is not held open.
 *
 * <p>The staged jar is moved first, then the old jar and data folder are removed.
 * A failed move therefore leaves the previous, working jar in place. Data folders
 * go through the durable cleanup queue so an active folder is never deleted.
 */
public final class StartupReconciler {
    private final JavaPlugin plugin;
    private final StateStore state;
    private final OperationLog log;
    private final CleanupQueue cleanup;

    public StartupReconciler(JavaPlugin plugin, StateStore state, OperationLog log, CleanupQueue cleanup) {
        this.plugin = plugin;
        this.state = state;
        this.log = log;
        this.cleanup = cleanup;
    }

    public void reconcile() {
        List<PendingOperation> operations = state.pending();
        if (operations.isEmpty()) {
            return;
        }
        log.info("Applying " + operations.size() + " pending update(s) before startup completes");
        for (PendingOperation operation : operations) {
            if (apply(operation)) {
                state.removePending(operation);
            } else {
                state.replacePending(operation, operation.withAttempt());
            }
        }
    }

    /**
     * Moves staged jars into place while the server is stopping, when the old jar
     * is no longer being read by the class loader. The pending row stays in state
     * so the next startup can remove the old data folder even though the staged
     * file is already gone.
     */
    public void applyOnShutdown() {
        for (PendingOperation operation : state.pending()) {
            Path staged = Paths.get(operation.stagedFile()).toAbsolutePath().normalize();
            Path target = Paths.get(operation.targetFile()).toAbsolutePath().normalize();
            if (!Files.isRegularFile(staged)) {
                continue;
            }
            cleanup.cancelJar(target);
            try {
                try {
                    move(staged, target);
                } catch (IOException locked) {
                    // Windows refuses to rename a jar the class loader still holds.
                    // Replacing by delete also fails; a direct stream write succeeds.
                    // The next start loads the new bytes.
                    try (OutputStream out = Files.newOutputStream(target, StandardOpenOption.WRITE,
                            StandardOpenOption.TRUNCATE_EXISTING)) {
                        Files.copy(staged, out);
                    }
                    Files.deleteIfExists(staged);
                    log.warn("Staged update was copied over a locked jar; restart is required: "
                            + target.getFileName());
                }
                if (operation.previousFile() != null) {
                    Path previous = Paths.get(operation.previousFile()).toAbsolutePath().normalize();
                    if (!previous.equals(target)) {
                        Files.deleteIfExists(previous);
                    }
                }
                log.info("Staged update applied on shutdown: " + target.getFileName());
            } catch (IOException failure) {
                log.warn("Could not move staged update on shutdown: " + failure.getMessage());
            }
        }
        state.save();
    }

    private boolean apply(PendingOperation operation) {
        Path staged = Paths.get(operation.stagedFile()).toAbsolutePath().normalize();
        Path target = Paths.get(operation.targetFile()).toAbsolutePath().normalize();
        try {
            if (!Files.isRegularFile(staged)) {
                queueDataFolder(operation.dataFolder(), target);
                log.info("Staged update was already applied; finished cleanup for " + target.getFileName());
                return true;
            }
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            cleanup.cancelJar(target);
            move(staged, target);
            if (operation.previousFile() != null) {
                Path previous = Paths.get(operation.previousFile()).toAbsolutePath().normalize();
                if (!previous.equals(target)) {
                    Files.deleteIfExists(previous);
                }
            }
            queueDataFolder(operation.dataFolder(), target);
            log.info("Applied staged update: " + target.getFileName());
            return true;
        } catch (IOException failure) {
            log.error("Could not apply staged update for " + target.getFileName() + ": " + failure.getMessage());
            return false;
        }
    }

    private static void move(Path staged, Path target) throws IOException {
        try {
            Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException fallback) {
            Files.move(staged, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void queueDataFolder(String name, Path target) {
        if (name == null || name.isBlank() || name.contains("/") || name.contains("\\")
                || name.equals(".") || name.equals("..")) {
            if (name != null) {
                log.warn("Refusing unsafe data folder name: " + name);
            }
            return;
        }
        File parent = plugin.getDataFolder().getParentFile();
        if (parent == null) {
            log.warn("No plugins directory; refusing to delete data folder: " + name);
            return;
        }
        Path pluginsFolder = parent.toPath().toAbsolutePath().normalize();
        Path folder = pluginsFolder.resolve(name).normalize();
        if (!folder.startsWith(pluginsFolder) || folder.equals(plugin.getDataFolder().toPath().toAbsolutePath().normalize())) {
            log.warn("Refusing to delete data folder outside the plugins directory: " + name);
            return;
        }
        cleanup.enqueueDataFolder(folder, "replaced by " + target.getFileName());
    }
}
