package dev.bluedart;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.List;

public final class BlueDartCommand implements CommandExecutor, TabCompleter {
    private final BlueDartPlugin plugin;

    public BlueDartCommand(BlueDartPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            help(sender);
            return true;
        }

        String sub = args[0].toLowerCase();
        if (List.of("start", "stop", "setflag", "setspawn").contains(sub)
                && !sender.hasPermission("bluedart.admin")) {
            sender.sendMessage(BlueDartPlugin.color(plugin.messagePrefix() + "&cYou don't have permission."));
            return true;
        }

        switch (sub) {
            case "setflag", "setspawn" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("This command can only be used in-game.");
                    return true;
                }
                if (args.length < 2) return usage(sender, "/bd " + sub + " <red|blue>");
                Team team = Team.fromArgument(args[1]);
                if (team == null) return usage(sender, "/bd " + sub + " <red|blue>");
                plugin.games().saveLocation(team, sub.equals("setflag") ? "flags" : "spawns", player.getLocation());
                sender.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                        + "&a" + team.displayName() + " " + sub + " saved."));
            }
            case "join" -> {
                if (!sender.hasPermission("bluedart.play")) {
                    sender.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                            + "&cYou don't have permission to join BlueDart."));
                    return true;
                }
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("This command can only be used in-game.");
                    return true;
                }
                if (args.length < 2) return usage(sender, "/bd join <red|blue|auto>");
                boolean joined;
                if (args[1].equalsIgnoreCase("auto")) {
                    joined = plugin.games().joinAuto(player);
                } else {
                    Team team = Team.fromArgument(args[1]);
                    if (team == null) return usage(sender, "/bd join <red|blue|auto>");
                    joined = plugin.games().join(player, team);
                }
                if (!joined) {
                    String message = plugin.games().state() == GameManager.MatchState.RUNNING
                            ? "The match is already running."
                            : "Could not join. That team may be full or unbalanced.";
                    sender.sendMessage(BlueDartPlugin.color(plugin.messagePrefix() + "&c" + message));
                }
            }
            case "leave" -> {
                if (!(sender instanceof Player player)) return true;
                if (plugin.games().teamOf(player) == null) {
                    sender.sendMessage(BlueDartPlugin.color(plugin.messagePrefix() + "&cYou are not on a team."));
                    return true;
                }
                plugin.games().leave(player);
                sender.sendMessage(BlueDartPlugin.color(plugin.messagePrefix() + "&eYou left your team."));
            }
            case "start" -> {
                if (!plugin.games().start()) {
                    sender.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                            + "&c" + plugin.games().startProblem()));
                }
            }
            case "stop" -> plugin.games().stop("stopped by administrator");
            case "status" -> {
                String status = plugin.games().state() == GameManager.MatchState.RUNNING
                        ? "&aRUNNING &7(" + formatTime(plugin.games().elapsedSeconds()) + ")"
                        : "&eWAITING";
                sender.sendMessage(BlueDartPlugin.color(plugin.messagePrefix() + status
                        + " &8| &cRed " + plugin.games().score(Team.RED)
                        + " &7- &9Blue " + plugin.games().score(Team.BLUE)
                        + " &8| &c" + plugin.games().players(Team.RED)
                        + " &7vs &9" + plugin.games().players(Team.BLUE)));
            }
            case "coins" -> {
                if (!(sender instanceof Player player)) return true;
                sender.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                        + "&fWallet: &6" + plugin.games().coins(player) + " coins."));
            }
            case "stats" -> {
                if (sender instanceof Player player) plugin.games().showStats(player);
            }
            case "shop" -> {
                if (sender instanceof Player player) plugin.games().showShop(player);
            }
            case "buy" -> {
                if (!(sender instanceof Player player)) return true;
                if (args.length < 2) return usage(sender, "/bd buy <speed|shield|gap|pearl|arrows|sword|bow|armor>");
                plugin.games().buyItem(player, args[1]);
            }
            case "upgrade" -> {
                if (!(sender instanceof Player player)) return true;
                if (args.length < 2) return usage(sender, "/bd upgrade <swift|fortify|power|curse>");
                plugin.games().buyTeamUpgrade(player, args[1]);
            }
            default -> help(sender);
        }
        return true;
    }

    private String formatTime(int seconds) {
        return String.format("%02d:%02d", seconds / 60, seconds % 60);
    }

    private boolean usage(CommandSender sender, String usage) {
        sender.sendMessage(BlueDartPlugin.color(plugin.messagePrefix() + "&eUsage: " + usage));
        return true;
    }

    private void help(CommandSender sender) {
        sender.sendMessage(BlueDartPlugin.color("&8&m---------------- &9&lBlue&c&lDart &8&m----------------"));
        sender.sendMessage(BlueDartPlugin.color("&e/bd join <red|blue|auto> &7- Join a balanced team"));
        sender.sendMessage(BlueDartPlugin.color("&e/bd leave &7- Leave your team"));
        sender.sendMessage(BlueDartPlugin.color("&e/bd status &7- View match score and timer"));
        sender.sendMessage(BlueDartPlugin.color("&e/bd coins &7- View your coin balance"));
        sender.sendMessage(BlueDartPlugin.color("&e/bd stats &7- View your match statistics"));
        sender.sendMessage(BlueDartPlugin.color("&e/bd shop &7- Browse match items"));
        sender.sendMessage(BlueDartPlugin.color("&e/bd buy <item> &7- Purchase a match item"));
        sender.sendMessage(BlueDartPlugin.color("&e/bd upgrade <name> &7- Buy a team upgrade"));
        if (sender.hasPermission("bluedart.admin")) {
            sender.sendMessage(BlueDartPlugin.color("&c/bd setspawn <red|blue> &7- Set team spawn"));
            sender.sendMessage(BlueDartPlugin.color("&c/bd setflag <red|blue> &7- Set team flag"));
            sender.sendMessage(BlueDartPlugin.color("&c/bd start &7- Start the match"));
            sender.sendMessage(BlueDartPlugin.color("&c/bd stop &7- Stop the match"));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return List.of("help", "join", "leave", "status", "coins", "stats", "shop",
                            "buy", "upgrade", "setspawn", "setflag", "start", "stop")
                    .stream().filter(value -> value.startsWith(args[0].toLowerCase())).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("buy")) {
            return List.of("speed", "shield", "gap", "pearl", "arrows", "sword", "bow", "armor")
                    .stream().filter(value -> value.startsWith(args[1].toLowerCase())).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("upgrade")) {
            return List.of("swift", "fortify", "power", "curse")
                    .stream().filter(value -> value.startsWith(args[1].toLowerCase())).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("join")) {
            return List.of("red", "blue", "auto")
                    .stream().filter(value -> value.startsWith(args[1].toLowerCase())).toList();
        }
        if (args.length == 2 && List.of("setspawn", "setflag").contains(args[0].toLowerCase())) {
            return List.of("red", "blue")
                    .stream().filter(value -> value.startsWith(args[1].toLowerCase())).toList();
        }
        return List.of();
    }
}
