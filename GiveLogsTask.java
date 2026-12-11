package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import dev.aibot.bot.Order;
import dev.aibot.talk.Say;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Принести добытые брёвна игроку и бросить рядом (завершает приказ "Добудь дерева"). */
public class GiveLogsTask extends Task {
    private final UUID who;
    private GoToTask nav;

    public GiveLogsTask(UUID who) {
        this.who = who;
    }

    @Override
    public Status tick(BotPlayer bot) {
        ServerPlayer p = who == null ? null : bot.level().getServer().getPlayerList().getPlayer(who);
        if (p == null || !p.isAlive() || p.level() != bot.level()) {
            bot.order = Order.AUTO;
            return Status.SUCCESS;
        }
        if (bot.distanceTo(p) > 3.5) {
            if (nav == null) nav = GoToTask.near(p.blockPosition(), 2.5, 800);
            Status s = nav.tick(bot);
            if (s == Status.FAILED) { bot.order = Order.AUTO; return Status.FAILED; }
            if (s == Status.SUCCESS) nav = null;
            return Status.RUNNING;
        }
        bot.releaseMovement();
        bot.lookAt(p.getEyePosition());
        Inventory inv = bot.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && Recipes.LOG.test(s)) {
                bot.drop(s.copy(), false, net.minecraft.util.Prediction.SERVER_ONLY);
                inv.setItem(i, ItemStack.EMPTY);
            }
        }
        Say.say(bot, "wood_give", Set.of(), Map.of());
        bot.order = Order.AUTO;
        return Status.SUCCESS;
    }
}
