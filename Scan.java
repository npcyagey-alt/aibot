package dev.aibot.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.function.Predicate;

/** Поиск блоков и проверки безопасности. Всё работает только по уже загруженным чанкам. */
public final class Scan {
    private Scan() { }

    public static boolean danger(BlockState s) {
        return s.getFluidState().is(FluidTags.LAVA) || s.is(BlockTags.FIRE) || s.is(Blocks.CACTUS)
                || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.COBWEB)
                || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.CAMPFIRE)
                || s.is(Blocks.SOUL_CAMPFIRE);
    }

    /** Можно ли пройти сквозь блок (нет коллизии и не опасный). */
    public static boolean passable(ServerLevel l, BlockPos p) {
        if (!l.hasChunkAt(p)) return false;
        BlockState s = l.getBlockState(p);
        return s.getCollisionShape(l, p).isEmpty() && !danger(s);
    }

    /** Хотя бы одна из 6 сторон блока открыта (руду видно). */
    public static boolean exposed(ServerLevel l, BlockPos p) {
        for (Direction d : Direction.values()) {
            BlockPos n = p.relative(d);
            if (l.hasChunkAt(n) && l.getBlockState(n).getCollisionShape(l, n).isEmpty()) return true;
        }
        return false;
    }

    public static boolean lavaNear(ServerLevel l, BlockPos p) {
        for (Direction d : Direction.values()) {
            if (l.getFluidState(p.relative(d)).is(FluidTags.LAVA)) return true;
        }
        return false;
    }

    public static BlockPos findNearest(ServerLevel l, Vec3 from, int rh, int rv, Predicate<BlockPos> ok) {
        BlockPos c = BlockPos.containing(from);
        double best = Double.MAX_VALUE;
        BlockPos bestPos = null;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -rh; dx <= rh; dx++) {
            for (int dz = -rh; dz <= rh; dz++) {
                for (int dy = -rv; dy <= rv; dy++) {
                    double d = dx * dx + dy * dy + dz * dz;
                    if (d >= best) continue;
                    m.set(c.getX() + dx, c.getY() + dy, c.getZ() + dz);
                    if (!l.hasChunkAt(m)) continue;
                    if (ok.test(m)) {
                        best = d;
                        bestPos = m.immutable();
                    }
                }
            }
        }
        return bestPos;
    }

    /**
     * Ночь ли сейчас. ВАЖНО: в 26.x система времени менялась. Если эта строка не компилируется
     * или всегда даёт неверный результат, править нужно только здесь.
     */
    public static boolean isNight(ServerLevel l) {
        long t = Math.floorMod(dayTicks(l), 24000L);
        return t >= 13000L && t < 23000L;
    }

    /** В 26.x время суток живёт в мировых часах (clockManager). Метод читаем через рефлексию, запасной вариант - gameTime. */
    private static long dayTicks(ServerLevel l) {
        try {
            Object cm = l.clockManager();
            Object clock = l.registryAccess().getOrThrow(net.minecraft.world.clock.WorldClocks.OVERWORLD);
            for (java.lang.reflect.Method m : cm.getClass().getMethods()) {
                if (m.getName().equals("getTotalTicks") && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].isInstance(clock)) {
                    Object r = m.invoke(cm, clock);
                    if (r instanceof Number n) return n.longValue();
                }
            }
        } catch (Throwable ignored) {
            // падаем на запасной вариант ниже
        }
        return l.getGameTime();
    }
}
