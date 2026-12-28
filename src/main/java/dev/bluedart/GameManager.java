package dev.bluedart;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class GameManager {
    public enum MatchState { STOPPED, RUNNING }

    private final BlueDartPlugin plugin;
    private final Map<UUID, Team> teams = new HashMap<>();
    private final Map<Team, Location> spawns = new EnumMap<>(Team.class);
    private final Map<Team, Location> flags = new EnumMap<>(Team.class);
    private final Map<Team, Integer> scores = new EnumMap<>(Team.class);
    private final Map<Team, Boolean> flagHome = new EnumMap<>(Team.class);
    private final Map<Team, UUID> flagCarrier = new EnumMap<>(Team.class);
    private MatchState state = MatchState.STOPPED;

    public GameManager(BlueDartPlugin plugin) {
        this.plugin = plugin;
        for (Team team : Team.values()) {
            scores.put(team, 0);
            flagHome.put(team, true);
            loadLocation(team, "spawns");
            loadLocation(team, "flags");
        }
    }

    private void loadLocation(Team team, String section) {
        String path = "arena." + section + "." + team.name().toLowerCase();
        ConfigurationSection data = plugin.getConfig().getConfigurationSection(path);
        if (data == null) return;
        var world = Bukkit.getWorld(data.getString("world", ""));
        if (world == null) return;
        Location location = new Location(world, data.getDouble("x"), data.getDouble("y"),
                data.getDouble("z"), (float) data.getDouble("yaw"), (float) data.getDouble("pitch"));
        (section.equals("spawns") ? spawns : flags).put(team, location);
    }

    public void saveLocation(Team team, String section, Location location) {
        String path = "arena." + section + "." + team.name().toLowerCase();
        plugin.getConfig().set(path + ".world", location.getWorld().getName());
        plugin.getConfig().set(path + ".x", location.getX());
        plugin.getConfig().set(path + ".y", location.getY());
        plugin.getConfig().set(path + ".z", location.getZ());
        plugin.getConfig().set(path + ".yaw", location.getYaw());
        plugin.getConfig().set(path + ".pitch", location.getPitch());
        plugin.saveConfig();
        (section.equals("spawns") ? spawns : flags).put(team, location.clone());
    }

    public boolean hasSetup() { return spawns.size() == 2 && flags.size() == 2; }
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
        resetCarriedFlag(player.getUniqueId());
        teams.remove(player.getUniqueId());
    }

    public boolean start() {
        if (state == MatchState.RUNNING || !hasSetup()) return false;
        state = MatchState.RUNNING;
        scores.replaceAll((team, score) -> 0);
        flagHome.replaceAll((team, home) -> true);
        flagCarrier.clear();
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
        flagHome.replaceAll((team, home) -> true);
        flagCarrier.clear();
        Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + "&eMatch stopped: " + reason));
    }

    public void handleMove(Player player, Location to) {
        if (state != MatchState.RUNNING || to == null) return;
        Team playerTeam = teamOf(player);
        if (playerTeam == null) return;

        Team enemy = playerTeam.opponent();
        Location enemyFlag = flags.get(enemy);
        double pickupRadius = plugin.getConfig().getDouble("match.flag-pickup-radius", 1.6);
        if (Boolean.TRUE.equals(flagHome.get(enemy)) && enemyFlag != null
                && sameWorld(to, enemyFlag) && to.distanceSquared(enemyFlag) <= pickupRadius * pickupRadius) {
            flagHome.put(enemy, false);
            flagCarrier.put(enemy, player.getUniqueId());
            player.sendTitle(BlueDartPlugin.color(enemy.color() + "FLAG TAKEN"),
                    BlueDartPlugin.color("&fReturn to your base!"), 5, 35, 10);
            Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + playerTeam.color()
                    + player.getName() + " &fhas taken the " + enemy.color()
                    + enemy.displayName() + " &fflag!"));
        }

        Team carriedFlagTeam = flagCarrier.entrySet().stream()
                .filter(entry -> entry.getValue().equals(player.getUniqueId()))
                .map(entry -> entry.getKey().name()).findFirst()
                .map(Team::valueOf).orElse(null);
        if (carriedFlagTeam == null || carriedFlagTeam == playerTeam || !isFlagHome(playerTeam)) return;

        Location ownFlag = flags.get(playerTeam);
        double captureRadius = plugin.getConfig().getDouble("match.capture-radius", 2.5);
        if (ownFlag == null || !sameWorld(to, ownFlag)
                || to.distanceSquared(ownFlag) > captureRadius * captureRadius) return;

        flagCarrier.remove(carriedFlagTeam);
        flagHome.put(carriedFlagTeam, true);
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

    public void handleDeath(Player player) { resetCarriedFlag(player.getUniqueId()); }

    public void handleQuit(Player player) {
        resetCarriedFlag(player.getUniqueId());
        teams.remove(player.getUniqueId());
    }

    private void resetCarriedFlag(UUID carrier) {
        for (Team flagTeam : Team.values()) {
            if (carrier.equals(flagCarrier.get(flagTeam))) {
                flagCarrier.remove(flagTeam);
                flagHome.put(flagTeam, true);
                Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + flagTeam.color()
                        + flagTeam.displayName() + " &fflag returned to base."));
            }
        }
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
