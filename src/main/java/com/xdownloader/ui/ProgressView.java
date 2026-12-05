package com.xdownloader.ui;

import com.xdownloader.config.Messages;
import com.xdownloader.config.PluginSettings;
import com.xdownloader.util.Schedules;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Chat frame plus action-bar meter for one transfer.
 *
 * <p>The action bar is refreshed on a time budget from the settings; chat lines
 * only move at 25% marks so a fast link cannot flood the client.
 */
@SuppressWarnings("deprecation")
public final class ProgressView {
    private final JavaPlugin plugin;
    private final Messages messages;
    private final PluginSettings settings;
    private final CommandSender sender;
    private final String displayName;
    private final String versionLabel;
    private final AtomicLong lastBarAt = new AtomicLong(0L);
    private final AtomicInteger lastMark = new AtomicInteger(0);
    private final AtomicBoolean finished = new AtomicBoolean(false);

    public ProgressView(JavaPlugin plugin, Messages messages, PluginSettings settings, CommandSender sender,
            String displayName, String versionLabel) {
        this.plugin = plugin;
        this.messages = messages;
        this.settings = settings;
        this.sender = sender;
        this.displayName = displayName;
        this.versionLabel = versionLabel == null ? "" : versionLabel;
    }

    public void start() {
        Chat.send(sender, Chat.header(messages.get("download.title")));
        TextComponent line = Chat.indent();
        line.addExtra(Chat.text(messages.get("download.line", "plugin", displayName, "version", versionLabel),
                Theme.TEXT));
        Chat.send(sender, line);
        Chat.send(sender, meter(0, 0L, -1L));
        Chat.send(sender, Chat.footer());
    }

    public void progress(long read, long total) {
        if (finished.get() || !(sender instanceof Player player)) {
            return;
        }
        int percent = percent(read, total);
        long now = System.currentTimeMillis();
        long previous = lastBarAt.get();
        if (now - previous >= settings.progressUpdateMillis() && lastBarAt.compareAndSet(previous, now)) {
            String bar = Chat.bar(Math.max(0, percent), settings.progressBarSegments());
            String text = messages.get("download.actionbar", "bar", bar, "percent", Math.max(0, percent),
                    "read", bytes(read), "total", total > 0 ? bytes(total) : "?");
            TextComponent component = Chat.text(text, Theme.BRAND);
            Schedules.sync(plugin, () -> Chat.actionBar(player, component));
        }
        if (percent < 0) {
            return;
        }
        int mark = percent / 25;
        if (mark < 4 && mark > lastMark.get() && lastMark.compareAndSet(lastMark.get(), mark)) {
            TextComponent line = meter(Math.max(0, percent), read, total);
            Schedules.sync(plugin, () -> Chat.send(player, line));
        }
    }

    public void complete(String fileName, long size, boolean restartRequired) {
        if (!finished.compareAndSet(false, true)) {
            return;
        }
        TextComponent done = Chat.indent();
        done.addExtra(Chat.text(messages.get("download.done", "file", fileName, "size", bytes(size)),
                Theme.OK, true));
        Schedules.sync(plugin, () -> {
            Chat.send(sender, meter(100, size, size));
            Chat.send(sender, done);
            if (restartRequired) {
                Chat.send(sender, Chat.text(messages.get("download.restart", "plugin", displayName),
                        Theme.WARN));
            }
            Chat.send(sender, Chat.footer());
        });
    }

    public void fail(String reason) {
        if (!finished.compareAndSet(false, true)) {
            return;
        }
        Schedules.sync(plugin, () -> {
            Chat.send(sender, Chat.text(messages.get("download.failed", "reason", reason), Theme.ERROR));
            Chat.send(sender, Chat.footer());
        });
    }

    private TextComponent meter(int percent, long read, long total) {
        TextComponent line = Chat.indent();
        line.addExtra(Chat.text(Chat.bar(Math.max(0, percent), settings.progressBarSegments())
                + " " + Math.max(0, percent) + "%", Theme.BRAND));
        line.addExtra(Chat.text("  \u00b7  " + bytes(read) + (total > 0 ? " / " + bytes(total) : ""),
                Theme.MUTED));
        return line;
    }

    private static int percent(long read, long total) {
        if (total <= 0L) {
            return -1;
        }
        return (int) Math.max(0L, Math.min(100L, read * 100L / total));
    }

    private static String bytes(long value) {
        if (value >= 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.1f MB", value / (1024.0 * 1024.0));
        }
        if (value >= 1024L) {
            return String.format(Locale.ROOT, "%.1f KB", value / 1024.0);
        }
        return value + " B";
    }
}
