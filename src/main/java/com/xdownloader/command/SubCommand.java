package com.xdownloader.command;

import java.util.List;
import org.bukkit.command.CommandSender;

/** One node of the {@code /xd} tree. */
public interface SubCommand {
    String name();

    default List<String> aliases() {
        return List.of();
    }

    default boolean adminOnly() {
        return false;
    }

    default boolean requiresSetup() {
        return true;
    }

    String usageKey();

    void execute(CommandSender sender, String[] args);

    default List<String> complete(CommandSender sender, String[] args) {
        return List.of();
    }
}
