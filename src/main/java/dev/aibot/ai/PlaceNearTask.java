package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;

/** Поставить блок (верстак, печь) на землю рядом с ботом. */
public class PlaceNearTask extends Task {
    private final Item item;
    private int tries;

    public PlaceNearTask(Item item) {
        this.item = item;
    }

    @Override
    public Status tick(BotPlayer bot) {
        if (++tries > 6) return Status.FAILED;
        if (!Inv.select(bot, Inv.of(item))) return Status.FAILED;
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
                if (bot.placeAgainst(below, Direction.UP) && !l.getBlockState(t).canBeReplaced()) {
                    return Status.SUCCESS;
                }
            }
        }
        return Status.RUNNING;
    }
}
