package com.xdownloader.update;

import com.xdownloader.catalog.CatalogEntry;
import com.xdownloader.catalog.CatalogService;
import com.xdownloader.catalog.PluginProvider;
import com.xdownloader.catalog.VersionRef;
import com.xdownloader.config.AccessControl;
import com.xdownloader.config.Messages;
import com.xdownloader.config.PluginSettings;
import com.xdownloader.log.OperationLog;
import com.xdownloader.state.InstalledPlugin;
import com.xdownloader.state.StateStore;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import com.xdownloader.util.Schedules;
import com.xdownloader.util.Semver;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Periodically compares the registry against each marketplace and remembers what
 * is newer. Notification wording is fixed by the product spec for Turkish and
 * localised for the other six languages.
 */
public final class UpdateService {
    private final JavaPlugin plugin;
    private final PluginSettings settings;
    private final StateStore state;
    private final CatalogService catalog;
    private final Messages messages;
    private final OperationLog log;
    private final AccessControl access;
    private final Map<String, AvailableUpdate> available = new ConcurrentHashMap<>();
    private final java.util.Set<String> notified = ConcurrentHashMap.newKeySet();
    private volatile boolean checking;

    public UpdateService(JavaPlugin plugin, PluginSettings settings, StateStore state, CatalogService catalog,
            Messages messages, OperationLog log, AccessControl access) {
        this.plugin = plugin;
        this.settings = settings;
        this.state = state;
        this.catalog = catalog;
        this.messages = messages;
        this.log = log;
        this.access = access;
    }

    public record AvailableUpdate(InstalledPlugin installed, CatalogEntry entry, VersionRef latest) {
    }

    public Collection<AvailableUpdate> available() {
        return List.copyOf(available.values());
    }

    public boolean hasUpdates() {
        return !available.isEmpty();
    }

    public boolean checking() {
        return checking;
    }

    public void remember(AvailableUpdate update) {
        available.put(update.installed().key(), update);
    }

    /** Drops a cached update after it has been installed. */
    public void forget(String key) {
        if (key != null) {
            available.remove(key);
            notified.removeIf(entry -> entry.startsWith(key + "@"));
        }
    }

    public AvailableUpdate find(String nameOrKey) {
        for (AvailableUpdate update : available.values()) {
            InstalledPlugin installed = update.installed();
            if (installed.key().equalsIgnoreCase(nameOrKey)
                    || installed.name().equalsIgnoreCase(nameOrKey)
                    || installed.slug().equalsIgnoreCase(nameOrKey)) {
                return update;
            }
        }
        return null;
    }

    public void checkAsync(Runnable after) {
        if (checking) {
            if (after != null) {
                after.run();
            }
            return;
        }
        checking = true;
        Schedules.async(plugin, () -> {
            Map<String, AvailableUpdate> found = new LinkedHashMap<>();
            List<String> failures = new ArrayList<>();
            for (InstalledPlugin installed : state.installed()) {
                if (!"modrinth".equals(installed.provider()) && !"modrinth-black".equals(installed.provider())
                        && !"hangar".equals(installed.provider()) && !"curseforge".equals(installed.provider())) {
                    continue;
                }
                try {
                    AvailableUpdate update = checkOne(installed);
                    if (update != null) {
                        found.put(installed.key(), update);
                    }
                } catch (IOException | RuntimeException failure) {
                    failures.add(installed.name() + ": " + failure.getMessage());
                    log.warn("Update check failed for " + installed.name() + ": " + failure.getMessage());
                }
            }
            Schedules.sync(plugin, () -> {
                available.clear();
                available.putAll(found);
                notified.removeIf(entry -> {
                    int at = entry.lastIndexOf('@');
                    return at <= 0 || !found.containsKey(entry.substring(0, at));
                });
                checking = false;
                log.info("Update check finished: " + found.size() + " update(s), " + failures.size()
                        + " source error(s)");
                notifyNew();
                if (after != null) {
                    after.run();
                }
            });
        });
    }

    /** Runs on a worker thread; returns {@code null} when the installed copy is current. */
    public AvailableUpdate checkOne(InstalledPlugin installed) throws IOException {
        PluginProvider provider = catalog.provider(installed.provider());
        if (provider == null || !provider.enabled()) {
            return null;
        }
        CatalogEntry entry = provider.lookup(installed.projectId());
        VersionRef latest = latest(provider.versions(entry));
        if (latest == null || !Semver.isNewer(latest.version(), installed.version())) {
            return null;
        }
        return new AvailableUpdate(installed, entry, latest);
    }

    public static VersionRef latest(List<VersionRef> versions) {
        return versions.stream()
                .filter(version -> version.downloadUrl() != null && !version.downloadUrl().isBlank())
                .max(Comparator.comparing(VersionRef::version, (left, right) -> Semver.compare(left, right)))
                .orElse(null);
    }

    private void notifyNew() {
        boolean fresh = false;
        for (AvailableUpdate update : available.values()) {
            if (notified.add(update.installed().key() + "@" + update.latest().version())) {
                fresh = true;
            }
        }
        if (!fresh) {
            return;
        }
        String notice = messages.get("update.notify");
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (access.isAuthorized(player)) {
                Chat.send(player, Chat.text(notice, Theme.ACCENT));
            }
        }
        log.info(notice);
    }

    public void notifyJoin(Player player) {
        if (!settings.notifyOnJoin() || available.isEmpty() || !access.isAuthorized(player)) {
            return;
        }
        Chat.send(player, Chat.text(messages.get("update.notify"), Theme.ACCENT));
    }
}
