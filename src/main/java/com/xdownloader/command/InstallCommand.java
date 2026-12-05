package com.xdownloader.command;

import com.xdownloader.XDownloader;
import com.xdownloader.catalog.CatalogEntry;
import com.xdownloader.catalog.VersionRef;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import com.xdownloader.update.UpdateService;
import com.xdownloader.util.Schedules;
import java.io.IOException;
import java.util.List;
import org.bukkit.command.CommandSender;

/** Provider/id download used by every install button. */
public final class InstallCommand implements SubCommand {
    private final XDownloader plugin;

    public InstallCommand(XDownloader plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "install";
    }

    @Override
    public String usageKey() {
        return "usage.install";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length < 2) {
            Chat.send(sender, Chat.text(plugin.messages().get(usageKey()), Theme.WARN));
            return;
        }
        String provider = args[0];
        String id = args[1];
        Chat.send(sender, Chat.text(plugin.messages().get("catalog.resolving"), Theme.MUTED));
        Schedules.async(plugin, () -> {
            try {
                CatalogEntry entry = plugin.catalog().lookup(provider, id);
                List<VersionRef> versions = plugin.catalog().versions(provider, entry);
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
