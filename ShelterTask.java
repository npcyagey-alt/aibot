package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Ночью: замуровать себя в коробке 1x1x2 из 10 блоков, переждать до утра, выйти. */
public class ShelterTask extends Task {
    public static final Predicate<ItemStack> BLOCKS = Inv.of(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE,
            Items.DIRT, Items.NETHERRACK, Items.ANDESITE, Items.DIORITE, Items.GRANITE)
            .or(Recipes.PLANKS);

    private record Step(BlockPos target, BlockPos against, Direction face) { }

    private enum Phase { BUILD, WAIT, EXIT }

    private Phase phase = Phase.BUILD;
    private final List<Step> steps = new ArrayList<>();
    private int idx, cooldown, retries, ticks;
    private BlockPos origin;
    private Direction exitDir;
    private MineTask exitMine;
    private int exitIdx;

    public boolean sealed() { return phase == Phase.WAIT; }

    @Override
    public Status tick(BotPlayer bot) {
        ServerLevel l = (ServerLevel) bot.level();
        if (++ticks > 8000) return Status.SUCCESS;
        switch (phase) {
            case BUILD -> {
                if (origin == null) {
                    origin = bot.blockPosition();
                    Direction[] dirs = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
                    exitDir = dirs[0];
                    for (Direction d : dirs) steps.add(new Step(origin.relative(d), origin.relative(d).below(), Direction.UP));
                    for (Direction d : dirs) steps.add(new Step(origin.relative(d).above(), origin.relative(d), Direction.UP));
                    BlockPos r1 = origin.relative(exitDir).above(2);
                    steps.add(new Step(r1, origin.relative(exitDir).above(), Direction.UP));
                    steps.add(new Step(origin.above(2), r1, exitDir.getOpposite()));
                }
                bot.releaseMovement();
                if (cooldown-- > 0) return Status.RUNNING;
                if (idx >= steps.size()) {
                    phase = Phase.WAIT;
                    return Status.RUNNING;
                }
                Step s = steps.get(idx);
                BlockState st = l.getBlockState(s.target());
                if (!st.canBeReplaced()) {
                    idx++;
                    return Status.RUNNING;
                }
                if (!Inv.select(bot, BLOCKS)) return Status.FAILED;
                if (bot.placeAgainst(s.against(), s.face())) {
                    idx++;
                    retries = 0;
                } else if (++retries > 4) {
                    return Status.FAILED;
                }
                cooldown = 2;
                return Status.RUNNING;
            }
            case WAIT -> {
                bot.releaseMovement();
                if (!Scan.isNight(l)) {
                    phase = Phase.EXIT;
                }
                return Status.RUNNING;
            }
            default -> {
                BlockPos[] outs = {origin.relative(exitDir), origin.relative(exitDir).above()};
                if (exitMine != null) {
                    Status s = exitMine.tick(bot);
                    if (s == Status.RUNNING) return Status.RUNNING;
                    exitMine = null;
                    exitIdx++;
                }
                if (exitIdx >= outs.length) return Status.SUCCESS;
                if (!l.getBlockState(outs[exitIdx]).isAir()) {
                    exitMine = new MineTask(outs[exitIdx]);
                } else {
                    exitIdx++;
                }
                return Status.RUNNING;
            }
        }
    }

    @Override
    public void stop(BotPlayer bot) {
        if (exitMine != null) exitMine.stop(bot);
        bot.releaseMovement();
    }
}
