package dev.bluedart;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.File;
import java.io.IOException;
import java.util.Comparator;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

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
    private final Map<UUID, Float> previousWalkSpeeds = new HashMap<>();
    private final Map<UUID, Long> spawnProtectedUntil = new HashMap<>();
    private final Map<Team, Long> droppedAt = new EnumMap<>(Team.class);
    private final Map<Team, Long> flagAwaySince = new EnumMap<>(Team.class);
    private final Map<Team, Boolean> flagCurseActive = new EnumMap<>(Team.class);
    private final Map<Team, Integer> emptyTeamSeconds = new EnumMap<>(Team.class);
    private final Map<Team, Integer> teamCredits = new EnumMap<>(Team.class);
    private final Map<Team, Map<String, Integer>> teamUpgradeLevels = new EnumMap<>(Team.class);
    private final Map<UUID, Integer> wallet = new HashMap<>();
    private final Map<UUID, PlayerStats> matchStats = new HashMap<>();
    private final Map<UUID, Map<UUID, Long>> damageContributors = new HashMap<>();
    private final File coinsFile;
    private final YamlConfiguration coinsData;

    private final Map<UUID, Scoreboard> originalScoreboards = new HashMap<>();
    private final Map<UUID, Scoreboard> gameScoreboards = new HashMap<>();
    private final Map<UUID, Objective> sidebarObjectives = new HashMap<>();
    private final Map<UUID, Set<String>> sidebarEntries = new HashMap<>();

    private MatchState state = MatchState.STOPPED;
    private int elapsedSeconds;
    private BukkitTask hudTask;

    public GameManager(BlueDartPlugin plugin) {
        this.plugin = plugin;
        this.flagItemKey = new NamespacedKey(plugin, "flag_team");
        this.coinsFile = new File(plugin.getDataFolder(), "coins.yml");
        this.coinsData = YamlConfiguration.loadConfiguration(coinsFile);
        for (String key : coinsData.getKeys(false)) {
            try {
                wallet.put(UUID.fromString(key), Math.max(0, coinsData.getInt(key)));
            } catch (IllegalArgumentException ignored) {
                plugin.getLogger().warning("Ignoring invalid UUID in coins.yml: " + key);
            }
        }

        for (Team team : Team.values()) {
            scores.put(team, 0);
            flagHome.put(team, true);
            teamCredits.put(team, 0);
            flagCurseActive.put(team, false);
            Map<String, Integer> levels = new HashMap<>();
            levels.put("swift", 0);
            levels.put("fortify", 0);
            levels.put("power", 0);
            teamUpgradeLevels.put(team, levels);
            emptyTeamSeconds.put(team, 0);
            loadLocation(team, "spawns");
            loadLocation(team, "flags");
        }

        removeStaleWorldArtifacts();
        for (Team team : Team.values()) refreshFlagDisplay(team);
    }


    private static final class PlayerStats {
        int kills;
        int deaths;
        int assists;
        int captures;
        int flagReturns;
    }

    public int coins(Player player) {
        return wallet.getOrDefault(player.getUniqueId(), 0);
    }

    public int teamCredits(Team team) {
        return teamCredits.getOrDefault(team, 0);
    }

    private void saveWallet() {
        for (Map.Entry<UUID, Integer> entry : wallet.entrySet()) {
            coinsData.set(entry.getKey().toString(), Math.max(0, entry.getValue()));
        }
        try {
            if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
                plugin.getLogger().warning("Could not create the BlueDart data folder.");
                return;
            }
            coinsData.save(coinsFile);
        } catch (IOException exception) {
            plugin.getLogger().warning("Could not save coins.yml: " + exception.getMessage());
        }
    }

    private void rewardCoins(Player player, int amount, String reason) {
        if (amount <= 0) return;
        int total = wallet.merge(player.getUniqueId(), amount, Integer::sum);
        player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                + "&6+" + amount + " coins &7(" + reason + ") &8• &eBalance: " + total));
        saveWallet();
    }

    private void grantTeamCredits(Team team, int amount) {
        if (team != null && amount > 0) {
            teamCredits.merge(team, amount, Integer::sum);
        }
    }

    public void showStats(Player player) {
        PlayerStats stats = matchStats.computeIfAbsent(player.getUniqueId(), ignored -> new PlayerStats());
        player.sendMessage(BlueDartPlugin.color("&8&m------ &9&lBlue&c&lDart &fMatch Stats &8&m------"));
        player.sendMessage(BlueDartPlugin.color("&fKills: &a" + stats.kills
                + "  &fDeaths: &c" + stats.deaths + "  &fAssists: &e" + stats.assists));
        player.sendMessage(BlueDartPlugin.color("&fCaptures: &6" + stats.captures
                + "  &fFlag returns: &b" + stats.flagReturns));
        player.sendMessage(BlueDartPlugin.color("&fWallet: &6" + coins(player)
                + " coins &8| &fTeam credits: &e"
                + (teamOf(player) == null ? 0 : teamCredits(teamOf(player)))));
    }

    public void showShop(Player player) {
        player.sendMessage(BlueDartPlugin.color("&8&m------ &6&lBlueDart Shop &8&m------"));
        player.sendMessage(BlueDartPlugin.color("&e/bd buy speed &7- Speed II, 15s: &6"
                + plugin.getConfig().getInt("economy.shop.speed-cost", 25)));
        player.sendMessage(BlueDartPlugin.color("&e/bd buy shield &7- Resistance II, 8s: &6"
                + plugin.getConfig().getInt("economy.shop.shield-cost", 30)));
        player.sendMessage(BlueDartPlugin.color("&e/bd buy gap &7- Golden apple: &6"
                + plugin.getConfig().getInt("economy.shop.golden-apple-cost", 35)));
        player.sendMessage(BlueDartPlugin.color("&e/bd buy pearl &7- Ender pearl: &6"
                + plugin.getConfig().getInt("economy.shop.ender-pearl-cost", 45)));
        player.sendMessage(BlueDartPlugin.color("&e/bd buy arrows &7- 8 arrows: &6"
                + plugin.getConfig().getInt("economy.shop.arrows-cost", 12)));
        player.sendMessage(BlueDartPlugin.color("&e/bd buy sword &7- Iron sword: &6"
                + plugin.getConfig().getInt("economy.shop.sword-cost", 55)));
        player.sendMessage(BlueDartPlugin.color("&e/bd buy bow &7- Bow: &6"
                + plugin.getConfig().getInt("economy.shop.bow-cost", 55)));
        player.sendMessage(BlueDartPlugin.color("&e/bd buy armor &7- Full iron armor set: &6"
                + plugin.getConfig().getInt("economy.shop.armor-cost", 100)));
        player.sendMessage(BlueDartPlugin.color("&e/bd upgrade <swift|fortify|power> &7- Shared team buffs"));
        player.sendMessage(BlueDartPlugin.color("&e/bd upgrade curse &7- Slow and weaken a flag carrier after "
                + plugin.getConfig().getInt("match.flag-curse-unlock-seconds", 90) + "s"));
        player.sendMessage(BlueDartPlugin.color("&7Team credits: &6"
                + (teamOf(player) == null ? 0 : teamCredits(teamOf(player)))));
        player.sendMessage(BlueDartPlugin.color("&7Your balance: &6" + coins(player) + " coins"));
    }

    public boolean buyItem(Player player, String itemName) {
        if (state != MatchState.RUNNING || teamOf(player) == null) {
            player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                    + "&cYou can only use the shop while playing in a match."));
            return false;
        }

        String item = itemName.toLowerCase();
        int cost;
        ItemStack reward = null;
        PotionEffect effect = null;
        switch (item) {
            case "speed" -> {
                cost = plugin.getConfig().getInt("economy.shop.speed-cost", 25);
                effect = new PotionEffect(PotionEffectType.SPEED, 20 * 15, 1, true, false, true);
            }
            case "shield" -> {
                cost = plugin.getConfig().getInt("economy.shop.shield-cost", 30);
                effect = new PotionEffect(PotionEffectType.RESISTANCE, 20 * 8, 1, true, false, true);
            }
            case "gap", "goldenapple" -> {
                cost = plugin.getConfig().getInt("economy.shop.golden-apple-cost", 35);
                reward = new ItemStack(Material.GOLDEN_APPLE);
            }
            case "pearl", "enderpearl" -> {
                cost = plugin.getConfig().getInt("economy.shop.ender-pearl-cost", 45);
                reward = new ItemStack(Material.ENDER_PEARL);
            }
            case "arrows" -> {
                cost = plugin.getConfig().getInt("economy.shop.arrows-cost", 12);
                reward = new ItemStack(Material.ARROW, 8);
            }
            case "sword" -> {
                cost = plugin.getConfig().getInt("economy.shop.sword-cost", 55);
                reward = new ItemStack(Material.IRON_SWORD);
            }
            case "bow" -> {
                cost = plugin.getConfig().getInt("economy.shop.bow-cost", 55);
                reward = new ItemStack(Material.BOW);
            }
            case "armor" -> {
                cost = plugin.getConfig().getInt("economy.shop.armor-cost", 100);
                int emptySlots = 0;
                for (ItemStack stack : player.getInventory().getStorageContents()) {
                    if (stack == null || stack.getType().isAir()) emptySlots++;
                }
                if (emptySlots < 4) {
                    player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                            + "&cYou need at least four empty inventory slots for the armor set."));
                    return false;
                }
                reward = null;
            }
            default -> {
                player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                        + "&cUnknown item. Use /bd shop."));
                return false;
            }
        }

        int balance = coins(player);
        if (balance < cost) {
            player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                    + "&cYou need " + (cost - balance) + " more coins."));
            return false;
        }
        if (item.equals("armor")) {
            player.getInventory().addItem(
                    new ItemStack(Material.IRON_HELMET),
                    new ItemStack(Material.IRON_CHESTPLATE),
                    new ItemStack(Material.IRON_LEGGINGS),
                    new ItemStack(Material.IRON_BOOTS));
        } else if (reward != null) {
            Map<Integer, ItemStack> leftovers = player.getInventory().addItem(reward);
            if (!leftovers.isEmpty()) {
                player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                        + "&cYour inventory is full."));
                return false;
            }
        } else if (effect != null) {
            player.addPotionEffect(effect, true);
        }

        wallet.put(player.getUniqueId(), balance - cost);
        saveWallet();
        player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                + "&aPurchased &f" + item + " &afor &6" + cost + " coins."));
        return true;
    }

    public boolean buyTeamUpgrade(Player player, String upgradeName) {
        Team team = teamOf(player);
        if (state != MatchState.RUNNING || team == null) {
            player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                    + "&cYou must be playing in a match to buy a team upgrade."));
            return false;
        }

        String upgrade = upgradeName.toLowerCase();
        int cost;
        switch (upgrade) {
            case "swift" -> cost = plugin.getConfig().getInt("economy.team-upgrades.swift-cost", 70);
            case "fortify" -> cost = plugin.getConfig().getInt("economy.team-upgrades.fortify-cost", 80);
            case "power" -> cost = plugin.getConfig().getInt("economy.team-upgrades.power-cost", 90);
            case "curse" -> cost = plugin.getConfig().getInt("economy.team-upgrades.curse-cost", 85);
            default -> {
                player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                        + "&cChoose swift, fortify, power or curse."));
                return false;
            }
        }

        if (upgrade.equals("curse")) {
            long awaySince = flagAwaySince.getOrDefault(team, 0L);
            int unlockSeconds = Math.max(0, plugin.getConfig().getInt("match.flag-curse-unlock-seconds", 90));
            if (isFlagHome(team) || awaySince == 0L || System.currentTimeMillis() - awaySince < unlockSeconds * 1000L) {
                player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                        + "&cFlag Curse unlocks after your flag has been away for "
                        + unlockSeconds + " seconds."));
                return false;
            }
            if (flagCurseActive.getOrDefault(team, false)) {
                player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                        + "&eYour team's Flag Curse is already active."));
                return false;
            }
            if (teamCredits(team) < cost) {
                player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                        + "&cYour team needs " + (cost - teamCredits(team)) + " more team credits."));
                return false;
            }
            teamCredits.put(team, teamCredits(team) - cost);
            flagCurseActive.put(team, true);
            Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + team.color()
                    + team.displayName() + " &factivated &dFlag Curse&f! The enemy flag carrier is weakened."));
            applyTeamUpgrades();
            refreshHud();
            return true;
        }

        Map<String, Integer> levels = teamUpgradeLevels.get(team);
        int level = levels.getOrDefault(upgrade, 0);
        if (level >= 2) {
            player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                    + "&cYour team already has the maximum level of that upgrade."));
            return false;
        }
        if (teamCredits(team) < cost) {
            player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                    + "&cYour team needs " + (cost - teamCredits(team)) + " more team credits."));
            return false;
        }

        teamCredits.put(team, teamCredits(team) - cost);
        levels.put(upgrade, level + 1);
        Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + team.color()
                + team.displayName() + " &fteam purchased &e" + upgrade
                + " &fupgrade (level " + (level + 1) + ")."));
        applyTeamUpgrades();
        refreshHud();
        return true;
    }

    private void applyTeamUpgrades() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Team team = teamOf(player);
            if (team == null) continue;
            Map<String, Integer> levels = teamUpgradeLevels.get(team);
            applyTeamEffect(player, PotionEffectType.SPEED, levels.getOrDefault("swift", 0));
            applyTeamEffect(player, PotionEffectType.RESISTANCE, levels.getOrDefault("fortify", 0));
            applyTeamEffect(player, PotionEffectType.STRENGTH, levels.getOrDefault("power", 0));
        }
        for (Team flagTeam : Team.values()) {
            if (!flagCurseActive.getOrDefault(flagTeam, false)) continue;
            UUID carrierId = flagCarrier.get(flagTeam);
            Player carrier = carrierId == null ? null : Bukkit.getPlayer(carrierId);
            if (carrier != null) {
                applyTimedEffect(carrier, PotionEffectType.SLOWNESS, 1);
                applyTimedEffect(carrier, PotionEffectType.WEAKNESS, 0);
            }
        }
    }

    private void applyTimedEffect(Player player, PotionEffectType type, int amplifier) {
        PotionEffect current = player.getPotionEffect(type);
        if (current == null || current.getAmplifier() < amplifier || current.getDuration() < 30) {
            player.addPotionEffect(new PotionEffect(type, 80, amplifier, true, false, true), true);
        }
    }

    private void applyTeamEffect(Player player, PotionEffectType type, int level) {
        if (level <= 0) return;
        int amplifier = level - 1;
        PotionEffect current = player.getPotionEffect(type);
        if (current == null || current.getAmplifier() < amplifier || current.getDuration() < 30) {
            player.addPotionEffect(new PotionEffect(type, 80, amplifier, true, false, true), true);
        }
    }

    private boolean isNearOwnSpawn(Player player) {
        Team team = teamOf(player);
        Location spawn = team == null ? null : spawns.get(team);
        if (spawn == null || !sameWorld(player.getLocation(), spawn)) return false;
        double radius = Math.max(0, plugin.getConfig().getDouble("match.spawn-protection-radius", 10.0));
        return player.getLocation().distanceSquared(spawn) <= radius * radius;
    }

    private boolean isSpawnProtected(Player player) {
        return System.currentTimeMillis() < spawnProtectedUntil.getOrDefault(player.getUniqueId(), 0L)
                || isNearOwnSpawn(player);
    }

    public void handleDamage(EntityDamageByEntityEvent event) {
        if (state != MatchState.RUNNING || !(event.getEntity() instanceof Player victim)) return;
        Player attacker = null;
        if (event.getDamager() instanceof Player direct) {
            attacker = direct;
        } else if (event.getDamager() instanceof Projectile projectile
                && projectile.getShooter() instanceof Player shooter) {
            attacker = shooter;
        }
        if (attacker == null) return;

        Team victimTeam = teamOf(victim);
        Team attackerTeam = teamOf(attacker);
        if (victimTeam == null || attackerTeam == null || victimTeam == attackerTeam
                || isSpawnProtected(victim) || isSpawnProtected(attacker)) {
            event.setCancelled(true);
            return;
        }

        if (event.getFinalDamage() > 0) {
            damageContributors.computeIfAbsent(victim.getUniqueId(), ignored -> new HashMap<>())
                    .put(attacker.getUniqueId(), System.currentTimeMillis());
        }
    }

    private void applyCarrierSlowdown(Player player) {
        previousWalkSpeeds.putIfAbsent(player.getUniqueId(), player.getWalkSpeed());
        float speed = (float) plugin.getConfig().getDouble("match.flag-carrier-walk-speed", 0.15);
        player.setWalkSpeed(Math.max(0.05f, Math.min(1.0f, speed)));
    }

    private void clearCarrierSlowdown(UUID playerId) {
        Float previous = previousWalkSpeeds.remove(playerId);
        Player player = Bukkit.getPlayer(playerId);
        if (previous != null && player != null) player.setWalkSpeed(previous);
    }

    private void maintainDroppedFlags() {
        long now = System.currentTimeMillis();
        int timeout = plugin.getConfig().getInt("match.dropped-flag-return-seconds", 45);
        for (Team team : Team.values()) {
            Item dropped = droppedFlags.get(team);
            if (dropped == null) continue;
            if (!dropped.isValid()) {
                returnFlagHome(team);
                Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + team.color()
                        + team.displayName() + " &fflag was automatically recovered."));
            } else if (timeout > 0 && now - droppedAt.getOrDefault(team, now) >= timeout * 1000L) {
                returnFlagHome(team);
                Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + team.color()
                        + team.displayName() + " &fflag returned to base after the recovery timer expired."));
            }
        }
    }

    private void checkTeamForfeit() {
        int grace = Math.max(1, plugin.getConfig().getInt("match.empty-team-forfeit-seconds", 15));
        for (Team team : Team.values()) {
            if (players(team) == 0) {
                emptyTeamSeconds.merge(team, 1, Integer::sum);
            } else {
                emptyTeamSeconds.put(team, 0);
            }
        }
        int redEmpty = emptyTeamSeconds.getOrDefault(Team.RED, 0);
        int blueEmpty = emptyTeamSeconds.getOrDefault(Team.BLUE, 0);
        if (redEmpty >= grace && blueEmpty >= grace) {
            stop("both teams left the match");
        } else if (redEmpty >= grace) {
            finishMatch(Team.BLUE, "Red team forfeited");
        } else if (blueEmpty >= grace) {
            finishMatch(Team.RED, "Blue team forfeited");
        }
    }

    private void announceTopPlayers() {
        List<Map.Entry<UUID, PlayerStats>> ranked = new ArrayList<>(matchStats.entrySet());
        ranked.sort(Comparator.<Map.Entry<UUID, PlayerStats>>comparingInt(e ->
                e.getValue().captures * 100 + e.getValue().flagReturns * 10
                        + e.getValue().kills * 3 + e.getValue().assists).reversed());
        if (ranked.isEmpty()) return;
        Bukkit.broadcastMessage(BlueDartPlugin.color("&8&m------ &6&lMatch MVPs &8&m------"));
        int place = 1;
        for (Map.Entry<UUID, PlayerStats> entry : ranked) {
            if (place > 3) break;
            String name = Bukkit.getOfflinePlayer(entry.getKey()).getName();
            if (name == null) name = "Player";
            PlayerStats stats = entry.getValue();
            Bukkit.broadcastMessage(BlueDartPlugin.color("&e#" + place + " &f" + name
                    + " &8- &6" + stats.captures + " captures, &a" + stats.kills
                    + " kills, &b" + stats.flagReturns + " returns"));
            place++;
        }
    }

    private void loadLocation(Team team, String section) {
        String path = "arena." + section + "." + team.name().toLowerCase();
        ConfigurationSection data = plugin.getConfig().getConfigurationSection(path);
        if (data == null) return;

        String worldName = data.getString("world", "");
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            plugin.getLogger().warning("Could not load " + team.displayName() + " " + section
                    + ": world '" + worldName + "' is not loaded.");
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
    public int score(Team team) { return scores.getOrDefault(team, 0); }
    public int elapsedSeconds() { return elapsedSeconds; }
    public boolean isFlagHome(Team team) { return flagHome.getOrDefault(team, true); }
    public Location flagLocation(Team team) { return flags.get(team); }

    public int players(Team team) {
        return countPlayers(team, null);
    }

    public String startProblem() {
        if (state == MatchState.RUNNING) return "A match is already running.";
        if (!hasSetup()) return "Set both team flags and spawns first.";

        int minimum = Math.max(1, plugin.getConfig().getInt("match.minimum-players-per-team", 1));
        for (Team team : Team.values()) {
            int online = players(team);
            if (online < minimum) {
                return "Need at least " + minimum + " online player"
                        + (minimum == 1 ? "" : "s") + " on each team. "
                        + team.displayName() + " has " + online + ".";
            }
        }
        return "";
    }

    public boolean join(Player player, Team team) {
        if (state == MatchState.RUNNING) return false;

        UUID playerId = player.getUniqueId();
        Team current = teams.get(playerId);
        if (current == team) {
            player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                    + "&eYou are already on the " + team.color() + team.displayName() + " &eteam."));
            return true;
        }

        int targetSize = countPlayers(team, playerId);
        int otherSize = countPlayers(team.opponent(), playerId);
        int maximum = plugin.getConfig().getInt("match.players-per-team", 8);

        if (maximum > 0 && targetSize >= maximum) {
            player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                    + "&cThat team is full. Choose the other team or use /bd join auto."));
            return false;
        }

        if (plugin.getConfig().getBoolean("match.balance-teams", true)
                && targetSize > otherSize) {
            player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                    + "&cTeams are balanced automatically. Choose " + team.opponent().color()
                    + team.opponent().displayName() + " &cor use /bd join auto."));
            return false;
        }

        teams.put(playerId, team);
        player.sendMessage(BlueDartPlugin.color(plugin.messagePrefix() + team.color()
                + "You joined the " + team.displayName() + " team."));
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.5f);
        refreshHud();
        return true;
    }

    public boolean joinAuto(Player player) {
        int red = countPlayers(Team.RED, player.getUniqueId());
        int blue = countPlayers(Team.BLUE, player.getUniqueId());

        Team selected;
        if (red == blue) {
            selected = ThreadLocalRandom.current().nextBoolean() ? Team.RED : Team.BLUE;
        } else {
            selected = red < blue ? Team.RED : Team.BLUE;
        }
        return join(player, selected);
    }

    public void leave(Player player) {
        dropCarriedFlag(player);
        teams.remove(player.getUniqueId());
        spawnProtectedUntil.remove(player.getUniqueId());
        damageContributors.remove(player.getUniqueId());
        for (Map<UUID, Long> contributors : damageContributors.values()) {
            contributors.remove(player.getUniqueId());
        }
        restoreHud(player);
        refreshHud();
    }

    public boolean start() {
        if (!startProblem().isEmpty()) return false;

        state = MatchState.RUNNING;
        elapsedSeconds = 0;
        scores.replaceAll((team, score) -> 0);
        matchStats.clear();
        damageContributors.clear();
        emptyTeamSeconds.replaceAll((team, seconds) -> 0);
        teamCredits.replaceAll((team, credits) -> 0);
        teamUpgradeLevels.values().forEach(levels -> levels.replaceAll((name, level) -> 0));
        for (Team team : Team.values()) returnFlagHome(team);

        for (Player player : Bukkit.getOnlinePlayers()) {
            Team team = teamOf(player);
            if (team == null) continue;
            teleportToSpawn(player, team);
            int protectionSeconds = Math.max(0, plugin.getConfig().getInt("match.spawn-protection-seconds", 4));
            spawnProtectedUntil.put(player.getUniqueId(), System.currentTimeMillis() + protectionSeconds * 1000L);
            player.sendTitle(BlueDartPlugin.color("&a&lMATCH STARTED"),
                    BlueDartPlugin.color("&fCapture the enemy flag!"), 5, 35, 10);
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.8f, 1.2f);
        }

        Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix()
                + "&aThe match has started! &7Capture the enemy flag."));
        refreshHud();

        if (hudTask != null) hudTask.cancel();
        hudTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickMatch, 20L, 20L);
        return true;
    }

    public void stop(String reason) {
        if (state == MatchState.STOPPED) return;
        state = MatchState.STOPPED;

        if (hudTask != null) {
            hudTask.cancel();
            hudTask = null;
        }

        for (Team team : Team.values()) returnFlagHome(team);
        for (UUID carrierId : previousGlowing.keySet().toArray(UUID[]::new)) {
            clearCarrierGlow(carrierId);
        }
        for (UUID carrierId : previousWalkSpeeds.keySet().toArray(UUID[]::new)) {
            clearCarrierSlowdown(carrierId);
        }
        spawnProtectedUntil.clear();
        damageContributors.clear();

        refreshHud();
        Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix()
                + "&eMatch ended: &f" + reason));
    }

    private void tickMatch() {
        if (state != MatchState.RUNNING) return;
        elapsedSeconds++;
        maintainDroppedFlags();
        checkTeamForfeit();
        if (state != MatchState.RUNNING) return;
        applyTeamUpgrades();

        int timeLimit = plugin.getConfig().getInt("match.time-limit-seconds", 300);
        if (timeLimit > 0 && elapsedSeconds >= timeLimit) {
            finishByTime();
            return;
        }
        refreshHud();
    }

    private void finishByTime() {
        int red = score(Team.RED);
        int blue = score(Team.BLUE);

        if (red == blue) {
            announceTopPlayers();
            Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix()
                    + "&eTime is up! The match ends in a draw. &cRed " + red + " &7- &9Blue " + blue));
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (teamOf(player) != null) {
                    player.sendTitle(BlueDartPlugin.color("&e&lDRAW"),
                            BlueDartPlugin.color("&fThe timer ran out."), 5, 50, 10);
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 0.7f);
                }
            }
            stop("time limit reached — draw");
            return;
        }

        finishMatch(red > blue ? Team.RED : Team.BLUE, "time limit reached");
    }

    private void finishMatch(Team winner, String reason) {
        announceTopPlayers();
        Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + winner.color()
                + "&l" + winner.displayName() + " TEAM WINS! &7Final score: &c"
                + score(Team.RED) + " &7- &9" + score(Team.BLUE)));
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (teamOf(player) == null) continue;
            player.sendTitle(BlueDartPlugin.color(winner.color() + "&l" + winner.displayName() + " WINS"),
                    BlueDartPlugin.color("&fFinal score: &c" + score(Team.RED) + " &7- &9" + score(Team.BLUE)),
                    5, 60, 15);
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.0f);
        }
        stop(reason);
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
        matchStats.computeIfAbsent(player.getUniqueId(), ignored -> new PlayerStats()).captures++;
        rewardCoins(player, plugin.getConfig().getInt("economy.capture-reward", 30), "flag capture");
        grantTeamCredits(playerTeam, plugin.getConfig().getInt("economy.team-capture-credits", 15));
        refreshHud();

        Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + playerTeam.color()
                + "&l" + player.getName() + " &fscored! &c" + scores.get(Team.RED)
                + " &7- &9" + scores.get(Team.BLUE)));
        player.sendTitle(BlueDartPlugin.color("&6&lCAPTURE!"),
                BlueDartPlugin.color("&fYour team scored."), 5, 40, 10);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
        Location goal = ownFlag.clone().add(0, 1.0, 0);
        goal.getWorld().spawnParticle(Particle.FIREWORK, goal, 35, 0.8, 0.7, 0.8, 0.08);

        int target = plugin.getConfig().getInt("match.score-to-win", 3);
        if (newScore >= target) finishMatch(playerTeam, "score limit reached");
    }

    private void tryPickupHomeFlag(Player player, Team playerTeam, Location playerLocation) {
        Team enemy = playerTeam.opponent();
        Location enemyFlag = flags.get(enemy);
        double pickupRadius = plugin.getConfig().getDouble("match.flag-pickup-radius", 1.6);

        if (!Boolean.TRUE.equals(flagHome.get(enemy)) || enemyFlag == null
                || !sameWorld(playerLocation, enemyFlag)
                || playerLocation.distanceSquared(enemyFlag) > pickupRadius * pickupRadius) return;

        flagHome.put(enemy, false);
        flagAwaySince.put(enemy, System.currentTimeMillis());
        flagCurseActive.put(enemy, false);
        removeFlagDisplay(enemy);
        flagCarrier.put(enemy, player.getUniqueId());
        applyCarrierGlow(player);
        applyCarrierSlowdown(player);
        refreshHud();

        player.sendTitle(BlueDartPlugin.color(enemy.color() + "&lFLAG TAKEN"),
                BlueDartPlugin.color("&fReturn to your base!"), 5, 35, 10);
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1.0f, 0.8f);
        player.getWorld().spawnParticle(Particle.END_ROD, player.getLocation().add(0, 1, 0),
                12, 0.35, 0.5, 0.35, 0.02);
        Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + playerTeam.color()
                + player.getName() + " &fhas taken the " + enemy.color()
                + enemy.displayName() + " &fflag!"));
    }

    public void handleDeath(Player player) {
        if (state == MatchState.RUNNING && teamOf(player) != null) {
            PlayerStats victimStats = matchStats.computeIfAbsent(player.getUniqueId(), ignored -> new PlayerStats());
            victimStats.deaths++;
            Player killer = player.getKiller();
            Team victimTeam = teamOf(player);
            Team killerTeam = killer == null ? null : teamOf(killer);
            long now = System.currentTimeMillis();
            Map<UUID, Long> contributors = damageContributors.remove(player.getUniqueId());
            if (killer != null && killerTeam != null && victimTeam != killerTeam) {
                matchStats.computeIfAbsent(killer.getUniqueId(), ignored -> new PlayerStats()).kills++;
                rewardCoins(killer, plugin.getConfig().getInt("economy.kill-reward", 10), "kill");
                grantTeamCredits(killerTeam, plugin.getConfig().getInt("economy.team-kill-credits", 5));
                if (contributors != null) {
                    for (Map.Entry<UUID, Long> entry : contributors.entrySet()) {
                        if (entry.getKey().equals(killer.getUniqueId()) || now - entry.getValue() > 10_000L) continue;
                        Player assister = Bukkit.getPlayer(entry.getKey());
                        if (assister == null || teamOf(assister) != killerTeam) continue;
                        matchStats.computeIfAbsent(assister.getUniqueId(), ignored -> new PlayerStats()).assists++;
                        rewardCoins(assister, plugin.getConfig().getInt("economy.assist-reward", 5), "assist");
                        grantTeamCredits(killerTeam, plugin.getConfig().getInt("economy.team-assist-credits", 2));
                    }
                }
            }
        }
        spawnProtectedUntil.remove(player.getUniqueId());
        damageContributors.remove(player.getUniqueId());

        Team carriedFlagTeam = carriedFlagBy(player.getUniqueId());
        EntityDamageEvent lastDamage = player.getLastDamageCause();
        if (carriedFlagTeam != null && lastDamage != null
                && lastDamage.getCause() == EntityDamageEvent.DamageCause.VOID) {
            // Never spawn the objective below the world's playable area.
            returnFlagHome(carriedFlagTeam);
            Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix()
                    + carriedFlagTeam.color() + carriedFlagTeam.displayName()
                    + " &fflag returned safely after its carrier fell into the void."));
        } else {
            dropCarriedFlag(player);
        }
    }

    public void protectDroppedFlag(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Item item)) return;
        Team flagTeam = readFlagTeam(item);
        if (flagTeam != null && isTrackedDroppedFlag(flagTeam, item)) {
            event.setCancelled(true);
        }
    }

    public void handleQuit(Player player) {
        dropCarriedFlag(player);
        teams.remove(player.getUniqueId());
        spawnProtectedUntil.remove(player.getUniqueId());
        damageContributors.remove(player.getUniqueId());
        for (Map<UUID, Long> contributors : damageContributors.values()) {
            contributors.remove(player.getUniqueId());
        }
        restoreHud(player);
        refreshHud();
    }

    public void handleRespawn(org.bukkit.event.player.PlayerRespawnEvent event) {
        if (state != MatchState.RUNNING) return;
        Team team = teamOf(event.getPlayer());
        Location spawn = team == null ? null : spawns.get(team);
        if (spawn != null) {
            event.setRespawnLocation(spawn.clone());
            int protectionSeconds = Math.max(0, plugin.getConfig().getInt("match.spawn-protection-seconds", 4));
            spawnProtectedUntil.put(event.getPlayer().getUniqueId(),
                    System.currentTimeMillis() + protectionSeconds * 1000L);
        }
    }

    public void handleFlagPickup(Entity collector, Item item,
                                 org.bukkit.event.entity.EntityPickupItemEvent event) {
        Team flagTeam = readFlagTeam(item);
        if (flagTeam == null) return;

        event.setCancelled(true);
        if (state != MatchState.RUNNING || !isTrackedDroppedFlag(flagTeam, item)) return;
        if (!(collector instanceof Player player)) return;

        Team playerTeam = teamOf(player);
        if (playerTeam == null || carriedFlagBy(player.getUniqueId()) != null) return;

        removeDroppedFlag(flagTeam);

        if (playerTeam == flagTeam) {
            flagHome.put(flagTeam, true);
            refreshFlagDisplay(flagTeam);
            refreshHud();
            matchStats.computeIfAbsent(player.getUniqueId(), ignored -> new PlayerStats()).flagReturns++;
            rewardCoins(player, plugin.getConfig().getInt("economy.flag-return-reward", 10), "flag return");
            grantTeamCredits(playerTeam, plugin.getConfig().getInt("economy.team-return-credits", 5));
            player.sendTitle(BlueDartPlugin.color("&a&lFLAG RETURNED"),
                    BlueDartPlugin.color("&fYour flag is safe."), 5, 30, 10);
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.9f, 1.4f);
            Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + playerTeam.color()
                    + player.getName() + " &freturned their team's dropped flag!"));
            return;
        }

        flagCarrier.put(flagTeam, player.getUniqueId());
        flagHome.put(flagTeam, false);
        flagAwaySince.putIfAbsent(flagTeam, System.currentTimeMillis());
        applyCarrierGlow(player);
        applyCarrierSlowdown(player);
        refreshHud();
        player.sendTitle(BlueDartPlugin.color(flagTeam.color() + "&lFLAG TAKEN"),
                BlueDartPlugin.color("&fCarry it back to your base!"), 5, 35, 10);
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1.0f, 0.8f);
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
        refreshHud();
        Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix() + flagTeam.color()
                + flagTeam.displayName() + " &fflag returned to base after being left unattended."));
    }

    private void dropCarriedFlag(Player player) {
        Team flagTeam = carriedFlagBy(player.getUniqueId());
        if (flagTeam == null) return;

        flagCarrier.remove(flagTeam);
        clearCarrierGlow(player.getUniqueId());
        clearCarrierSlowdown(player.getUniqueId());

        Location dropLocation = player.getLocation();
        if (dropLocation.getWorld() == null
                || dropLocation.getY() < dropLocation.getWorld().getMinHeight() + 1) {
            returnFlagHome(flagTeam);
            Bukkit.broadcastMessage(BlueDartPlugin.color(plugin.messagePrefix()
                    + flagTeam.color() + flagTeam.displayName()
                    + " &fflag returned safely because its carrier left the playable world."));
            refreshHud();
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
        // A dropped objective must survive fire, lava, explosions and vanilla item aging.
        // Its lifetime is controlled by BlueDart's own recovery timer instead.
        dropped.setInvulnerable(true);
        dropped.setUnlimitedLifetime(true);
        dropped.setPickupDelay(10);
        dropped.setCustomName(BlueDartPlugin.color(flagTeam.color() + "Dropped " + flagTeam.displayName() + " Flag"));
        dropped.setCustomNameVisible(true);
        droppedFlags.put(flagTeam, dropped);
        droppedAt.put(flagTeam, System.currentTimeMillis());

        refreshHud();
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

    private String flagStatus(Team team) {
        if (isFlagHome(team)) return "&aHOME";
        if (flagCarrier.containsKey(team)) return "&eCARRIED";
        Item dropped = droppedFlags.get(team);
        if (dropped != null && dropped.isValid()) return "&6DROPPED";
        return "&cAWAY";
    }

    private void returnFlagHome(Team flagTeam) {
        UUID carrierId = flagCarrier.remove(flagTeam);
        if (carrierId != null) {
            clearCarrierGlow(carrierId);
            clearCarrierSlowdown(carrierId);
        }

        removeDroppedFlag(flagTeam);
        droppedAt.remove(flagTeam);
        flagAwaySince.remove(flagTeam);
        flagCurseActive.put(flagTeam, false);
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
        droppedAt.remove(team);
        if (item != null && item.isValid()) item.remove();
    }

    private void removeStaleWorldArtifacts() {
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (entity.getScoreboardTags().contains(FLAG_DISPLAY_TAG)) {
                    entity.remove();
                    continue;
                }
                if (entity instanceof Item item && readFlagTeam(item) != null) item.remove();
            }
        }
    }

    private int countPlayers(Team team, UUID excludedPlayer) {
        int count = 0;
        for (Map.Entry<UUID, Team> entry : teams.entrySet()) {
            if (entry.getValue() != team) continue;
            if (excludedPlayer != null && entry.getKey().equals(excludedPlayer)) continue;
            if (Bukkit.getPlayer(entry.getKey()) != null) count++;
        }
        return count;
    }

    private void refreshHud() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (teamOf(player) == null) {
                restoreHud(player);
            } else {
                updateHud(player);
            }
        }
    }

    private void updateHud(Player player) {
        UUID playerId = player.getUniqueId();
        if (!plugin.getConfig().getBoolean("match.sidebar-enabled", true)) {
            restoreHud(player);
            return;
        }

        Scoreboard board = gameScoreboards.get(playerId);
        if (board == null) {
            var manager = Bukkit.getScoreboardManager();
            if (manager == null) return;
            originalScoreboards.put(playerId, player.getScoreboard());
            board = manager.getNewScoreboard();
            Objective objective = board.registerNewObjective("bluedart", "dummy",
                    BlueDartPlugin.color("&9&lBLUE&c&lDART"));
            objective.setDisplaySlot(DisplaySlot.SIDEBAR);
            gameScoreboards.put(playerId, board);
            sidebarObjectives.put(playerId, objective);
            sidebarEntries.put(playerId, new HashSet<>());
        }

        if (player.getScoreboard() != board) player.setScoreboard(board);
        Objective objective = sidebarObjectives.get(playerId);
        if (objective == null) return;

        Set<String> previous = sidebarEntries.get(playerId);
        for (String entry : previous) board.resetScores(entry);
        previous.clear();

        Team own = teamOf(player);
        Team enemy = own.opponent();
        List<String> lines = new ArrayList<>();
        lines.add("&8&m----------------");
        lines.add("&9Blue: &f" + score(Team.BLUE) + "  &cRed: &f" + score(Team.RED));
        lines.add("&7 ");
        lines.add("&fYour flag: " + flagStatus(own));
        lines.add("&fEnemy flag: " + flagStatus(enemy));
        lines.add("&6Coins: &f" + coins(player));
        lines.add("&eTeam credits: &f" + teamCredits(own));
        lines.add("&7  ");
        lines.add("&eTime: &f" + (state == MatchState.RUNNING
                ? formatTime(elapsedSeconds) : "&aWAITING"));
        lines.add("&8bluedart");

        int value = lines.size();
        for (String rawLine : lines) {
            String line = BlueDartPlugin.color(rawLine);
            objective.getScore(line).setScore(value--);
            previous.add(line);
        }

        if (state == MatchState.RUNNING) {
            String actionbar = own.color() + own.displayName() + " &8• "
                    + "&fYour flag: " + flagStatus(own) + " &8| &fEnemy flag: " + flagStatus(enemy);
            player.spigot().sendMessage(ChatMessageType.ACTION_BAR,
                    new TextComponent(BlueDartPlugin.color(actionbar)));
        } else {
            player.spigot().sendMessage(ChatMessageType.ACTION_BAR,
                    new TextComponent(BlueDartPlugin.color(own.color() + own.displayName()
                            + " &8• &fWaiting for the match to start")));
        }
    }

    private String formatTime(int seconds) {
        int minutes = seconds / 60;
        int remainder = seconds % 60;
        return String.format("%02d:%02d", minutes, remainder);
    }

    private void restoreHud(Player player) {
        UUID playerId = player.getUniqueId();
        Scoreboard original = originalScoreboards.remove(playerId);
        gameScoreboards.remove(playerId);
        sidebarObjectives.remove(playerId);
        sidebarEntries.remove(playerId);
        if (original != null && player.isOnline()) player.setScoreboard(original);
    }

    private void teleportToSpawn(Player player, Team team) {
        Location spawn = spawns.get(team);
        if (spawn != null) player.teleport(spawn);
    }

    private boolean sameWorld(Location first, Location second) {
        return first.getWorld() != null && second.getWorld() != null
                && first.getWorld().getUID().equals(second.getWorld().getUID());
    }

    public void cleanup() {
        if (hudTask != null) {
            hudTask.cancel();
            hudTask = null;
        }
        for (Team team : Team.values()) {
            removeFlagDisplay(team);
            removeDroppedFlag(team);
        }
        for (UUID playerId : previousGlowing.keySet().toArray(UUID[]::new)) {
            clearCarrierGlow(playerId);
        }
        for (UUID playerId : previousWalkSpeeds.keySet().toArray(UUID[]::new)) {
            clearCarrierSlowdown(playerId);
        }
        for (Player player : Bukkit.getOnlinePlayers()) restoreHud(player);
        saveWallet();
        spawnProtectedUntil.clear();
        damageContributors.clear();
        flagCarrier.clear();
        originalScoreboards.clear();
        gameScoreboards.clear();
        sidebarObjectives.clear();
        sidebarEntries.clear();
    }
}
