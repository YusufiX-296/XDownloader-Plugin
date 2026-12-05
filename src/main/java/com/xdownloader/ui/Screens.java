package com.xdownloader.ui;

import com.xdownloader.catalog.CatalogEntry;
import com.xdownloader.catalog.CatalogService;
import com.xdownloader.config.Messages;
import com.xdownloader.config.PluginSettings;
import com.xdownloader.deps.DependencyService;
import com.xdownloader.history.HistoryEntry;
import com.xdownloader.history.HistoryStore;
import com.xdownloader.update.UpdateService;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.command.CommandSender;

/** Renders the catalogue, plugin detail and update screens in the XDownloader frame. */
@SuppressWarnings("deprecation")
public final class Screens {
    private final Messages messages;
    private final PluginSettings settings;

    public Screens(Messages messages, PluginSettings settings) {
        this.messages = messages;
        this.settings = settings;
    }

    public void search(CommandSender sender, CatalogService.SearchReport report) {
        Chat.send(sender, Chat.header(messages.get("catalog.title")));
        if (report.empty()) {
            TextComponent empty = Chat.indent();
            empty.addExtra(Chat.text(messages.get("catalog.empty", "query", report.query()), Theme.WARN));
            Chat.send(sender, empty);
        } else {
            for (CatalogEntry entry : report.entries()) {
                Chat.send(sender, titleLine(entry));
                Chat.send(sender, descriptionLine(entry));
                Chat.send(sender, actionLine(entry));
            }
        }
        for (String failure : report.failures()) {
            Chat.send(sender, Chat.text(messages.get("catalog.source-error", "reason", Chat.truncate(failure, 80)),
                    Theme.MUTED));
        }
        Chat.send(sender, Chat.text(messages.get("catalog.prompt"), Theme.MUTED));
        Chat.send(sender, Chat.footer());
    }

    public void detail(CommandSender sender, CatalogEntry entry) {
        Chat.send(sender, Chat.header(messages.get("catalog.detail-title")));
        Chat.send(sender, titleLine(entry));
        for (String line : wrap(entry.description(), 40, 3)) {
            TextComponent body = Chat.indent();
            body.addExtra(Chat.text("  " + line, Theme.TEXT));
            Chat.send(sender, body);
        }
        TextComponent stats = Chat.indent();
        stats.addExtra(Chat.text("  \u2b07 " + Chat.compactNumber(entry.downloads()), Theme.ACCENT));
        stats.addExtra(Chat.text("   \u25b2 " + (entry.latestVersion() == null ? "?" : entry.latestVersion()),
                Theme.TEXT));
        stats.addExtra(Chat.text("   \u25c6 " + sourceLabel(entry.provider()), Theme.SECONDARY));
        Chat.send(sender, stats);

        TextComponent actions = Chat.indent();
        actions.addExtra(Chat.text("  ", Theme.MUTED));
        actions.addExtra(Chat.button("[ \u25b8 " + messages.get("catalog.install") + " ]",
                "/xd install " + entry.provider() + " " + entry.id(), messages.get("catalog.install-hover")));
        if (entry.iconUrl() != null && !entry.iconUrl().isBlank()) {
            actions.addExtra(Chat.text("  ", Theme.MUTED));
            actions.addExtra(Chat.link("[ \u25c7 " + messages.get("catalog.icon") + " ]", entry.iconUrl(),
                    messages.get("catalog.icon-hover")));
        }
        if (entry.pageUrl() != null && !entry.pageUrl().isBlank()) {
            actions.addExtra(Chat.text("  ", Theme.MUTED));
            actions.addExtra(Chat.link("[ \u25c7 " + messages.get("catalog.page") + " ]", entry.pageUrl(),
                    messages.get("catalog.page-hover")));
        }
        Chat.send(sender, actions);
        Chat.send(sender, Chat.text(messages.get("catalog.back-hint"), Theme.MUTED));
        Chat.send(sender, Chat.footer());
    }

    public void updates(CommandSender sender, Collection<UpdateService.AvailableUpdate> updates) {
        Chat.send(sender, Chat.header(messages.get("update.title")));
        if (updates.isEmpty()) {
            Chat.send(sender, Chat.text(messages.get("update.none"), Theme.OK));
        } else {
            for (UpdateService.AvailableUpdate update : updates) {
                TextComponent title = Chat.indent();
                title.addExtra(Chat.text("\u25b8 ", Theme.BRAND));
                title.addExtra(Chat.text(Chat.truncate(update.installed().name(), 16), Theme.STRONG, true));
                title.addExtra(Chat.text("  " + update.installed().version() + " \u2192 "
                        + update.latest().version(), Theme.ACCENT));
                Chat.send(sender, title);
                TextComponent description = Chat.indent();
                description.addExtra(Chat.text("  " + Chat.truncate(update.entry().description(), 40), Theme.TEXT));
                Chat.send(sender, description);
                TextComponent actions = Chat.indent();
                actions.addExtra(Chat.text("  ", Theme.MUTED));
                actions.addExtra(Chat.button("[ \u25b2 " + messages.get("update.apply") + " ]",
                        "/xd update " + update.installed().key(), messages.get("update.apply-hover")));
                if (update.entry().iconUrl() != null && !update.entry().iconUrl().isBlank()) {
                    actions.addExtra(Chat.text("  ", Theme.MUTED));
                    actions.addExtra(Chat.link("[ \u25c7 " + messages.get("catalog.icon") + " ]",
                            update.entry().iconUrl(), messages.get("catalog.icon-hover")));
                }
                if (update.entry().pageUrl() != null && !update.entry().pageUrl().isBlank()) {
                    actions.addExtra(Chat.text("  ", Theme.MUTED));
                    actions.addExtra(Chat.link("[ \u25c7 " + messages.get("catalog.page") + " ]",
                            update.entry().pageUrl(), messages.get("catalog.page-hover")));
                }
                Chat.send(sender, actions);
            }
        }
        Chat.send(sender, Chat.text(messages.get("update.prompt"), Theme.MUTED));
        Chat.send(sender, Chat.footer());
    }

    public List<String> wrap(String value, int width, int maxLines) {
        String flat = (value == null ? "" : value).replace('\n', ' ').replace('\r', ' ').trim();
        if (flat.isEmpty()) {
            return List.of(messages.get("catalog.no-description"));
        }
        java.util.List<String> lines = new java.util.ArrayList<>();
        int index = 0;
        while (index < flat.length() && lines.size() < maxLines) {
            int end = Math.min(flat.length(), index + width);
            if (end < flat.length()) {
                int space = flat.lastIndexOf(' ', end);
                if (space > index) {
                    end = space;
                }
            }
            lines.add(flat.substring(index, end).trim());
            index = end;
            while (index < flat.length() && flat.charAt(index) == ' ') {
                index++;
            }
        }
        return lines;
    }

    private TextComponent titleLine(CatalogEntry entry) {
        TextComponent line = Chat.indent();
        line.addExtra(Chat.text("\u25b8 ", Theme.BRAND));
        line.addExtra(Chat.text(Chat.truncate(entry.displayName(), 16), Theme.STRONG, true));
        line.addExtra(Chat.text("  " + Chat.stars(entry.rating()) + " "
                + String.format(Locale.ROOT, "%.1f", entry.rating()), Theme.ACCENT));
        line.addExtra(Chat.text("  \u25c6 " + sourceLabel(entry.provider()), Theme.SECONDARY));
        return line;
    }

    private TextComponent descriptionLine(CatalogEntry entry) {
        TextComponent line = Chat.indent();
        line.addExtra(Chat.text("  " + Chat.truncate(entry.description(), 42), Theme.TEXT));
        return line;
    }

    private TextComponent actionLine(CatalogEntry entry) {
        TextComponent line = Chat.indent();
        line.addExtra(Chat.text("  \u2b07 " + Chat.compactNumber(entry.downloads()) + "  ", Theme.MUTED));
        line.addExtra(Chat.button("[ \u25b8 " + messages.get("catalog.install") + " ]",
                "/xd install " + entry.provider() + " " + entry.id(), messages.get("catalog.install-hover")));
        line.addExtra(Chat.text("  ", Theme.MUTED));
        line.addExtra(Chat.button("[ \u25c7 " + messages.get("catalog.detail") + " ]",
                "/xd detail " + entry.provider() + " " + entry.id(), messages.get("catalog.detail-hover")));
        return line;
    }

    public void dependencies(CommandSender sender, List<DependencyService.Summary> summaries) {
        Chat.send(sender, Chat.header(messages.get("deps.title")));
        if (summaries.isEmpty()) {
            Chat.send(sender, Chat.text("  " + messages.get("deps.empty"), Theme.WARN));
        } else {
            for (DependencyService.Summary summary : summaries) {
                TextComponent row = Chat.indent();
                row.addExtra(Chat.button("[ " + summary.installed().name() + " ]",
                        "/xd deps " + summary.installed().name(), messages.get("deps.detail-hover")));
                row.addExtra(Chat.text("  " + messages.get("deps.summary",
                        "required", summary.required(), "optional", summary.optional(),
                        "missing", summary.missing()),
                        summary.missing() > 0 ? Theme.WARN : Theme.MUTED));
                Chat.send(sender, row);
            }
        }
        Chat.send(sender, Chat.text(messages.get("deps.overview-prompt"), Theme.MUTED));
        Chat.send(sender, Chat.footer());
    }

    public void dependencies(CommandSender sender, DependencyService.Report report) {
        Chat.send(sender, Chat.header(messages.get("deps.title")));
        TextComponent title = Chat.indent();
        title.addExtra(Chat.text("  " + report.target().name(), Theme.ACCENT));
        title.addExtra(Chat.text("  " + report.target().version(), Theme.TEXT));
        Chat.send(sender, title);
        Chat.send(sender, Chat.text("  " + messages.get("deps.source", "file",
                report.target().fileName()), Theme.MUTED));
        if (report.dependencies().isEmpty()) {
            Chat.send(sender, Chat.text("  " + messages.get("deps.none"), Theme.MUTED));
        } else {
            for (DependencyService.Dependency dependency : report.dependencies()) {
                TextComponent row = Chat.indent();
                String state = messages.get(dependency.present() ? "deps.present" : "deps.missing");
                row.addExtra(Chat.text("  [" + state + "] ",
                        dependency.present() ? Theme.OK : Theme.WARN));
                row.addExtra(Chat.text(dependency.name(), Theme.TEXT));
                row.addExtra(Chat.text("  " + messages.get(
                        dependency.required() ? "deps.required" : "deps.optional"), Theme.MUTED));
                if (!dependency.present()) {
                    row.addExtra(Chat.text("  ", Theme.MUTED));
                    if (dependency.candidateProvider() != null) {
                        row.addExtra(Chat.button("[ " + messages.get("deps.install") + " ]",
                                "/xd install " + dependency.candidateProvider() + " " + dependency.candidateId(),
                                messages.get("deps.install-hover")));
                    } else {
                        row.addExtra(Chat.button("[ " + messages.get("deps.search") + " ]",
                                "/xd download " + dependency.name(), messages.get("deps.search-hover")));
                    }
                }
                Chat.send(sender, row);
            }
        }
        if (report.missing() > 0) {
            Chat.send(sender, Chat.text(messages.get("deps.prompt"), Theme.MUTED));
        }
        Chat.send(sender, Chat.footer());
    }

    public void dependencyUnknown(CommandSender sender, String query) {
        Chat.send(sender, Chat.header(messages.get("deps.title")));
        Chat.send(sender, Chat.text(messages.get("deps.unknown", "name", query), Theme.ERROR));
        Chat.send(sender, Chat.text(messages.get("deps.overview-prompt"), Theme.MUTED));
        Chat.send(sender, Chat.footer());
    }

    public void history(CommandSender sender, HistoryStore.Page page) {
        Chat.send(sender, Chat.header(messages.get("history.title")));
        if (page.total() == 0) {
            Chat.send(sender, Chat.text("  " + messages.get("history.empty"), Theme.WARN));
            Chat.send(sender, Chat.footer());
            return;
        }
        DateTimeFormatter stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
        for (HistoryEntry entry : page.entries()) {
            String time = entry.timestamp() <= 0L ? "?"
                    : Instant.ofEpochMilli(entry.timestamp()).atZone(ZoneId.systemDefault()).format(stamp);
            Chat.send(sender, Chat.text("  " + messages.get("history.entry",
                    "time", time, "action", actionLabel(entry.action()),
                    "name", entry.name(), "version", entry.version()), Theme.TEXT));
            Chat.send(sender, Chat.text("    " + messages.get("history.meta",
                    "status", statusLabel(entry.status()), "target", Chat.truncate(entry.target(), 70),
                    "source", Chat.truncate(entry.source(), 70)), Theme.MUTED));
        }
        TextComponent controls = Chat.indent();
        if (page.page() > 1) {
            controls.addExtra(Chat.button("[ " + messages.get("history.prev") + " ]",
                    "/xd history " + (page.page() - 1), messages.get("history.prev-hover")));
            controls.addExtra(Chat.text("  ", Theme.MUTED));
        }
        controls.addExtra(Chat.text("  " + messages.get("history.page", "page", page.page(),
                "pages", page.pages(), "total", page.total()), Theme.SECONDARY));
        if (page.page() < page.pages()) {
            controls.addExtra(Chat.text("  ", Theme.MUTED));
            controls.addExtra(Chat.button("[ " + messages.get("history.next") + " ]",
                    "/xd history " + (page.page() + 1), messages.get("history.next-hover")));
        }
        Chat.send(sender, controls);
        Chat.send(sender, Chat.footer());
    }

    private String actionLabel(String action) {
        return switch (action == null ? "" : action.toLowerCase(Locale.ROOT)) {
            case "download" -> messages.get("history.action.download");
            case "link" -> messages.get("history.action.link");
            case "update" -> messages.get("history.action.update");
            case "repair" -> messages.get("history.action.repair");
            case "updatelist" -> messages.get("history.action.updatelist");
            case "undo" -> messages.get("history.action-undo");
            case "configure" -> messages.get("history.action-configure");
            default -> messages.get("history.unknown");
        };
    }

    private String statusLabel(String status) {
        return switch (status == null ? "" : status.toLowerCase(Locale.ROOT)) {
            case "ok" -> messages.get("history.status-ok");
            case "failed" -> messages.get("history.status-failed");
            case "staged" -> messages.get("history.status-staged");
            case "repaired" -> messages.get("history.status-repaired");
            case "checked" -> messages.get("history.status-checked");
            case "available" -> messages.get("history.status-available");
            default -> messages.get("history.unknown");
        };
    }

    public static String sourceLabel(String provider) {
        if (provider == null) {
            return "?";
        }
        return switch (provider.toLowerCase(Locale.ROOT)) {
            case "modrinth" -> "Modrinth";
            case "modrinth-black" -> "modrinth.black";
            case "hangar" -> "Hangar";
            case "curseforge" -> "CurseForge";
            case "mctr" -> "MC-TR";
            case "link" -> "Link";
            default -> provider;
        };
    }
}
