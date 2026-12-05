package com.xdownloader.command;

import com.xdownloader.XDownloader;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

/** Permission gate and dispatcher for every {@code /xd} child. */
public final class CommandRouter implements CommandExecutor, TabCompleter {
    private final XDownloader plugin;
    private final Map<String, SubCommand> nodes = new LinkedHashMap<>();
    private final List<SubCommand> ordered = new ArrayList<>();
    private final SetupCommand setup;
    private final HelpCommand help;

    public CommandRouter(XDownloader plugin) {
        this.plugin = plugin;
        this.setup = new SetupCommand(plugin, false);
        this.help = new HelpCommand(plugin);
        register(setup);
        register(new SetupCommand(plugin, true));
        register(new DownloadCommand(plugin));
        register(new DepsCommand(plugin));
        register(new AllowCommand(plugin));
        register(new UndoCommand(plugin));
        register(new ConfigureCommand(plugin));
        register(new HistoryCommand(plugin));
        register(new DetailCommand(plugin));
        register(new InstallCommand(plugin));
        register(new UpdateCommand(plugin));
        register(new UpdateListCommand(plugin));
        register(new RepairCommand(plugin));
        register(new LogCommand(plugin));
        register(new LinkCommand(plugin));
        register(new ReloadCommand(plugin));
        register(help);
    }

    private void register(SubCommand node) {
        ordered.add(node);
        nodes.put(node.name().toLowerCase(Locale.ROOT), node);
        for (String alias : node.aliases()) {
            nodes.put(alias.toLowerCase(Locale.ROOT), node);
        }
        if (node instanceof HelpCommand) {
            for (String alias : node.aliases()) {
                nodes.put(alias.toLowerCase(Locale.ROOT), node);
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (!plugin.state().completed()) {
                if (plugin.access().isAdmin(sender)) {
                    setup.showStart(sender);
                } else {
                    Chat.send(sender, Chat.text(plugin.messages().dual("setup.needed"), Theme.WARN));
                }
                return true;
            }
            if (!plugin.access().isAuthorized(sender)) {
                deny(sender);
                return true;
            }
            help.execute(sender, new String[0]);
            return true;
        }
        SubCommand node = nodes.get(args[0].toLowerCase(Locale.ROOT));
        if (node == null) {
            Chat.send(sender, Chat.text(plugin.messages().get("common.unknown-subcommand", "name", args[0]),
                    Theme.ERROR));
            return true;
        }
        if (node.adminOnly() && !plugin.access().isAdmin(sender)) {
            deny(sender);
            return true;
        }
        if (!plugin.access().isAuthorized(sender)) {
            deny(sender);
            return true;
        }
        if (node.requiresSetup() && !plugin.state().completed()) {
            Chat.send(sender, Chat.text(plugin.messages().dual("setup.needed"), Theme.WARN));
            return true;
        }
        node.execute(sender, Arrays.copyOfRange(args, 1, args.length));
        return true;
    }

    private void deny(CommandSender sender) {
        Chat.send(sender, Chat.text(plugin.messages().get("common.no-permission"), Theme.ERROR));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> names = new ArrayList<>();
            for (SubCommand node : ordered) {
                if (node.adminOnly() && !plugin.access().isAdmin(sender)) {
                    continue;
                }
                if (node.name().startsWith(prefix)) {
                    names.add(node.name());
                }
            }
            return names;
        }
        SubCommand node = nodes.get(args[0].toLowerCase(Locale.ROOT));
        if (node == null) {
            return List.of();
        }
        if ((node.adminOnly() && !plugin.access().isAdmin(sender))
                || !plugin.access().isAuthorized(sender)) {
            return List.of();
        }
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> options = node.complete(sender, Arrays.copyOfRange(args, 1, args.length));
        List<String> filtered = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                filtered.add(option);
            }
        }
        return filtered;
    }
}
