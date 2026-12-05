package com.xdownloader.command;

import com.xdownloader.XDownloader;
import com.xdownloader.link.LinkResolver;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import com.xdownloader.util.Schedules;
import java.io.IOException;
import org.bukkit.command.CommandSender;

/** Resolves a marketplace or forum URL, then installs its jar. */
public final class LinkCommand implements SubCommand {
    private final XDownloader plugin;

    public LinkCommand(XDownloader plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "link";
    }

    @Override
    public String usageKey() {
        return "usage.link";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            Chat.send(sender, Chat.text(plugin.messages().get(usageKey()), Theme.WARN));
            return;
        }
        String raw = String.join(" ", args).trim();
        Chat.send(sender, Chat.text(plugin.messages().get("link.resolving"), Theme.MUTED));
        Schedules.async(plugin, () -> {
            try {
                LinkResolver.Resolved resolved = plugin.links().resolve(raw);
                Schedules.sync(plugin, () -> {
                    Chat.send(sender, Chat.text(plugin.messages().get("link.resolved", "source",
                            resolved.source(), "file", resolved.fileName()), Theme.TEXT));
                    plugin.downloads().direct(sender, resolved.downloadUrl(), resolved.fileName());
                });
            } catch (IOException | RuntimeException failure) {
                Schedules.sync(plugin, () -> Chat.send(sender, Chat.text(
                        plugin.messages().get("link.failed", "reason", DetailCommand.describe(failure)),
                        Theme.ERROR)));
            }
        });
    }
}
