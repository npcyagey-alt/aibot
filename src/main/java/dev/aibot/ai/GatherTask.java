package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/** Добывать подходящие блоки, пока в инвентаре не станет want предметов. */
public class GatherTask extends Task {
    private final String what;
    private final Predicate<BlockState> block;
    private final Predicate<ItemStack> have;
    private final int want, radius;
    private final boolean exposedOnly;
    private final Set<BlockPos> bad = new HashSet<>();
    private MineTask cur;
    private int fails;

    public GatherTask(String what, Predicate<BlockState> block, Predicate<ItemStack> have, int want,
                      int radius, boolean exposedOnly) {
        this.what = what;
        this.block = block;
        this.have = have;
        this.want = want;
        this.radius = radius;
        this.exposedOnly = exposedOnly;
    }

    @Override
    public String label() { return "Gather(" + what + ")"; }

    @Override
    public Status tick(BotPlayer bot) {
        if (Inv.count(bot, have) >= want) return Status.SUCCESS;
        ServerLevel l = (ServerLevel) bot.level();
        if (cur != null) {
            Status s = cur.tick(bot);
            if (s == Status.RUNNING) return Status.RUNNING;
            if (s == Status.FAILED) {
                bad.add(cur.target());
                if (++fails > 6) return Status.FAILED;
            }
            cur.stop(bot);
            cur = null;
            return Status.RUNNING;
        }
        BlockPos p = Scan.findNearest(l, bot.position(), radius, Math.min(radius, 16), pos -> {
            if (bad.contains(pos)) return false;
            if (!block.test(l.getBlockState(pos))) return false;
            return !exposedOnly || Scan.exposed(l, pos);
        });
        if (p == null) return Status.FAILED;
        cur = new MineTask(p);
        return Status.RUNNING;
    }

    @Override
    public void stop(BotPlayer bot) {
        if (cur != null) cur.stop(bot);
        bot.releaseMovement();
    }
}
