package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Predicate;

/** Дойти до цели по пути A*: сам включает W, прыжок, бег и перепланирует, если застрял. */
public class GoToTask extends Task {
    private final Predicate<BlockPos> goal;
    private final BlockPos hint;
    private final int maxTicks;
    private List<BlockPos> path;
    private int idx, ticks, replans, stuck;
    private Vec3 lastPos;

    public GoToTask(Predicate<BlockPos> goal, BlockPos hint, int maxTicks) {
        this.goal = goal;
        this.hint = hint;
        this.maxTicks = maxTicks;
    }

    public static GoToTask exact(BlockPos t, int max) {
        return new GoToTask(p -> p.equals(t), t, max);
    }

    /** Встать в пределах r блоков по горизонтали (и +-1 по высоте) от t. */
    public static GoToTask within(BlockPos t, int r, int max) {
        return new GoToTask(p -> Math.abs(p.getX() - t.getX()) <= r && Math.abs(p.getZ() - t.getZ()) <= r
                && Math.abs(p.getY() - t.getY()) <= 1, t, max);
    }

    /** Встать так, чтобы глаза были не дальше reach от центра блока t. */
    public static GoToTask near(BlockPos t, double reach, int max) {
        Vec3 c = Vec3.atCenterOf(t);
        return new GoToTask(p -> new Vec3(p.getX() + 0.5, p.getY() + 1.62, p.getZ() + 0.5).distanceTo(c) <= reach, t, max);
    }

    public static GoToTask where(Predicate<BlockPos> g, BlockPos hint, int max) {
        return new GoToTask(g, hint, max);
    }

    @Override
    public Status tick(BotPlayer bot) {
        ServerLevel l = (ServerLevel) bot.level();
        BlockPos feet = bot.blockPosition();
        if (goal.test(feet)) {
            bot.releaseMovement();
            return Status.SUCCESS;
        }
        if (++ticks > maxTicks) {
            bot.releaseMovement();
            return Status.FAILED;
        }
        if (path == null) {
            if (replans++ > 8) {
                bot.releaseMovement();
                return Status.FAILED;
            }
            path = Pathfinder.find(l, feet, goal, hint, 5000);
            idx = 0;
            if (path == null || path.isEmpty()) {
                bot.releaseMovement();
                return Status.FAILED;
            }
        }
        Vec3 p = bot.position();
        // прошли точки пути
        while (idx < path.size()) {
            Vec3 c = Vec3.atBottomCenterOf(path.get(idx));
            double dx = c.x - p.x, dz = c.z - p.z;
            if (dx * dx + dz * dz < 0.2 && Math.abs(c.y - p.y) < 1.1) idx++;
            else break;
        }
        if (idx >= path.size()) {
            path = null;   // дошли до конца: проверим цель на следующем тике / перепланируем
            return Status.RUNNING;
        }
        BlockPos wp = path.get(idx);
        Vec3 c = Vec3.atBottomCenterOf(wp);
        double dx = c.x - p.x, dz = c.z - p.z;
        double horiz = dx * dx + dz * dz;
        if (horiz > 16.0) {   // сильно сбились с пути
            path = null;
            return Status.RUNNING;
        }
        bot.lookAt(new Vec3(c.x, bot.getEyeY(), c.z));
        bot.forward = 1;
        bot.strafe = 0;
        bot.sprint = horiz > 2.5 && !bot.isInWater();
        bot.jumpHeld = bot.isInWater() || (wp.getY() > feet.getY() && bot.onGround() && horiz < 2.25);

        // детектор застревания
        if (ticks % 20 == 0) {
            if (lastPos != null && p.distanceToSqr(lastPos) < 0.04) {
                if (++stuck >= 2) {
                    path = null;
                    stuck = 0;
                }
            } else {
                stuck = 0;
            }
            lastPos = p;
        }
        return Status.RUNNING;
    }
}
