package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

/** Подобрать выпавшие предметы рядом с точкой (игрок подбирает, просто подойдя). */
public class CollectTask extends Task {
    private final Vec3 center;
    private final double radius;
    private final int maxTicks;
    private int ticks;
    private GoToTask nav;
    private int navAge;

    public CollectTask(Vec3 center, double radius, int maxTicks) {
        this.center = center;
        this.radius = radius;
        this.maxTicks = maxTicks;
    }

    @Override
    public Status tick(BotPlayer bot) {
        if (++ticks > maxTicks) {
            bot.releaseMovement();
            return Status.SUCCESS;
        }
        ServerLevel l = (ServerLevel) bot.level();
        List<ItemEntity> items = l.getEntitiesOfClass(ItemEntity.class,
                new AABB(center, center).inflate(radius), e -> e.isAlive());
        if (items.isEmpty()) {
            bot.releaseMovement();
            return Status.SUCCESS;
        }
        ItemEntity it = items.stream().min(Comparator.comparingDouble(bot::distanceToSqr)).get();
        if (bot.distanceToSqr(it) < 0.8) {
            bot.releaseMovement();
            return Status.RUNNING;
        }
        if (nav == null || navAge++ > 15) {
            nav = GoToTask.within(it.blockPosition(), 0, 120);
            navAge = 0;
        }
        Status s = nav.tick(bot);
        if (s != Status.RUNNING) nav = null;
        return Status.RUNNING;
    }
}
