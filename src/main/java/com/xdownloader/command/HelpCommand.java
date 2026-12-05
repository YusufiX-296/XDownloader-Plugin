package com.xdownloader.command;

import com.xdownloader.XDownloader;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import java.util.List;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.command.CommandSender;

/** Compact command index with clickable suggestions. */
@SuppressWarnings("deprecation")
public final class HelpCommand implements SubCommand {
    private final XDownloader plugin;

    public HelpCommand(XDownloader plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "help";
    }

    @Override
    public List<String> aliases() {
        return List.of("yardim", "?");
    }

    @Override
    public boolean requiresSetup() {
        return false;
    }

    @Override
    public String usageKey() {
        return "usage.help";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        Chat.send(sender, Chat.header(plugin.messages().get("help.title")));
        if (!plugin.state().completed()) {
            Chat.send(sender, Chat.text(plugin.messages().dual("setup.needed"), Theme.WARN));
        }
        entry(sender, "/xd setup", "help.setup");
        entry(sender, "/xd download [name]", "help.download");
        entry(sender, "/xd deps [plugin]", "help.deps");
        if (plugin.access().isAdmin(sender)) {
            entry(sender, "/xd allow add|remove|list", "help.allow");
            entry(sender, "/xd undo", "help.undo");
            entry(sender, "/xd configure curseforge_api <key>", "help.configure");
        }
        entry(sender, "/xd history [page]", "help.history");
        entry(sender, "/xd update [plugin|all]", "help.update");
        entry(sender, "/xd updatelist", "help.updatelist");
        entry(sender, "/xd repair", "help.repair");
        entry(sender, "/xd link <url>", "help.link");
        entry(sender, "/xd log", "help.log");
        entry(sender, "/xd reload", "help.reload");
        Chat.send(sender, Chat.text(plugin.messages().get("help.footer"), Theme.MUTED));
        Chat.send(sender, Chat.footer());
    }

    private void entry(CommandSender sender, String usage, String descriptionKey) {
        TextComponent line = Chat.indent();
        line.addExtra(Chat.button("[ " + usage + " ]", usage, plugin.messages().get(descriptionKey)));
        line.addExtra(Chat.text("  " + plugin.messages().get(descriptionKey), Theme.TEXT));
        Chat.send(sender, line);
    }
}
