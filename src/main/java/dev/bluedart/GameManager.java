package dev.bluedart;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class GameManager {
    public enum MatchState { STOPPED, RUNNING }

    private static final String FLAG_DISPLAY_TAG = "bluedart_flag_display";

    private final BlueDartPlugin plugin;
    private final NamespacedKey flagItemKey;
    private final Map<UUID, Team> teams = new HashMap<>();
    private final Map<Team, Location> spawns = new EnumMap<>(Team.class);
    private final Map<Team, Location> flags = new EnumMap<>(Team.class);
    private final Map<Team, Integer> scores = new EnumMap<>(Team.class);
    private final Map<Team, Boolean> flagHome = new EnumMap<>(Team.class);
    private final Map<Team, UUID> flagCarrier = new EnumMap<>(Team.class);
    private final Map<Team, ArmorStand> flagDisplays = new EnumMap<>(Team.class);
    private final Map<Team, Item> droppedFlags = new EnumMap<>(Team.class);
    private final Map<UUID, Boolean> previousGlowing = new HashMap<>();
    private MatchState state = MatchState.STOPPED;

    public GameManager(BlueDartPlugin plugin) {
        this.plugin = plugin;
        this.flagItemKey = new NamespacedKey(plugin, "flag_team");

        for (Team team : Team.values()) {
            scores.put(team, 0);
            flagHome.put(team, true);
            loadLocation(team, "spawns");
            loadLocation(team, "flags");
        }

        removeStaleWorldArtifacts();
        for (Team team : Team.values()) {
            refreshFlagDisplay(team);
        }
    }

    private void loadLocation(Team team, String section) {
        String path = "arena." + section + "." + team.name().toLowerCase();
        ConfigurationSection data = plugin.getConfig().getConfigurationSection(path);
        if (data == null) return;

        World world = Bukkit.getWorld(data.getString("world", ""));
        if (world == null) {
            plugin.getLogger().warning("Could not load " + team.displayName() + " " + section
                    + ": world '" + data.getString("world", "") + "' is not loaded.");
            return;
        }

        Location location = new Location(world, data.getDouble("x"), data.getDouble("y"),
                data.getDouble("z"), (float) data.getDouble("yaw"), (float) data.getDouble("pitch"));
        (section.equals("spawns") ? spawns : flags).put(team, location);
    }

    public void saveLocation(Team team, String section, Location location) {
        if (location.getWorld() == null) return;

        String path = "arena." + section + "." + team.name().toLowerCase();
        plugin.getConfig().set(path + ".world", location.getWorld().getName());
        plugin.getConfig().set(path + ".x", location.getX());
        plugin.getConfig().set(path + ".y", location.getY());
        plugin.getConfig().set(path + ".z", location.getZ());
        plugin.getConfig().set(path + ".yaw", location.getYaw());
        plugin.getConfig().set(path + ".pitch", location.getPitch());
        plugin.saveConfig();

        (section.equals("spawns") ? spawns : flags).put(team, location.clone());
        if (section.equals("flags")) refreshFlagDisplay(team);
    }

    public boolean hasSetup() {
        return spawns.size() == 2 && flags.size() == 2;
    }

    public MatchState state() { return state; }
    public Team teamOf(Player player) { return teams.get(player.getUniqueId()); }
    public int score(Team team) { return scores.get(team); }
    public boolean isFlagHome(Team team) { return flagHome.getOrDefault(team, true); }
    public Location flagLocation(Team team) { return flags.get(team); }

    public boolean join(Player player, Team team) {
        if (state == MatchState.RUNNING) return false;
        teams.put(player.getUniqueId(), team);
        player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix() + team.color()
                + "You joined the " + team.displayName() + " team."));
        return true;
    }

    public void leave(Player player) {
        dropCarriedFlag(player);
        teams.remove(player.getUniqueId());
    }

    public boolean start() {
        if (state == MatchState.RUNNING || !hasSetup()) return false;

        state = MatchState.RUNNING;
        scores.replaceAll((team, score) -> 0);
        for (Team team : Team.values()) returnFlagHome(team);

        for (Player player : Bukkit.getOnlinePlayers()) {
            Team team = teamOf(player);
            if (team != null) teleportToSpawn(player, team);
        }

        Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix()
                + "&aThe match has started! Capture the enemy flag."));
        return true;
    }

    public void stop(String reason) {
        if (state == MatchState.STOPPED) return;
        state = MatchState.STOPPED;

        for (Team team : Team.values()) returnFlagHome(team);
        for (UUID carrierId : previousGlowing.keySet().toArray(UUID[]::new)) {
            clearCarrierGlow(carrierId);
        }

        Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + "&eMatch stopped: " + reason));
    }

    public void handleMove(Player player, Location to) {
        if (state != MatchState.RUNNING || to == null) return;
        Team playerTeam = teamOf(player);
        if (playerTeam == null) return;

        if (carriedFlagBy(player.getUniqueId()) == null) {
            tryPickupHomeFlag(player, playerTeam, to);
        }

        Team carriedFlagTeam = carriedFlagBy(player.getUniqueId());
        if (carriedFlagTeam == null || carriedFlagTeam == playerTeam || !isFlagHome(playerTeam)) return;

        Location ownFlag = flags.get(playerTeam);
        double captureRadius = plugin.getConfig().getDouble("match.capture-radius", 2.5);
        if (ownFlag == null || !sameWorld(to, ownFlag)
                || to.distanceSquared(ownFlag) > captureRadius * captureRadius) return;

        returnFlagHome(carriedFlagTeam);
        int newScore = scores.merge(playerTeam, 1, Integer::sum);

        Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + playerTeam.color()
                + player.getName() + " &fscored! " + Team.RED.color() + scores.get(Team.RED)
                + " &7- " + Team.BLUE.color() + scores.get(Team.BLUE)));
        player.sendTitle(BlueDartPlugin.color("&6CAPTURE!"),
                BlueDartPlugin.color("&fYour team scored."), 5, 40, 10);

        int target = plugin.getConfig().getInt("match.score-to-win", 3);
        if (newScore >= target) {
            Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + playerTeam.color()
                    + playerTeam.displayName() + " team wins the match!"));
            stop("match complete");
        }
    }

    private void tryPickupHomeFlag(Player player, Team playerTeam, Location playerLocation) {
        Team enemy = playerTeam.opponent();
        Location enemyFlag = flags.get(enemy);
        double pickupRadius = plugin.getConfig().getDouble("match.flag-pickup-radius", 1.6);

        if (!Boolean.TRUE.equals(flagHome.get(enemy)) || enemyFlag == null
                || !sameWorld(playerLocation, enemyFlag)
                || playerLocation.distanceSquared(enemyFlag) > pickupRadius * pickupRadius) return;

        flagHome.put(enemy, false);
        removeFlagDisplay(enemy);
        flagCarrier.put(enemy, player.getUniqueId());
        applyCarrierGlow(player);

        player.sendTitle(BlueDartPlugin.color(enemy.color() + "FLAG TAKEN"),
                BlueDartPlugin.color("&fReturn to your base!"), 5, 35, 10);
        Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + playerTeam.color()
                + player.getName() + " &fhas taken the " + enemy.color()
                + enemy.displayName() + " &fflag!"));
    }

    public void handleDeath(Player player) {
        dropCarriedFlag(player);
    }

    public void handleQuit(Player player) {
        dropCarriedFlag(player);
        teams.remove(player.getUniqueId());
    }

    public void handleRespawn(org.bukkit.event.player.PlayerRespawnEvent event) {
        if (state != MatchState.RUNNING) return;
        Team team = teamOf(event.getPlayer());
        Location spawn = team == null ? null : spawns.get(team);
        if (spawn != null) event.setRespawnLocation(spawn.clone());
    }

    public void handleFlagPickup(Entity collector, Item item,
                                 org.bukkit.event.entity.EntityPickupItemEvent event) {
        Team flagTeam = readFlagTeam(item);
        if (flagTeam == null) return;

        // Never let a mob or an unassigned player consume a match flag.
        event.setCancelled(true);
        if (state != MatchState.RUNNING || !isTrackedDroppedFlag(flagTeam, item)) return;
        if (!(collector instanceof Player player)) return;

        Team playerTeam = teamOf(player);
        if (playerTeam == null || carriedFlagBy(player.getUniqueId()) != null) return;

        removeDroppedFlag(flagTeam);

        if (playerTeam == flagTeam) {
            flagHome.put(flagTeam, true);
            refreshFlagDisplay(flagTeam);
            Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + playerTeam.color()
                    + player.getName() + " &freturned their team's dropped flag!"));
            player.sendTitle(BlueDartPlugin.color("&aFLAG RETURNED"),
                    BlueDartPlugin.color("&fYour flag is safe."), 5, 30, 10);
            return;
        }

        flagCarrier.put(flagTeam, player.getUniqueId());
        flagHome.put(flagTeam, false);
        applyCarrierGlow(player);
        player.sendTitle(BlueDartPlugin.color(flagTeam.color() + "FLAG TAKEN"),
                BlueDartPlugin.color("&fCarry it back to your base!"), 5, 35, 10);
        Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + playerTeam.color()
                + player.getName() + " &fpicked up the dropped " + flagTeam.color()
                + flagTeam.displayName() + " &fflag!"));
    }

    public void handleFlagDespawn(Item item,
                                  org.bukkit.event.entity.ItemDespawnEvent event) {
        Team flagTeam = readFlagTeam(item);
        if (flagTeam == null || !isTrackedDroppedFlag(flagTeam, item)) return;

        event.setCancelled(true);
        returnFlagHome(flagTeam);
        Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + flagTeam.color()
                + flagTeam.displayName() + " &fflag returned to base after being left unattended."));
    }

    private void dropCarriedFlag(Player player) {
        Team flagTeam = carriedFlagBy(player.getUniqueId());
        if (flagTeam == null) return;

        flagCarrier.remove(flagTeam);
        clearCarrierGlow(player.getUniqueId());

        Location dropLocation = player.getLocation();
        if (dropLocation.getWorld() == null) {
            returnFlagHome(flagTeam);
            return;
        }

        ItemStack banner = new ItemStack(flagTeam == Team.RED ? Material.RED_BANNER : Material.BLUE_BANNER);
        ItemMeta meta = banner.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(BlueDartPlugin.color(flagTeam.color() + flagTeam.displayName() + " Flag"));
            meta.getPersistentDataContainer().set(flagItemKey, PersistentDataType.STRING, flagTeam.name());
            banner.setItemMeta(meta);
        }

        Item dropped = dropLocation.getWorld().dropItemNaturally(dropLocation, banner);
        dropped.setPickupDelay(10);
        dropped.setCustomName(BlueDartPlugin.color(flagTeam.color() + "Dropped " + flagTeam.displayName() + " Flag"));
        dropped.setCustomNameVisible(true);
        droppedFlags.put(flagTeam, dropped);

        Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + flagTeam.color()
                + flagTeam.displayName() + " &fflag was dropped! Recover it or steal it."));
    }

    private Team readFlagTeam(Item item) {
        if (item == null || !item.getItemStack().hasItemMeta()) return null;
        ItemMeta meta = item.getItemStack().getItemMeta();
        String value = meta.getPersistentDataContainer().get(flagItemKey, PersistentDataType.STRING);
        return Team.fromArgument(value);
    }

    private boolean isTrackedDroppedFlag(Team team, Item item) {
        Item tracked = droppedFlags.get(team);
        return tracked != null && tracked.getUniqueId().equals(item.getUniqueId());
    }

    private Team carriedFlagBy(UUID playerId) {
        for (Map.Entry<Team, UUID> entry : flagCarrier.entrySet()) {
            if (entry.getValue().equals(playerId)) return entry.getKey();
        }
        return null;
    }

    private void returnFlagHome(Team flagTeam) {
        UUID carrierId = flagCarrier.remove(flagTeam);
        if (carrierId != null) clearCarrierGlow(carrierId);

        removeDroppedFlag(flagTeam);
        flagHome.put(flagTeam, true);
        refreshFlagDisplay(flagTeam);
    }

    private void applyCarrierGlow(Player player) {
        previousGlowing.putIfAbsent(player.getUniqueId(), player.isGlowing());
        player.setGlowing(true);
    }

    private void clearCarrierGlow(UUID playerId) {
        Boolean wasGlowing = previousGlowing.remove(playerId);
        Player player = Bukkit.getPlayer(playerId);
        if (wasGlowing != null && player != null) player.setGlowing(wasGlowing);
    }

    private void refreshFlagDisplay(Team team) {
        removeFlagDisplay(team);
        if (!Boolean.TRUE.equals(flagHome.get(team))) return;

        Location base = flags.get(team);
        if (base == null || base.getWorld() == null) return;

        Location displayLocation = base.clone().add(0, 0.25, 0);
        ArmorStand display = base.getWorld().spawn(displayLocation, ArmorStand.class);
        display.setVisible(false);
        display.setGravity(false);
        display.setInvulnerable(true);
        display.setSilent(true);
        display.setPersistent(true);
        display.setBasePlate(false);
        display.setCustomName(BlueDartPlugin.color(team.color() + team.displayName() + " Flag"));
        display.setCustomNameVisible(true);
        display.addScoreboardTag(FLAG_DISPLAY_TAG);
        if (display.getEquipment() != null) {
            display.getEquipment().setHelmet(new ItemStack(
                    team == Team.RED ? Material.RED_BANNER : Material.BLUE_BANNER));
        }
        flagDisplays.put(team, display);
    }

    private void removeFlagDisplay(Team team) {
        ArmorStand display = flagDisplays.remove(team);
        if (display != null && display.isValid()) display.remove();
    }

    private void removeDroppedFlag(Team team) {
        Item item = droppedFlags.remove(team);
        if (item != null && item.isValid()) item.remove();
    }

    private void removeStaleWorldArtifacts() {
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (entity.getScoreboardTags().contains(FLAG_DISPLAY_TAG)) {
                    entity.remove();
                    continue;
                }
                if (entity instanceof Item item && readFlagTeam(item) != null) {
                    item.remove();
                }
            }
        }
    }

    public void cleanup() {
        for (Team team : Team.values()) {
            removeFlagDisplay(team);
            removeDroppedFlag(team);
        }
        for (UUID playerId : previousGlowing.keySet().toArray(UUID[]::new)) {
            clearCarrierGlow(playerId);
        }
        flagCarrier.clear();
    }

    private void teleportToSpawn(Player player, Team team) {
        Location spawn = spawns.get(team);
        if (spawn != null) player.teleport(spawn);
    }

    private boolean sameWorld(Location first, Location second) {
        return first.getWorld() != null && second.getWorld() != null
                && first.getWorld().getUID().equals(second.getWorld().getUID());
    }
}
