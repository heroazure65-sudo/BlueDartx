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
                if (args.length < 2) return usage(sender, "/bd join <red|blue>");
                Team team = Team.fromArgument(args[1]);
                if (team == null) return usage(sender, "/bd join <red|blue>");
                if (!plugin.games().join(player, team)) {
                    sender.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                            + "&cYou cannot change teams during a match."));
                }
            }
            case "leave" -> {
                if (!(sender instanceof Player player)) return true;
                plugin.games().leave(player);
                sender.sendMessage(BlueDartPlugin.color(plugin.messagePrefix() + "&eYou left the match."));
            }
            case "start" -> {
                if (!plugin.games().start()) {
                    sender.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                            + "&cSet both team flags and spawns first, or the match is already running."));
                }
            }
            case "stop" -> plugin.games().stop("stopped by administrator");
            case "status" -> sender.sendMessage(BlueDartPlugin.color(plugin.messagePrefix()
                    + (plugin.games().state() == GameManager.MatchState.RUNNING ? "&aRunning" : "&eStopped")
                    + " &7| &cRed " + plugin.games().score(Team.RED)
                    + " &7- &9Blue " + plugin.games().score(Team.BLUE)));
            default -> help(sender);
        }
        return true;
    }

    private boolean usage(CommandSender sender, String usage) {
        sender.sendMessage(BlueDartPlugin.color(plugin.messagePrefix() + "&eUsage: " + usage));
        return true;
    }

    private void help(CommandSender sender) {
        sender.sendMessage(BlueDartPlugin.color("&8&m---------------- &9&lBlue&c&lDart &8&m----------------"));
        sender.sendMessage(BlueDartPlugin.color("&e/bd join <red|blue> &7- Join a team"));
        sender.sendMessage(BlueDartPlugin.color("&e/bd leave &7- Leave your team"));
        sender.sendMessage(BlueDartPlugin.color("&e/bd status &7- View match status"));
        if (sender.hasPermission("bluedart.admin")) {
            sender.sendMessage(BlueDartPlugin.color("&c/bd setspawn <red|blue> &7- Set team spawn"));
            sender.sendMessage(BlueDartPlugin.color("&c/bd setflag <red|blue> &7- Set team flag location"));
            sender.sendMessage(BlueDartPlugin.color("&c/bd start &7- Start match"));
            sender.sendMessage(BlueDartPlugin.color("&c/bd stop &7- Stop match"));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) return List.of("help", "join", "leave", "status", "setspawn", "setflag", "start", "stop")
                .stream().filter(value -> value.startsWith(args[0].toLowerCase())).toList();
        if (args.length == 2 && List.of("join", "setspawn", "setflag").contains(args[0].toLowerCase())) {
            return List.of("red", "blue").stream().filter(value -> value.startsWith(args[1].toLowerCase())).toList();
        }
        return List.of();
    }
}
