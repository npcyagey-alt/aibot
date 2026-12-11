package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import dev.aibot.bot.Order;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/** Идти за игроком, пока приказ FOLLOW не отменён. */
public class FollowTask extends Task {
    private final UUID who;
    private GoToTask nav;
    private int age, idle;

    public FollowTask(UUID who) {
        this.who = who;
    }

    @Override
    public Status tick(BotPlayer bot) {
        if (bot.order != Order.FOLLOW) return Status.SUCCESS;
        ServerPlayer p = bot.level().getServer().getPlayerList().getPlayer(who);
        if (p == null || !p.isAlive() || p.level() != bot.level()) {
            bot.releaseMovement();
            return Status.RUNNING;
        }
        double d = bot.distanceTo(p);
        if (d <= 3.5) {
            nav = null;
            bot.releaseMovement();
            if (++idle % 60 == 0) bot.lookAt(p.getEyePosition());
            return Status.RUNNING;
        }
        if (nav == null || ++age % 40 == 0) nav = GoToTask.near(p.blockPosition(), 3.0, 600);
        Status s = nav.tick(bot);
        if (s != Status.RUNNING) nav = null;
        return Status.RUNNING;
    }
}
