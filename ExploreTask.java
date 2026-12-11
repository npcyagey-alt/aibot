package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Random;

/** Побродить: выбрать случайную точку поблизости на поверхности и дойти (даже частично). */
public class ExploreTask extends Task {
    private static final Random RNG = new Random();
    private final int dist;
    private GoToTask nav;

    public ExploreTask(int dist) {
        this.dist = dist;
    }

    @Override
    public Status tick(BotPlayer bot) {
        ServerLevel l = (ServerLevel) bot.level();
        if (nav == null) {
            BlockPos target = pick(l, bot);
            if (target == null) return Status.FAILED;
            nav = GoToTask.within(target, 2, 1000);
        }
        Status s = nav.tick(bot);
        if (s == Status.RUNNING) return Status.RUNNING;
        return Status.SUCCESS;
    }

    private BlockPos pick(ServerLevel l, BotPlayer bot) {
        BlockPos o = bot.blockPosition();
        for (int i = 0; i < 12; i++) {
            double ang = RNG.nextDouble() * Math.PI * 2;
            double d = dist * (0.5 + RNG.nextDouble() * 0.5);
            int x = o.getX() + (int) (Math.cos(ang) * d);
            int z = o.getZ() + (int) (Math.sin(ang) * d);
            if (!l.hasChunkAt(new BlockPos(x, o.getY(), z))) continue;
            int y = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos p = new BlockPos(x, y, z);
            if (!l.getFluidState(p.below()).isEmpty()) continue;
            return p;
        }
        return null;
    }
}
