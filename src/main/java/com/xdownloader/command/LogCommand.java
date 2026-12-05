package com.xdownloader.command;

import com.xdownloader.XDownloader;
import com.xdownloader.log.McLogsClient;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import com.xdownloader.util.Schedules;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;

/** Bundles operations and the tail of latest.log, then uploads to mclo.gs. */
@SuppressWarnings("deprecation")
public final class LogCommand implements SubCommand {
    private static final int MAX_LOG_TAIL = 400_000;

    private final XDownloader plugin;

    public LogCommand(XDownloader plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "log";
    }

    @Override
    public String usageKey() {
        return "usage.log";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        Chat.send(sender, Chat.text(plugin.messages().get("log.uploading"), Theme.MUTED));
        Schedules.async(plugin, () -> {
            try {
                String content = buildBundle();
                String url = new McLogsClient(plugin.settings().httpPolicy()).upload(content);
                Schedules.sync(plugin, () -> {
                    Chat.send(sender, Chat.header(plugin.messages().get("log.title")));
                    Chat.send(sender, Chat.text(plugin.messages().get("log.uploaded"), Theme.OK));
                    Chat.send(sender, Chat.link("[ " + url + " ]", url, plugin.messages().get("log.open-hover")));
                    Chat.send(sender, Chat.footer());
                });
            } catch (IOException | RuntimeException failure) {
                Schedules.sync(plugin, () -> Chat.send(sender, Chat.text(
                        plugin.messages().get("log.failed", "reason", DetailCommand.describe(failure)),
                        Theme.ERROR)));
            }
        });
    }

    private String buildBundle() {
        StringBuilder bundle = new StringBuilder(64 * 1024);
        bundle.append("XDownloader log bundle\n");
        bundle.append("generated: ").append(Instant.now()).append('\n');
        bundle.append("server: ").append(Bukkit.getVersion()).append('\n');
        bundle.append("plugin: ").append(plugin.getDescription().getVersion()).append('\n');
        bundle.append("setup: ").append(plugin.state().completed()).append('\n');
        bundle.append("language: ").append(plugin.state().language() == null ? "unset"
                : plugin.state().language().code()).append('\n');
        bundle.append("access: ").append(plugin.state().mode()).append('\n');
        bundle.append("folder: ").append(plugin.state().targetFolder()).append('\n');
        bundle.append("\n--- operations ---\n").append(plugin.log().dump()).append('\n');
        bundle.append("\n--- latest.log tail ---\n").append(tail());
        return bundle.toString();
    }

    private String tail() {
        Path path = plugin.settings().serverRoot().resolve("logs").resolve("latest.log");
        if (!Files.isRegularFile(path)) {
            return "(latest.log not found)";
        }
        try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "r")) {
            long length = file.length();
            long start = Math.max(0L, length - MAX_LOG_TAIL);
            file.seek(start);
            byte[] bytes = new byte[(int) (length - start)];
            file.readFully(bytes);
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (IOException failure) {
            return "(could not read latest.log: " + failure.getMessage() + ")";
        }
    }
}
