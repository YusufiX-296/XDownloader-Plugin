package com.xdownloader;

import com.xdownloader.catalog.CatalogService;
import com.xdownloader.cleanup.CleanupQueue;
import com.xdownloader.command.CommandRouter;
import com.xdownloader.config.AccessControl;
import com.xdownloader.config.Messages;
import com.xdownloader.config.PluginSettings;
import com.xdownloader.deps.DependencyService;
import com.xdownloader.download.DownloadService;
import com.xdownloader.download.StartupReconciler;
import com.xdownloader.history.HistoryStore;
import com.xdownloader.link.LinkResolver;
import com.xdownloader.listener.ConfigureInputListener;
import com.xdownloader.listener.JoinListener;
import com.xdownloader.log.OperationLog;
import com.xdownloader.repair.RepairService;
import com.xdownloader.state.StateStore;
import com.xdownloader.ui.Screens;
import com.xdownloader.undo.UndoService;
import com.xdownloader.update.UpdateService;
import com.xdownloader.util.Schedules;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/** Plugin entry point; wires the services and owns their lifetime. */
public final class XDownloader extends JavaPlugin {
    private PluginSettings settings;
    private StateStore state;
    private Messages messages;
    private OperationLog log;
    private AccessControl access;
    private CatalogService catalog;
    private HistoryStore history;
    private CleanupQueue cleanup;
    private UndoService undo;
    private DependencyService deps;
    private DownloadService downloads;
    private UpdateService updates;
    private RepairService repairs;
    private LinkResolver links;
    private Screens screens;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        state = new StateStore(this);
        settings = new PluginSettings(this);
        log = new OperationLog(getLogger(), settings.logBufferLines());
        messages = Messages.load(this, state.language());
        access = new AccessControl(state);
        catalog = new CatalogService(settings, log);
        history = new HistoryStore(this);
        cleanup = new CleanupQueue(this, settings, log);
        undo = new UndoService(this, settings, state, messages, log);
        deps = new DependencyService(this, settings, state, catalog, log);
        screens = new Screens(messages, settings);
        downloads = new DownloadService(this, settings, state, messages, log);
        updates = new UpdateService(this, settings, state, catalog, messages, log, access);
        repairs = new RepairService(this, settings, state, catalog, messages, log);
        links = new LinkResolver(settings, catalog);

        new StartupReconciler(this, state, log, cleanup).reconcile();
        cleanup.applyAll();

        CommandRouter router = new CommandRouter(this);
        PluginCommand command = getCommand("xd");
        if (command == null) {
            log.error("Command xd is missing from plugin.yml; disabling");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        command.setExecutor(router);
        command.setTabCompleter(router);
        getServer().getPluginManager().registerEvents(new JoinListener(this), this);
        getServer().getPluginManager().registerEvents(new ConfigureInputListener(router), this);

        if (settings.automaticUpdateChecks()) {
            long period = Math.max(20L, settings.updateIntervalMinutes() * 60L * 20L);
            Schedules.syncLater(this, () -> {
                updates.checkAsync(null);
                Schedules.asyncTimer(this, () -> updates.checkAsync(null), period, period);
            }, 100L);
        }
        log.info("XDownloader enabled; setup " + (state.completed() ? "complete" : "pending") + ".");
    }

    @Override
    public void onDisable() {
        if (downloads != null) {
            downloads.shutdown();
        }
        if (state != null) {
            new StartupReconciler(this, state, log, cleanup).applyOnShutdown();
            state.save();
        }
        if (log != null) {
            log.info("XDownloader disabled.");
        }
    }

    /** Re-reads config.yml; the registry and wizard answers stay untouched. */
    public void reloadPlugin() {
        settings.reload();
        messages.setActive(state.language());
        catalog = new CatalogService(settings, log);
        deps = new DependencyService(this, settings, state, catalog, log);
        updates = new UpdateService(this, settings, state, catalog, messages, log, access);
        repairs = new RepairService(this, settings, state, catalog, messages, log);
        links = new LinkResolver(settings, catalog);
        screens = new Screens(messages, settings);
        log.info("Configuration reloaded.");
    }

    public PluginSettings settings() {
        return settings;
    }

    public StateStore state() {
        return state;
    }

    public Messages messages() {
        return messages;
    }

    public OperationLog log() {
        return log;
    }

    public AccessControl access() {
        return access;
    }

    public CatalogService catalog() {
        return catalog;
    }

    public HistoryStore history() {
        return history;
    }

    public CleanupQueue cleanup() {
        return cleanup;
    }

    public UndoService undo() {
        return undo;
    }

    public DependencyService deps() {
        return deps;
    }

    public DownloadService downloads() {
        return downloads;
    }

    public UpdateService updates() {
        return updates;
    }

    public RepairService repairs() {
        return repairs;
    }

    public LinkResolver links() {
        return links;
    }

    public Screens screens() {
        return screens;
    }
}
