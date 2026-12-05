package com.xdownloader.command;

import com.xdownloader.XDownloader;
import com.xdownloader.config.ConfigFile;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.bukkit.command.CommandSender;

/** Admin-only in-game config editor for secret provider settings. */
public final class ConfigureCommand implements SubCommand {
    private static final String KEY_PATH = "providers.curseforge.api-key";

    private final XDownloader plugin;

    public ConfigureCommand(XDownloader plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "configure";
    }

    @Override
    public List<String> aliases() {
        return List.of("config", "ayarla");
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
        return "usage.configure";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length != 2 || !args[0].equalsIgnoreCase("curseforge_api")) {
            Chat.send(sender, Chat.text(plugin.messages().get("configure.usage"), Theme.WARN));
            return;
        }
        String key = args[1] == null ? "" : args[1].trim();
        if (!validKey(key)) {
            Chat.send(sender, Chat.text(plugin.messages().get("configure.invalid"), Theme.ERROR));
            return;
        }
        if (key.equals(plugin.settings().curseForgeKey())) {
            Chat.send(sender, Chat.text(plugin.messages().get("configure.unchanged"), Theme.WARN));
            return;
        }
        String oldKey = plugin.settings().curseForgeKey();
        Path config = plugin.getDataFolder().toPath().resolve("config.yml");
        try {
            ConfigFile.setString(config, KEY_PATH, key);
            plugin.undo().recordConfig(KEY_PATH, oldKey, key);
            plugin.reloadPlugin();
            plugin.history().record("configure", "CurseForge API key", "-", "config.yml", "masked", "ok");
            Chat.send(sender, Chat.text(plugin.messages().get("configure.set", "masked", mask(key)),
                    Theme.OK));
        } catch (IOException | RuntimeException failure) {
            String reason = failure.getMessage() == null ? failure.getClass().getSimpleName()
                    : failure.getMessage();
            Chat.send(sender, Chat.text(plugin.messages().get("configure.failed", "reason", reason),
                    Theme.ERROR));
        }
    }

    private static boolean validKey(String key) {
        if (key.length() < 8 || key.length() > 256) {
            return false;
        }
        for (int index = 0; index < key.length(); index++) {
            char character = key.charAt(index);
            if (character < 33 || character > 126) {
                return false;
            }
        }
        return true;
    }

    private static String mask(String key) {
        if (key.length() <= 8) {
            return "****";
        }
        return "****" + key.substring(key.length() - 4);
    }

    @Override
    public List<String> complete(CommandSender sender, String[] args) {
        if (args.length == 1) {
            return List.of("curseforge_api");
        }
        return List.of();
    }
}
