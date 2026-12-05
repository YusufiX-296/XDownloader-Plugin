package com.xdownloader.command;

import com.xdownloader.XDownloader;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import com.xdownloader.undo.UndoService;
import com.xdownloader.util.Schedules;
import java.util.List;
import org.bukkit.command.CommandSender;

/** Admin-only single-step rollback of the latest reversible action. */
public final class UndoCommand implements SubCommand {
    private final XDownloader plugin;

    public UndoCommand(XDownloader plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "undo";
    }

    @Override
    public List<String> aliases() {
        return List.of("geri-al");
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
        return "usage.undo";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length > 0) {
            Chat.send(sender, Chat.text(plugin.messages().get("usage.undo"), Theme.WARN));
            return;
        }
        if (plugin.undo().pending() == 0) {
            Chat.send(sender, Chat.text(plugin.messages().get("undo.none"), Theme.WARN));
            return;
        }
        Chat.send(sender, Chat.text(plugin.messages().get("undo.working"), Theme.MUTED));
        Schedules.async(plugin, () -> {
            UndoService.Outcome outcome = plugin.undo().undoNext();
            Schedules.sync(plugin, () -> finish(sender, outcome));
        });
    }

    private void finish(CommandSender sender, UndoService.Outcome outcome) {
        if (outcome.reload()) {
            plugin.reloadPlugin();
        }
        String action = plugin.messages().get("undo.action." + outcome.kind());
        String name = outcome.subject() == null || outcome.subject().isBlank() ? "-" : outcome.subject();
        switch (outcome.status()) {
            case "ok" -> Chat.send(sender, Chat.text(plugin.messages().get("undo.done",
                    "action", action, "name", name), Theme.OK));
            case "restart" -> Chat.send(sender, Chat.text(plugin.messages().get("undo.done-restart",
                    "action", action, "name", name), Theme.WARN));
            case "stale" -> Chat.send(sender, Chat.text(plugin.messages().get("undo.stale"), Theme.WARN));
            case "none" -> Chat.send(sender, Chat.text(plugin.messages().get("undo.none"), Theme.WARN));
            default -> Chat.send(sender, Chat.text(plugin.messages().get("undo.failed",
                    "reason", outcome.reason() == null || outcome.reason().isBlank()
                            ? "unknown" : outcome.reason()), Theme.ERROR));
        }
    }
}
