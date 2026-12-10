package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Сломать блок: подойти, если далеко; если на пути другой блок (земля, листва), сломать сначала его
 * (так бот сам прокапывает тоннели); потом подобрать дроп.
 */
public class MineTask extends Task {
    private final BlockPos target;
    private int ticks;
    private BlockPos current;
    private GoToTask nav;
    private CollectTask collect;

    public MineTask(BlockPos target) {
        this.target = target;
    }

    public BlockPos target() { return target; }

    @Override
    public Status tick(BotPlayer bot) {
        ServerLevel l = (ServerLevel) bot.level();
        if (collect != null) return collect.tick(bot);
        if (++ticks > 700) {
            bot.stopMining();
            bot.releaseMovement();
            return Status.FAILED;
        }
        BlockState ts = l.getBlockState(target);
        if (ts.isAir() || !ts.getFluidState().isEmpty()) {
            bot.stopMining();
            collect = new CollectTask(Vec3.atCenterOf(target), 6, 80);
            return Status.RUNNING;
        }
        Vec3 eye = bot.getEyePosition();
        Vec3 center = Vec3.atCenterOf(target);
        if (eye.distanceTo(center) > 4.2) {
            if (nav == null) nav = GoToTask.near(target, 3.8, 400);
            Status s = nav.tick(bot);
            if (s == Status.FAILED) {
                bot.stopMining();
                return Status.FAILED;
            }
            if (s == Status.SUCCESS) nav = null;
            return Status.RUNNING;
        }
        nav = null;
        bot.releaseMovement();
        BlockHitResult hit = l.clip(new ClipContext(eye, center, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, bot));
        BlockPos blocking = hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : target;
        if (current == null || !current.equals(blocking) || !bot.isMining()) {
            if (!safeToMine(l, bot, blocking)) {
                bot.stopMining();
                return Status.FAILED;
            }
            Inv.selectBestTool(bot, l.getBlockState(blocking));
            bot.startMining(blocking);
            current = blocking;
        }
        return Status.RUNNING;
    }

    /** Не ломаем блок рядом с лавой и блок под ногами над пропастью. */
    private static boolean safeToMine(ServerLevel l, BotPlayer bot, BlockPos pos) {
        if (Scan.lavaNear(l, pos)) return false;
        if (pos.equals(bot.blockPosition().below())) {
            for (int k = 1; k <= 3; k++) {
                BlockPos b = pos.below(k);
                if (Scan.danger(l.getBlockState(b))) return false;
                if (!Scan.passable(l, b)) return true;
            }
            return false;
        }
        return true;
    }

    @Override
    public void stop(BotPlayer bot) {
        bot.stopMining();
        bot.releaseMovement();
    }
}
