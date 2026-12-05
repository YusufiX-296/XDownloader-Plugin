package com.xdownloader.command;

import com.xdownloader.XDownloader;
import com.xdownloader.catalog.CatalogEntry;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import com.xdownloader.util.Schedules;
import java.io.IOException;
import org.bukkit.command.CommandSender;

/** Opens one catalogue record without running a search. */
public final class DetailCommand implements SubCommand {
    private final XDownloader plugin;

    public DetailCommand(XDownloader plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "detail";
    }

    @Override
    public String usageKey() {
        return "usage.detail";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length < 2) {
            Chat.send(sender, Chat.text(plugin.messages().get(usageKey()), Theme.WARN));
            return;
        }
        Schedules.async(plugin, () -> {
            try {
                CatalogEntry entry = plugin.catalog().lookup(args[0], args[1]);
                Schedules.sync(plugin, () -> plugin.screens().detail(sender, entry));
            } catch (IOException | RuntimeException failure) {
                Schedules.sync(plugin, () -> Chat.send(sender, Chat.text(
                        plugin.messages().get("catalog.lookup-failed", "reason", describe(failure)), Theme.ERROR)));
            }
        });
    }

    static String describe(Throwable failure) {
        String message = failure.getMessage();
        if (message == null || message.isBlank()) {
            return failure.getClass().getSimpleName();
        }
        return message.length() > 140 ? message.substring(0, 140) : message;
    }
}
