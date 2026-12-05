package com.xdownloader.command;

import com.xdownloader.XDownloader;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import org.bukkit.command.CommandSender;

/** Re-reads config.yml without dropping the registry or wizard answers. */
public final class ReloadCommand implements SubCommand {
    private final XDownloader plugin;

    public ReloadCommand(XDownloader plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "reload";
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
        return "usage.reload";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        plugin.reloadPlugin();
        Chat.send(sender, Chat.text(plugin.messages().get("reload.done"), Theme.OK));
    }
}
