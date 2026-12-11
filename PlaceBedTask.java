package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import dev.aibot.bot.Home;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Поставить кровать из инвентаря рядом и сделать её домом. */
public class PlaceBedTask extends Task {
    private int tries;

    @Override
    public Status tick(BotPlayer bot) {
        if (++tries > 8) return Status.FAILED;
        if (!Inv.select(bot, Inv.tag(ItemTags.BEDS))) return Status.FAILED;
        bot.releaseMovement();
        ServerLevel l = (ServerLevel) bot.level();
        BlockPos feet = bot.blockPosition();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx * dx + dz * dz < 2) continue;
                BlockPos t = feet.offset(dx, 0, dz);
                BlockState st = l.getBlockState(t);
                if (!st.canBeReplaced() || Scan.danger(st)) continue;
                BlockPos below = t.below();
                if (!l.getBlockState(below).isFaceSturdy(l, below, Direction.UP)) continue;
                if (bot.placeAgainst(below, Direction.UP) && l.getBlockState(t).getBlock() instanceof AbstractBedBlock) {
                    Home.set(bot, t);
                    return Status.SUCCESS;
                }
            }
        }
        return Status.RUNNING;
    }
}
