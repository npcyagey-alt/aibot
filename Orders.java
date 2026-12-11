package dev.aibot.bot;

import dev.aibot.talk.Say;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.block.AbstractBedBlock;

import java.util.Map;
import java.util.Set;

/** Приказы боту: выполнение с отказами (как у Бори) и кликабельное меню в чате. */
public final class Orders {
    private Orders() { }

    private static boolean say(BotPlayer b, String key) {
        return Say.say(b, key, Set.of(), Map.of());
    }

    private static boolean hostileNear(BotPlayer b, ServerLevel l) {
        return !l.getEntitiesOfClass(Mob.class, b.getBoundingBox().inflate(10),
                e -> e.isAlive() && e.getType().getCategory() == MobCategory.MONSTER).isEmpty();
    }

    public static void give(BotPlayer b, ServerPlayer from, Order o) {
        ServerLevel l = (ServerLevel) b.level();
        if (o == Order.AUTO || o == Order.STAY) {
            b.order = o;
            b.orderBy = null;
            from.sendSystemMessage(Component.literal("<" + b.getGameProfile().name() + "> "
                    + (o == Order.AUTO ? "Дальше сам." : "Стою тут.")));
            return;
        }
        if (hostileNear(b, l)) { say(b, "foe_refuse"); return; }
        boolean spent = b.needs.energy <= 1.0;
        switch (o) {
            case FOLLOW -> {
                if (spent) { say(b, "refuse_order"); return; }
                b.order = Order.FOLLOW;
                b.orderBy = from.getUUID();
                say(b, "follow_me");
            }
            case HOME -> {
                if (Home.get(b) == null) {
                    from.sendSystemMessage(Component.literal("У бота нет дома. Поставь кровать рядом и введи /aibot sethome "
                            + b.getGameProfile().name()));
                    return;
                }
                b.order = Order.HOME;
                say(b, spent ? "go_home_tired" : "go_home");
            }
            case WOOD -> {
                if (spent) { say(b, "wood_tired_refuse"); return; }
                if (l.isRaining()) { say(b, "wood_rain_refuse"); return; }
                b.order = Order.WOOD;
                b.orderBy = from.getUUID();
                say(b, "wood_start");
            }
            default -> { }
        }
    }

    private static MutableComponent button(String name, String label, String order) {
        return Component.literal("[" + label + "]").withStyle(s ->
                s.withClickEvent(new ClickEvent.RunCommand("/aibot order " + name + " " + order))
                        .applyFormat(ChatFormatting.AQUA));
    }

    public static void menu(BotPlayer b, ServerPlayer to) {
        String n = b.getGameProfile().name();
        to.sendSystemMessage(Component.literal("<" + n + "> Что делаем?"));
        to.sendSystemMessage(button(n, "Иди за мной", "follow").append(Component.literal(" "))
                .append(button(n, "Стой тут", "stay")).append(Component.literal(" "))
                .append(button(n, "Дальше сам", "auto")));
        to.sendSystemMessage(button(n, "Домой", "home").append(Component.literal(" "))
                .append(button(n, "Добудь дерева", "wood")));
    }

    /** Ближайшая кровать рядом с игроком (для /aibot sethome). */
    public static BlockPos findBedNear(ServerPlayer p, int r) {
        ServerLevel l = (ServerLevel) p.level();
        BlockPos o = p.blockPosition();
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    BlockPos t = o.offset(dx, dy, dz);
                    if (l.getBlockState(t).getBlock() instanceof AbstractBedBlock) {
                        double d = t.distSqr(o);
                        if (d < bd) { bd = d; best = t; }
                    }
                }
            }
        }
        return best;
    }
}
