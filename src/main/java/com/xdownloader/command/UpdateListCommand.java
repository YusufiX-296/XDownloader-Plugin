package com.xdownloader.command;

import com.xdownloader.XDownloader;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import com.xdownloader.update.UpdateService;
import java.util.Collection;
import java.util.List;
import org.bukkit.command.CommandSender;

/** Dedicated update screen backed by the last check. */
public final class UpdateListCommand implements SubCommand {
    private final XDownloader plugin;

    public UpdateListCommand(XDownloader plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "updatelist";
    }

    @Override
    public List<String> aliases() {
        return List.of("updates");
    }

    @Override
    public String usageKey() {
        return "usage.updatelist";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        boolean refresh = args.length > 0
                && (args[0].equalsIgnoreCase("refresh") || args[0].equalsIgnoreCase("yenile"));
        if (refresh || (!plugin.updates().checking() && plugin.updates().available().isEmpty())) {
            Chat.send(sender, Chat.text(plugin.messages().get("update.checking"), Theme.MUTED));
            plugin.updates().checkAsync(() -> {
                record(plugin.updates().available());
                plugin.screens().updates(sender, plugin.updates().available());
            });
            return;
        }
        record(plugin.updates().available());
        plugin.screens().updates(sender, plugin.updates().available());
    }

    private void record(Collection<UpdateService.AvailableUpdate> updates) {
        if (updates.isEmpty()) {
            plugin.history().record("updatelist", "Update list", "0", "marketplaces", "-", "checked");
            return;
        }
        for (UpdateService.AvailableUpdate update : updates) {
            String source = update.entry().pageUrl() == null || update.entry().pageUrl().isBlank()
                    ? update.entry().provider() : update.entry().pageUrl();
            plugin.history().record("updatelist", update.installed().name(), update.latest().version(),
                    source, "-", "available");
        }
    }
}
