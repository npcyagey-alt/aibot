package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Бой: выбрать оружие, подбежать, бить с учётом перезарядки. От крипера отступает между ударами. */
public class FightTask extends Task {
    private final LivingEntity target;
    private final int prio;
    private int ticks;
    private double lastDist = Double.MAX_VALUE;

    public FightTask(LivingEntity target, int prio) {
        this.target = target;
        this.prio = prio;
    }

    public LivingEntity target() { return target; }

    @Override
    public int priority() { return prio; }

    @Override
    public Status tick(BotPlayer bot) {
        if (!target.isAlive() || target.isRemoved() || target.level() != bot.level()) {
            bot.releaseMovement();
            return Status.SUCCESS;
        }
        if (++ticks > 1200) {
            bot.releaseMovement();
            return Status.FAILED;
        }
        double d = bot.distanceTo(target);
        if (d > 24) {
            bot.releaseMovement();
            return Status.FAILED;
        }
        Inv.selectFirst(bot,
                Inv.of(Items.NETHERITE_SWORD), Inv.of(Items.DIAMOND_SWORD), Inv.of(Items.IRON_SWORD),
                Inv.of(Items.STONE_SWORD), Inv.of(Items.WOODEN_SWORD), Inv.of(Items.IRON_AXE),
                Inv.of(Items.STONE_AXE), Inv.of(Items.WOODEN_AXE));

        Vec3 tp = target.position();
        bot.lookAt(new Vec3(tp.x, tp.y + target.getBbHeight() * 0.6, tp.z));
        boolean creeper = target.getType() == net.minecraft.world.entity.EntityTypes.CREEPER;

        if (d <= 3.0) {
            bot.attackEntity(target);
            if (creeper) {
                bot.forward = -1;
                bot.sprint = false;
            } else {
                bot.forward = d > 1.6 ? 0.6F : 0;
                bot.sprint = false;
            }
            bot.jumpHeld = false;
        } else {
            bot.forward = 1;
            bot.sprint = d > 5;
            bot.jumpHeld = bot.horizontalCollision && bot.onGround();
            if (ticks % 100 == 0) {
                if (d > lastDist - 1.0) {   // не приближаемся: сдаёмся
                    bot.releaseMovement();
                    return Status.FAILED;
                }
                lastDist = d;
            }
        }
        return Status.RUNNING;
    }
}
