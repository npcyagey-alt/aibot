package dev.aibot.bot;

import dev.aibot.Store;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Дом бота = его кровать (только в обычном мире). Хранится в config/aibot/state.properties. */
public final class Home {
    private Home() { }

    private static String key(BotPlayer b) { return "bot." + b.getGameProfile().name() + ".home"; }

    public static BlockPos get(BotPlayer b) {
        if (b.level().dimension() != Level.OVERWORLD) return null;
        String s = Store.get(key(b), "");
        if (s.isEmpty()) return null;
        String[] p = s.split(",");
        try {
            return new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static void set(BotPlayer b, BlockPos pos) {
        Store.put(key(b), pos.getX() + "," + pos.getY() + "," + pos.getZ());
    }

    public static void clear(BotPlayer b) { Store.put(key(b), ""); }
}
