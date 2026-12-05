package com.xdownloader.command;

import com.xdownloader.XDownloader;
import com.xdownloader.state.InstalledPlugin;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import com.xdownloader.update.UpdateService;
import com.xdownloader.util.Schedules;
import java.io.IOException;
import java.util.Collection;
import org.bukkit.command.CommandSender;

/** Checks everything, or updates one installed plugin immediately. */
public final class UpdateCommand implements SubCommand {
    private final XDownloader plugin;

    public UpdateCommand(XDownloader plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "update";
    }

    @Override
    public String usageKey() {
        return "usage.update";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            Chat.send(sender, Chat.text(plugin.messages().get("update.checking"), Theme.MUTED));
            plugin.updates().checkAsync(() -> {
                recordCheck(plugin.updates().available());
                plugin.screens().updates(sender, plugin.updates().available());
            });
            return;
        }
        String target = String.join(" ", args).trim();
        UpdateService.AvailableUpdate cached = plugin.updates().find(target);
        if (cached != null) {
            plugin.downloads().install(sender, cached.entry(), cached.latest(), true);
            return;
        }
        InstalledPlugin installed = plugin.state().findInstalled(target);
        if (installed == null) {
            Chat.send(sender, Chat.text(plugin.messages().get("update.not-installed", "name", target),
                    Theme.ERROR));
            return;
        }
        Chat.send(sender, Chat.text(plugin.messages().get("update.checking-one", "name", installed.name()),
                Theme.MUTED));
        Schedules.async(plugin, () -> {
            try {
                UpdateService.AvailableUpdate update = plugin.updates().checkOne(installed);
                Schedules.sync(plugin, () -> {
                    if (update == null) {
                        plugin.history().record("update", installed.name(), installed.version(),
                                installed.provider(), "-", "checked");
                        Chat.send(sender, Chat.text(plugin.messages().get("update.current", "name",
                                installed.name(), "version", installed.version()), Theme.OK));
                        return;
                    }
                    plugin.updates().remember(update);
                    plugin.downloads().install(sender, update.entry(), update.latest(), true);
                });
            } catch (IOException | RuntimeException failure) {
                plugin.history().record("update", installed.name(), installed.version(),
                        installed.provider(), "-", "failed");
                Schedules.sync(plugin, () -> Chat.send(sender, Chat.text(
                        plugin.messages().get("update.check-failed", "reason",
                                DetailCommand.describe(failure)), Theme.ERROR)));
            }
        });
    }

    private void recordCheck(Collection<UpdateService.AvailableUpdate> updates) {
        if (updates.isEmpty()) {
            plugin.history().record("update", "Update check", "0", "marketplaces", "-", "checked");
            return;
        }
        for (UpdateService.AvailableUpdate update : updates) {
            String source = update.entry().pageUrl() == null || update.entry().pageUrl().isBlank()
                    ? update.entry().provider() : update.entry().pageUrl();
            plugin.history().record("update", update.installed().name(), update.latest().version(),
                    source, "-", "available");
        }
    }
}
