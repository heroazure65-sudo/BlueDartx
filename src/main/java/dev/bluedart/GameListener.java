package dev.bluedart;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

public final class GameListener implements Listener {
    private final BlueDartPlugin plugin;

    public GameListener(BlueDartPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event.getTo() == null) return;
        // Proximity checks must run for movement within a block too; a player can
        // cross a flag/capture radius without crossing a block boundary.
        if (event.getFrom().getX() == event.getTo().getX()
                && event.getFrom().getY() == event.getTo().getY()
                && event.getFrom().getZ() == event.getTo().getZ()) return;
        plugin.games().handleMove(event.getPlayer(), event.getTo());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntityDamage(EntityDamageEvent event) {
        plugin.games().protectDroppedFlag(event);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        plugin.games().handleDamage(event);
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
    public void onRespawn(PlayerRespawnEvent event) {
        plugin.games().handleRespawn(event);
    }

    @EventHandler
    public void onItemPickup(EntityPickupItemEvent event) {
        plugin.games().handleFlagPickup(event.getEntity(), event.getItem(), event);
    }

    @EventHandler
    public void onItemDespawn(ItemDespawnEvent event) {
        plugin.games().handleFlagDespawn(event.getEntity(), event);
    }
}
