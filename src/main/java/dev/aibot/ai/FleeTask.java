package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Убегать от опасного моба (прямо, без поиска пути). */
public class FleeTask extends Task {
    private final LivingEntity from;
    private int ticks;

    public FleeTask(LivingEntity from) {
        this.from = from;
    }

    @Override
    public int priority() { return 110; }

    @Override
    public Status tick(BotPlayer bot) {
        if (++ticks > 100 || !from.isAlive() || bot.distanceTo(from) > 20) {
            bot.releaseMovement();
            return Status.SUCCESS;
        }
        Vec3 away = bot.position().subtract(from.position());
        Vec3 t = bot.position().add(away.x, 0, away.z);
        bot.lookAt(new Vec3(t.x, bot.getEyeY(), t.z));
        bot.forward = 1;
        bot.sprint = true;
        bot.jumpHeld = bot.horizontalCollision && bot.onGround();
        return Status.RUNNING;
    }
}
