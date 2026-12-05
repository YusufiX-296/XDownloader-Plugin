package com.xdownloader.ui;

import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Component factory for XDownloader's screens.
 *
 * <p>Built on the Bungee chat API rather than Adventure so the same jar renders on
 * Spigot and Paper without a version-specific code path.
 */
@SuppressWarnings("deprecation")
public final class Chat {
    private Chat() {
    }

    public static TextComponent text(String value, ChatColor color) {
        TextComponent component = new TextComponent(value);
        component.setColor(color);
        return component;
    }

    public static TextComponent text(String value, ChatColor color, boolean bold) {
        TextComponent component = text(value, color);
        component.setBold(bold);
        return component;
    }

    public static TextComponent button(String label, String command, String hover) {
        TextComponent component = text(label, Theme.BUTTON, true);
        component.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command));
        component.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new BaseComponent[] { text(hover, Theme.TEXT) }));
        return component;
    }

    public static TextComponent link(String label, String url, String hover) {
        TextComponent component = text(label, Theme.ACCENT, false);
        if (url != null && (url.startsWith("https://") || url.startsWith("http://"))) {
            component.setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url));
            component.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                    new BaseComponent[] { text(hover, Theme.TEXT) }));
        }
        return component;
    }

    public static TextComponent hoverText(String value, ChatColor color, String hover) {
        TextComponent component = text(value, color);
        component.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new BaseComponent[] { text(hover, Theme.TEXT) }));
        return component;
    }

    public static TextComponent header(String label) {
        TextComponent line = text("\u256d\u2500 ", Theme.MUTED);
        line.addExtra(text("XDownloader", Theme.BRAND, true));
        line.addExtra(text(" \u25b8 ", Theme.MUTED));
        line.addExtra(text(label, Theme.ACCENT, true));
        line.addExtra(text(" " + rule(Math.max(0, Theme.WIDTH - label.length() - 19)) + "\u256e", Theme.MUTED));
        return line;
    }

    public static TextComponent footer() {
        return text("\u2570" + rule(Theme.WIDTH - 2) + "\u256f", Theme.MUTED);
    }

    public static TextComponent indent() {
        return text("\u2503 ", Theme.MUTED);
    }

    public static String rule(int length) {
        return "\u2500".repeat(Math.max(0, length));
    }

    public static String bar(int percent, int segments) {
        int clamped = Math.max(0, Math.min(100, percent));
        int safeSegments = Math.max(1, segments);
        int filled = Math.round(clamped * safeSegments / 100.0f);
        return "\u25b0".repeat(filled) + "\u25b1".repeat(safeSegments - filled);
    }

    public static String stars(double rating) {
        int full = (int) Math.round(Math.max(0.0, Math.min(5.0, rating)));
        return "\u2605".repeat(full) + "\u2606".repeat(5 - full);
    }

    public static String compactNumber(long value) {
        if (value >= 1_000_000_000L) {
            return String.format("%.1fB", value / 1_000_000_000.0);
        }
        if (value >= 1_000_000L) {
            return String.format("%.1fM", value / 1_000_000.0);
        }
        if (value >= 1_000L) {
            return String.format("%.1fK", value / 1_000.0);
        }
        return Long.toString(value);
    }

    public static String plain(BaseComponent... parts) {
        StringBuilder builder = new StringBuilder();
        for (BaseComponent part : parts) {
            builder.append(part.toPlainText());
        }
        return builder.toString();
    }

    public static void send(CommandSender sender, BaseComponent... parts) {
        if (sender instanceof Player player) {
            player.spigot().sendMessage(parts);
        } else {
            sender.sendMessage(plain(parts));
        }
    }

    public static void actionBar(Player player, BaseComponent... parts) {
        player.spigot().sendMessage(ChatMessageType.ACTION_BAR, parts);
    }

    public static String truncate(String value, int limit) {
        if (value == null) {
            return "";
        }
        String flattened = value.replace('\n', ' ').replace('\r', ' ').trim();
        if (flattened.length() <= limit) {
            return flattened;
        }
        return flattened.substring(0, Math.max(0, limit - 1)).trim() + "\u2026";
    }
}
