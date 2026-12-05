package com.xdownloader.command;

import com.xdownloader.XDownloader;
import com.xdownloader.catalog.CatalogEntry;
import com.xdownloader.catalog.CatalogService;
import com.xdownloader.catalog.VersionRef;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import com.xdownloader.update.UpdateService;
import com.xdownloader.util.Schedules;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import org.bukkit.command.CommandSender;

/** Catalogue search with direct installation for an unambiguous name. */
public final class DownloadCommand implements SubCommand {
    private final XDownloader plugin;

    public DownloadCommand(XDownloader plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "download";
    }

    @Override
    public List<String> aliases() {
        return List.of("indir");
    }

    @Override
    public String usageKey() {
        return "usage.download";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        String query = String.join(" ", args).trim();
        Chat.send(sender, Chat.text(plugin.messages().get("catalog.searching", "query",
                query.isEmpty() ? plugin.messages().get("catalog.popular") : query), Theme.MUTED));
        Schedules.async(plugin, () -> {
            CatalogService.SearchReport report = plugin.catalog().search(query, plugin.settings().pageSize());
            CatalogEntry direct = chooseDirect(query, report.entries());
            Schedules.sync(plugin, () -> {
                if (direct == null) {
                    plugin.screens().search(sender, report);
                } else {
                    install(sender, direct);
                }
            });
        });
    }

    /** Exact slug/name wins; a single search hit is also unambiguous. */
    private static CatalogEntry chooseDirect(String query, List<CatalogEntry> entries) {
        if (query == null || query.isBlank() || entries.isEmpty()) {
            return null;
        }
        String wanted = normalize(query);
        for (CatalogEntry entry : entries) {
            if (normalize(entry.slug()).equals(wanted) || normalize(entry.displayName()).equals(wanted)) {
                return entry;
            }
        }
        return entries.size() == 1 ? entries.get(0) : null;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[\\s_-]+", "");
    }

    private void install(CommandSender sender, CatalogEntry entry) {
        Chat.send(sender, Chat.text(plugin.messages().get("catalog.resolving"), Theme.MUTED));
        Schedules.async(plugin, () -> {
            try {
                List<VersionRef> versions = plugin.catalog().versions(entry.provider(), entry);
                VersionRef latest = UpdateService.latest(versions);
                if (latest == null) {
                    Schedules.sync(plugin, () -> Chat.send(sender, Chat.text(
                            plugin.messages().get("download.no-version"), Theme.ERROR)));
                    return;
                }
                Schedules.sync(plugin, () -> plugin.downloads().install(sender, entry, latest, false));
            } catch (IOException | RuntimeException failure) {
                Schedules.sync(plugin, () -> Chat.send(sender, Chat.text(
                        plugin.messages().get("catalog.lookup-failed", "reason",
                                DetailCommand.describe(failure)), Theme.ERROR)));
            }
        });
    }
}
