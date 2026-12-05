package com.xdownloader.config;

import com.xdownloader.state.StateStore;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Single gate for every command; nothing reaches a service before this passes. */
public final class AccessControl {
    private final StateStore state;

    public AccessControl(StateStore state) {
        this.state = state;
    }

    public boolean isAdmin(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            return true;
        }
        return player.isOp() || player.hasPermission("xdownloader.admin");
    }

    public boolean isAuthorized(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            return true;
        }
        if (isAdmin(player)) {
            return true;
        }
        if (state.mode() == AccessMode.DEFAULT) {
            return player.hasPermission("xdownloader.use");
        }
        return state.isAllowed(player.getName());
    }
}
