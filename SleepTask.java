package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import dev.aibot.bot.Home;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.attribute.BedRule;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Дойти до своей кровати и лечь спать; задача кончается, когда бот проснулся. */
public class SleepTask extends Task {
    private final BlockPos bed;
    private GoToTask nav;
    private int ticks;
    private boolean slept;

    public SleepTask(BlockPos bed) {
        this.bed = bed;
    }

    private Status fail(BotPlayer bot) {
        bot.nextSleepTry = bot.level().getServer().getTickCount() + 1200;
        return Status.FAILED;
    }

    @Override
    public Status tick(BotPlayer bot) {
        ServerLevel l = (ServerLevel) bot.level();
        BlockState st = l.getBlockState(bed);
        if (!(st.getBlock() instanceof AbstractBedBlock block)) {
            Home.clear(bot);   // кровать пропала - дома больше нет
            return Status.FAILED;
        }
        if (bot.isSleeping()) {
            slept = true;
            return Status.RUNNING;
        }
        if (slept) return Status.SUCCESS;
        if (++ticks > 1500) return fail(bot);
        if (bot.position().distanceTo(Vec3.atCenterOf(bed)) > 2.2) {
            if (nav == null) nav = GoToTask.near(bed, 1.8, 900);
            Status s = nav.tick(bot);
            if (s == Status.FAILED) return fail(bot);
            if (s == Status.RUNNING) return Status.RUNNING;
        }
        bot.releaseMovement();
        BedRule rule = l.environmentAttributes().getValue(EnvironmentAttributes.BED_RULE, bed);
        if (!rule.canSleep().test(l)) return fail(bot);
        var r = bot.startSleepInBed(block, st, rule, bed);
        if (r.left().isPresent()) return fail(bot);
        return Status.RUNNING;
    }

    @Override
    public void stop(BotPlayer bot) {
        if (bot.isSleeping()) bot.stopSleeping();
        bot.releaseMovement();
    }
}
