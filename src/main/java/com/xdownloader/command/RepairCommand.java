package com.xdownloader.command;

import com.xdownloader.XDownloader;
import com.xdownloader.repair.RepairService;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import java.util.List;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.command.CommandSender;

/** Verifies and re-downloads every registered jar. */
@SuppressWarnings("deprecation")
public final class RepairCommand implements SubCommand {
    private final XDownloader plugin;

    public RepairCommand(XDownloader plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "repair";
    }

    @Override
    public String usageKey() {
        return "usage.repair";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        Chat.send(sender, Chat.text(plugin.messages().get("repair.checking"), Theme.MUTED));
        plugin.repairs().repairAsync(outcomes -> render(sender, outcomes));
    }

    private void render(CommandSender sender, List<RepairService.Outcome> outcomes) {
        Chat.send(sender, Chat.header(plugin.messages().get("repair.title")));
        if (outcomes.isEmpty()) {
            Chat.send(sender, Chat.text(plugin.messages().get("repair.none"), Theme.WARN));
        }
        int repaired = 0;
        int failed = 0;
        for (RepairService.Outcome outcome : outcomes) {
            TextComponent line = Chat.indent();
            String status;
            switch (outcome.status()) {
                case RepairService.REPAIRED -> {
                    status = "\u2714 " + plugin.messages().get("repair.status-repaired");
                    repaired++;
                }
                case RepairService.FAILED -> {
                    status = "\u2716 " + plugin.messages().get("repair.status-failed");
                    failed++;
                }
                case RepairService.PENDING -> status = "\u21bb " + plugin.messages().get("repair.status-pending");
                default -> status = "\u2714 " + plugin.messages().get("repair.status-ok");
            }
            line.addExtra(Chat.text(status + " ", outcome.status().equals(RepairService.FAILED)
                    ? Theme.ERROR : Theme.OK));
            line.addExtra(Chat.text(outcome.name(), Theme.STRONG));
            if (!outcome.detail().isBlank()) {
                line.addExtra(Chat.text("  " + Chat.truncate(outcome.detail(), 60), Theme.MUTED));
            }
            Chat.send(sender, line);
        }
        Chat.send(sender, Chat.text(plugin.messages().get("repair.summary", "ok", outcomes.size() - repaired
                - failed, "repaired", repaired, "failed", failed), Theme.TEXT));
        Chat.send(sender, Chat.footer());
    }
}
