package com.xdownloader.command;

import com.xdownloader.XDownloader;
import com.xdownloader.deps.DependencyService;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import com.xdownloader.util.Schedules;
import java.util.List;
import org.bukkit.command.CommandSender;

/** Reads installed manifests and offers install buttons for missing dependencies. */
public final class DepsCommand implements SubCommand {
    private final XDownloader plugin;

    public DepsCommand(XDownloader plugin) {
        this.plugin = plugin;
    }

    @Override
    public String name() {
        return "deps";
    }

    @Override
    public List<String> aliases() {
        return List.of("dependencies", "bagimlilik");
    }

    @Override
    public String usageKey() {
        return "usage.deps";
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        String query = String.join(" ", args).trim();
        Chat.send(sender, Chat.text(plugin.messages().get("deps.checking"), Theme.MUTED));
        Schedules.async(plugin, () -> {
            try {
                if (query.isEmpty()) {
                    List<DependencyService.Summary> summaries = plugin.deps().scan();
                    Schedules.sync(plugin, () -> plugin.screens().dependencies(sender, summaries));
                    return;
                }
                DependencyService.Report report = plugin.deps().inspect(query);
                Schedules.sync(plugin, () -> {
                    if (report == null) {
                        plugin.screens().dependencyUnknown(sender, query);
                    } else {
                        plugin.screens().dependencies(sender, report);
                    }
                });
            } catch (RuntimeException failure) {
                String reason = failure.getMessage() == null ? failure.getClass().getSimpleName()
                        : failure.getMessage();
                plugin.log().error("Dependency scan failed: " + reason);
                Schedules.sync(plugin, () -> Chat.send(sender, Chat.text(
                        plugin.messages().get("deps.failed", "reason", Chat.truncate(reason, 120)),
                        Theme.ERROR)));
            }
        });
    }

    @Override
    public List<String> complete(CommandSender sender, String[] args) {
        if (args.length <= 1) {
            return plugin.deps().knownNames();
        }
        return List.of();
    }
}
