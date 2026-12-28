package dev.bluedart;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class GameListener implements Listener {
    private final BlueDartPlugin plugin;

    public GameListener(BlueDartPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event.getTo() == null) return;
        if (event.getFrom().getBlockX() == event.getTo().getBlockX()
                && event.getFrom().getBlockY() == event.getTo().getBlockY()
                && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) return;
        plugin.games().handleMove(event.getPlayer(), event.getTo());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        plugin.games().handleDeath(event.getEntity());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.games().handleQuit(event.getPlayer());
    }

    @EventHandler
    public void onItemPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player) {
            plugin.games().handleFlagPickup(player, event.getItem(), event);
        }
    }

    @EventHandler
    public void onItemDespawn(ItemDespawnEvent event) {
        plugin.games().handleFlagDespawn(event.getEntity(), event);
    }
}
