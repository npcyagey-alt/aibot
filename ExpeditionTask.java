package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Подземная вылазка: копает лестницу вниз до нужной высоты, потом прямой тоннель 1x2,
 * по пути забирает видимую руду. Режим toSurface() копает лестницу вверх.
 */
public class ExpeditionTask extends Task {
    private final String label;
    private final Predicate<BlockState> ore;
    private final Predicate<ItemStack> have;
    private final int want, targetY;
    private final boolean ascend;
    private Direction dir;
    private final Set<BlockPos> bad = new HashSet<>();
    private final Deque<BlockPos> toMine = new ArrayDeque<>();
    private BlockPos moveTarget, curOre;
    private Task sub;
    private int fails, ticks, tunnelSteps;

    private ExpeditionTask(String label, Predicate<BlockState> ore, Predicate<ItemStack> have,
                           int want, int targetY, boolean ascend) {
        this.label = label;
        this.ore = ore;
        this.have = have;
        this.want = want;
        this.targetY = targetY;
        this.ascend = ascend;
    }

    public static ExpeditionTask ore(String label, Predicate<BlockState> ore, Predicate<ItemStack> have,
                                     int want, int targetY) {
        return new ExpeditionTask(label, ore, have, want, targetY, false);
    }

    public static ExpeditionTask toSurface() {
        return new ExpeditionTask("surface", null, null, 0, 0, true);
    }

    @Override
    public String label() { return "Expedition(" + label + ")"; }

    @Override
    public Status tick(BotPlayer bot) {
        ServerLevel l = (ServerLevel) bot.level();
        if (ascend ? l.canSeeSky(bot.blockPosition()) : Inv.count(bot, have) >= want) {
            bot.releaseMovement();
            return Status.SUCCESS;
        }
        if (++ticks > 9000) return Status.FAILED;
        if (dir == null) dir = bot.getDirection();

        if (sub != null) {
            Status s = sub.tick(bot);
            if (s == Status.RUNNING) return Status.RUNNING;
            sub.stop(bot);
            sub = null;
            if (s == Status.FAILED) {
                if (curOre != null) bad.add(curOre);
                curOre = null;
                toMine.clear();
                moveTarget = null;
                dir = dir.getClockWise();
                if (++fails > 10) return Status.FAILED;
            }
            return Status.RUNNING;
        }

        if (ore != null) {
            BlockPos o = Scan.findNearest(l, bot.position(), 6, 6,
                    p -> !bad.contains(p) && ore.test(l.getBlockState(p)) && Scan.exposed(l, p));
            if (o != null) {
                curOre = o;
                sub = new MineTask(o);
                return Status.RUNNING;
            }
        }

        while (!toMine.isEmpty()) {
            BlockPos p = toMine.poll();
            if (!Scan.passable(l, p)) {
                curOre = null;
                sub = new MineTask(p);
                return Status.RUNNING;
            }
        }
        if (moveTarget != null) {
            sub = GoToTask.exact(moveTarget, 200);
            moveTarget = null;
            return Status.RUNNING;
        }

        BlockPos f = bot.blockPosition();
        BlockPos front = f.relative(dir);
        if (ascend) {
            BlockPos n = front.above();
            toMine.add(f.above(2));
            toMine.add(n);
            toMine.add(n.above());
            moveTarget = n;
        } else if (f.getY() > targetY + 1) {
            BlockPos n = front.below();
            BlockState sup = l.getBlockState(n.below());
            if (Scan.danger(sup) || !sup.getFluidState().isEmpty()) {
                dir = dir.getClockWise();
                if (++fails > 10) return Status.FAILED;
                return Status.RUNNING;
            }
            toMine.add(front.above());
            toMine.add(front);
            toMine.add(n);
            moveTarget = n;
        } else {
            if (++tunnelSteps % 25 == 0) dir = dir.getClockWise();
            toMine.add(front);
            toMine.add(front.above());
            moveTarget = front;
        }
        return Status.RUNNING;
    }

    @Override
    public void stop(BotPlayer bot) {
        if (sub != null) sub.stop(bot);
        bot.releaseMovement();
    }
}
