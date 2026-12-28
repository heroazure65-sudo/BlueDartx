package dev.bluedart;

import org.bukkit.plugin.java.JavaPlugin;

public final class BlueDartPlugin extends JavaPlugin {
    private GameManager gameManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.gameManager = new GameManager(this);
        getServer().getPluginManager().registerEvents(new GameListener(this), this);

        var command = getCommand("bluedart");
        if (command == null) {
            getLogger().severe("Command 'bluedart' is missing from plugin.yml; disabling plugin.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        var executor = new BlueDartCommand(this);
        command.setExecutor(executor);
        command.setTabCompleter(executor);
        getLogger().info("BlueDart enabled. Configure both teams' flags and spawns with /bd.");
    }

    @Override
    public void onDisable() {
        if (gameManager != null) gameManager.cleanup();
    }

    public GameManager games() {
        return gameManager;
    }

    public String messagePrefix() {
        return color(getConfig().getString("messages.prefix", "&8[&9Blue&cDart&8] "));
    }

    public static String color(String input) {
        return org.bukkit.ChatColor.translateAlternateColorCodes('&', input);
    }
}
