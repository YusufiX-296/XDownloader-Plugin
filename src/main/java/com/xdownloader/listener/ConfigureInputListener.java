package com.xdownloader.listener;

import com.xdownloader.command.CommandRouter;
import java.util.Arrays;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

/** Keeps a pasted provider key out of the server command log. */
public final class ConfigureInputListener implements Listener {
    private final CommandRouter router;

    public ConfigureInputListener(CommandRouter router) {
        this.router = router;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        String message = event.getMessage();
        if (message == null || !message.startsWith("/")) {
            return;
        }
        String[] parts = message.substring(1).trim().split("\\s+");
        boolean xd = parts[0].equalsIgnoreCase("xd") || parts[0].equalsIgnoreCase("xd:xd");
        boolean configure = parts[1].equalsIgnoreCase("configure") || parts[1].equalsIgnoreCase("config")
                || parts[1].equalsIgnoreCase("ayarla");
        if (parts.length < 3 || !xd || !configure) {
            return;
        }
        event.setCancelled(true);
        router.onCommand(event.getPlayer(), null, "xd", Arrays.copyOfRange(parts, 1, parts.length));
    }
}
