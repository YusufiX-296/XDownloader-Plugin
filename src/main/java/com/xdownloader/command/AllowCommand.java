package com.xdownloader.command;

import com.xdownloader.XDownloader;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Admin-only allowlist management with immediate persistence. */
@SuppressWarnings("deprecation")
public final class AllowCommand implements SubCommand {
    private final XDownloader plugin;

    public AllowCommand(XDownloader plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "allow";
    }

    @Override
    public List<String> aliases() {
        return List.of("allowlist", "whitelist");
    }

    @Override
    public boolean adminOnly() {
        return true;
    }

    @Override
    public String usageKey() {
        return "usage.allow";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            list(sender);
            return;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        boolean adding = action.equals("add");
        boolean removing = action.equals("remove") || action.equals("disallow");
        if ((!adding && !removing) || args.length < 2) {
            Chat.send(sender, Chat.text(plugin.messages().get("usage.allow"), Theme.WARN));
            return;
        }
        String name = args[1] == null ? "" : args[1].trim();
        if (!name.matches("[A-Za-z0-9_]{1,16}")) {
            Chat.send(sender, Chat.text(plugin.messages().get("allow.invalid-name"), Theme.ERROR));
            return;
        }
        if (adding) {
            boolean added = plugin.state().allow(name);
            if (added) {
                plugin.undo().recordAllowAdd(name);
            }
            Chat.send(sender, Chat.text(plugin.messages().get(
                    added ? "allow.added" : "allow.already", "name", name),
                    added ? Theme.OK : Theme.WARN));
            list(sender);
            return;
        }
        if (removing) {
            boolean removed = plugin.state().disallow(name);
            if (removed) {
                plugin.undo().recordAllowRemove(name);
            }
            Chat.send(sender, Chat.text(plugin.messages().get(
                    removed ? "allow.removed" : "allow.not-present", "name", name),
                    removed ? Theme.OK : Theme.WARN));
            list(sender);
            return;
        }
    }

    private void list(CommandSender sender) {
        Chat.send(sender, Chat.header(plugin.messages().get("allow.title")));
        Chat.send(sender, Chat.text(plugin.messages().get(plugin.state().mode()
                == com.xdownloader.config.AccessMode.DEFAULT ? "allow.mode-default" : "allow.mode-selected"),
                Theme.MUTED));
        List<String> allowed = plugin.state().allowedPlayers();
        if (allowed.isEmpty()) {
            Chat.send(sender, Chat.text("  " + plugin.messages().get("allow.empty"), Theme.WARN));
        } else {
            for (String name : allowed) {
                TextComponent row = Chat.indent();
                row.addExtra(Chat.text("  " + name, Theme.TEXT));
                row.addExtra(Chat.text("  ", Theme.MUTED));
                row.addExtra(Chat.button("[ " + plugin.messages().get("allow.remove") + " ]",
                        "/xd allow remove " + name,
                        plugin.messages().get("allow.remove-hover", "name", name)));
                Chat.send(sender, row);
            }
        }
        Chat.send(sender, Chat.text(plugin.messages().get("allow.add-hint"), Theme.MUTED));
        Chat.send(sender, Chat.footer());
    }

    @Override
    public List<String> complete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            return List.of("add", "remove", "list");
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && (action.equals("add") || action.equals("remove"))) {
            List<String> names = new ArrayList<>();
            for (Player player : plugin.getServer().getOnlinePlayers()) {
                names.add(player.getName());
            }
            return names;
        }
        return List.of();
    }
}
