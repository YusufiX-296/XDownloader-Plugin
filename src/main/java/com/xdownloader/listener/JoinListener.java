package com.xdownloader.listener;

import com.xdownloader.XDownloader;
import com.xdownloader.ui.Chat;
import com.xdownloader.ui.Theme;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/** First-install notice and the update heads-up. */
public final class JoinListener implements Listener {
    private final XDownloader plugin;

    public JoinListener(XDownloader plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!plugin.state().completed()) {
            if (!plugin.state().noticeDelivered()) {
                String notice = plugin.messages().get("setup.first-notice");
                Chat.send(player, Chat.text(notice, Theme.ACCENT, true));
                plugin.state().markNoticeDelivered();
            }
            return;
        }
        plugin.updates().notifyJoin(player);
    }
}
