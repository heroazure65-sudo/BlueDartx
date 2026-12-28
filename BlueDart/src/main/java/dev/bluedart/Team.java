package dev.bluedart;

import org.bukkit.ChatColor;

public enum Team {
    RED(ChatColor.RED, "Red"),
    BLUE(ChatColor.BLUE, "Blue");

    private final ChatColor color;
    private final String displayName;

    Team(ChatColor color, String displayName) {
        this.color = color;
        this.displayName = displayName;
    }

    public ChatColor color() { return color; }
    public String displayName() { return displayName; }
    public Team opponent() { return this == RED ? BLUE : RED; }

    public static Team fromArgument(String value) {
        if (value == null) return null;
        return switch (value.toLowerCase()) {
            case "red", "r" -> RED;
            case "blue", "b" -> BLUE;
            default -> null;
        };
    }
}
