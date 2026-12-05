package com.xdownloader.command;

import com.xdownloader.XDownloader;
import com.xdownloader.config.AccessMode;
import com.xdownloader.config.Language;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.command.CommandSender;

/** Click-driven install wizard: language, access mode, folder, done. */
@SuppressWarnings("deprecation")
public final class SetupCommand implements SubCommand {
    private final XDownloader plugin;
    private final boolean reset;

    public SetupCommand(XDownloader plugin, boolean reset) {
        this.plugin = plugin;
        this.reset = reset;
    }

    @Override
    public String name() {
        return reset ? "resetup" : "setup";
    }

    @Override
    public boolean adminOnly() {
        return true;
    }

    @Override
    public boolean requiresSetup() {
        return false;
    }

    @Override
    public String usageKey() {
        return "usage.setup";
    }

    public void showStart(CommandSender sender) {
        if (reset) {
            plugin.state().setCompleted(false);
        }
        showLanguage(sender);
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length == 0) {
            showStart(sender);
            return;
        }
        String action = args[0].toLowerCase();
        switch (action) {
            case "lang", "language" -> {
                if (args.length < 2) {
                    showLanguage(sender);
                    return;
                }
                Language language = Language.byCode(args[1]);
                if (language == null) {
                    Chat.send(sender, Chat.text(plugin.messages().get("setup.bad-language"), Theme.ERROR));
                    return;
                }
                plugin.state().setLanguage(language);
                plugin.messages().setActive(language);
                showMode(sender);
            }
            case "mode" -> {
                if (args.length < 2) {
                    showMode(sender);
                    return;
                }
                if (args[1].equalsIgnoreCase("default")) {
                    plugin.state().setMode(AccessMode.DEFAULT);
                    showFolder(sender);
                } else if (args[1].equalsIgnoreCase("selected")) {
                    plugin.state().setMode(AccessMode.SELECTED);
                    showPlayers(sender);
                } else {
                    showMode(sender);
                }
            }
            case "allow" -> {
                if (args.length < 2) {
                    showPlayers(sender);
                    return;
                }
                plugin.state().allow(args[1]);
                showPlayers(sender);
            }
            case "remove", "disallow" -> {
                if (args.length >= 2) {
                    plugin.state().disallow(args[1]);
                }
                showPlayers(sender);
            }
            case "folder" -> {
                if (args.length < 2) {
                    showFolder(sender);
                    return;
                }
                String value = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
                try {
                    Path resolved = plugin.settings().resolveFolder(value);
                    Path root = plugin.settings().serverRoot();
                    String stored = resolved.equals(root) ? "." : root.relativize(resolved).toString().replace('\\', '/');
                    plugin.state().setTargetFolder(stored);
                    finish(sender);
                } catch (RuntimeException failure) {
                    Chat.send(sender, Chat.text(plugin.messages().get("setup.bad-folder", "reason",
                            failure.getMessage()), Theme.ERROR));
                    showFolder(sender);
                }
            }
            case "finish", "done" -> finish(sender);
            default -> showLanguage(sender);
        }
    }

    private void showLanguage(CommandSender sender) {
        String title = plugin.messages().active() == null ? "SETUP"
                : plugin.messages().get("setup.title");
        Chat.send(sender, Chat.header(title));
        sendDual(sender, "setup.language-prompt");
        TextComponent row = Chat.indent();
        int index = 0;
        for (Language language : Language.MENU_ORDER) {
            if (index == 3 || index == 6) {
                Chat.send(sender, row);
                row = Chat.indent();
            }
            row.addExtra(Chat.button("[ " + language.nativeName() + " ]",
                    "/xd setup lang " + language.code(), plugin.messages().dual("setup.language-hover")));
            row.addExtra(Chat.text("  ", Theme.MUTED));
            index++;
        }
        Chat.send(sender, row);
        Chat.send(sender, Chat.footer());
    }

    private void showMode(CommandSender sender) {
        Chat.send(sender, Chat.header(plugin.messages().get("setup.title")));
        Chat.send(sender, Chat.text(plugin.messages().get("setup.mode-prompt"), Theme.TEXT));
        TextComponent row = Chat.indent();
        row.addExtra(Chat.button("[ " + plugin.messages().get("setup.mode-default") + " ]",
                "/xd setup mode default", plugin.messages().get("setup.mode-default-hover")));
        row.addExtra(Chat.text("  ", Theme.MUTED));
        row.addExtra(Chat.button("[ " + plugin.messages().get("setup.mode-selected") + " ]",
                "/xd setup mode selected", plugin.messages().get("setup.mode-selected-hover")));
        Chat.send(sender, row);
        Chat.send(sender, Chat.footer());
    }

    private void showPlayers(CommandSender sender) {
        Chat.send(sender, Chat.header(plugin.messages().get("setup.players-title")));
        Chat.send(sender, Chat.text(plugin.messages().get("setup.players-prompt"), Theme.TEXT));
        List<String> allowed = plugin.state().allowedPlayers();
        Chat.send(sender, Chat.text("  " + (allowed.isEmpty() ? plugin.messages().get("setup.players-none")
                : String.join(", ", allowed)), Theme.ACCENT));
        Chat.send(sender, Chat.text(plugin.messages().get("setup.players-command"), Theme.MUTED));
        TextComponent row = Chat.indent();
        row.addExtra(Chat.button("[ " + plugin.messages().get("setup.players-continue") + " ]",
                "/xd setup folder", plugin.messages().get("setup.folder-default-hover")));
        Chat.send(sender, row);
        Chat.send(sender, Chat.footer());
    }

    private void showFolder(CommandSender sender) {
        Chat.send(sender, Chat.header(plugin.messages().get("setup.folder-title")));
        Chat.send(sender, Chat.text(plugin.messages().get("setup.folder-prompt", "folder",
                plugin.state().targetFolder()), Theme.TEXT));
        String[] candidates = { "plugins", "plugins/update", "plugins/XDownloader/downloads" };
        TextComponent row = Chat.indent();
        for (int index = 0; index < candidates.length; index++) {
            if (index == 2) {
                Chat.send(sender, row);
                row = Chat.indent();
            }
            row.addExtra(Chat.button("[ " + candidates[index] + " ]", "/xd setup folder " + candidates[index],
                    plugin.messages().get("setup.folder-hover")));
            row.addExtra(Chat.text("  ", Theme.MUTED));
        }
        Chat.send(sender, row);
        Chat.send(sender, Chat.text(plugin.messages().get("setup.folder-custom"), Theme.MUTED));
        Chat.send(sender, Chat.footer());
    }

    private void finish(CommandSender sender) {
        if (plugin.state().mode() == AccessMode.SELECTED && plugin.state().allowedPlayers().isEmpty()) {
            Chat.send(sender, Chat.text(plugin.messages().get("setup.players-required"), Theme.ERROR));
            showPlayers(sender);
            return;
        }
        plugin.state().setCompleted(true);
        Chat.send(sender, Chat.header(plugin.messages().get("setup.complete-title")));
        Chat.send(sender, Chat.text(plugin.messages().get("setup.complete"), Theme.OK, true));
        TextComponent language = Chat.indent();
        language.addExtra(Chat.text("  " + plugin.messages().get("setup.summary-language", "value",
                plugin.messages().active() == null ? "-" : plugin.messages().active().nativeName()), Theme.TEXT));
        Chat.send(sender, language);
        TextComponent mode = Chat.indent();
        String modeLabel = plugin.state().mode() == AccessMode.DEFAULT
                ? plugin.messages().get("setup.mode-default")
                : plugin.messages().get("setup.mode-selected");
        mode.addExtra(Chat.text("  " + plugin.messages().get("setup.summary-mode", "value",
                modeLabel), Theme.TEXT));
        Chat.send(sender, mode);
        TextComponent folder = Chat.indent();
        folder.addExtra(Chat.text("  " + plugin.messages().get("setup.summary-folder", "value",
                plugin.state().targetFolder()), Theme.TEXT));
        Chat.send(sender, folder);
        Chat.send(sender, Chat.footer());
    }

    private void sendDual(CommandSender sender, String key) {
        // The language prompt stays bilingual even during a resetup.
        String pair = plugin.messages().get(Language.TR, key) + "\n"
                + plugin.messages().get(Language.EN, key);
        for (String line : pair.split("\n")) {
            Chat.send(sender, Chat.text(line, Theme.TEXT));
        }
    }
}
