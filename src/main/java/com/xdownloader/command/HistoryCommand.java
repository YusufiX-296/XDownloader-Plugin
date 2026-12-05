package com.xdownloader.command;

import com.xdownloader.XDownloader;
import com.xdownloader.history.HistoryStore;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import java.util.List;
import org.bukkit.command.CommandSender;

/** Paginated view over the persistent download ledger. */
public final class HistoryCommand implements SubCommand {
    private final XDownloader plugin;

    public HistoryCommand(XDownloader plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "history";
    }

    @Override
    public List<String> aliases() {
        return List.of("gecmis");
    }

    @Override
    public String usageKey() {
        return "usage.history";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        int page = 1;
        if (args.length > 0) {
            try {
                page = Integer.parseInt(args[0]);
            } catch (NumberFormatException failure) {
                Chat.send(sender, Chat.text(plugin.messages().get("usage.history"), Theme.WARN));
                return;
            }
        }
        HistoryStore.Page result = plugin.history().page(page, plugin.settings().historyPageSize());
        plugin.screens().history(sender, result);
    }

    @Override
    public List<String> complete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            return List.of("1", "2", "3");
        }
        return List.of();
    }
}
