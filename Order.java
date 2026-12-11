package dev.aibot.bot;

/** Приказ игрока боту. AUTO - живёт сам. */
public enum Order {
    AUTO, FOLLOW, STAY, HOME, WOOD;

    public static Order parse(String s) {
        return switch (s.toLowerCase()) {
            case "auto", "сам" -> AUTO;
            case "follow", "иди" -> FOLLOW;
            case "stay", "стой" -> STAY;
            case "home", "домой" -> HOME;
            case "wood", "дерево" -> WOOD;
            default -> null;
        };
    }
}
