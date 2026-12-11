package dev.aibot.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;
import java.util.function.Predicate;

/** A* по "позициям ног": шаг, подъём на 1 блок (прыжок), спуск до 3 блоков, плавание. */
public final class Pathfinder {
    private Pathfinder() { }

    private record Node(BlockPos pos, Node parent, double g, double f) { }

    private record Move(BlockPos pos, double cost) { }

    public static boolean canStand(ServerLevel l, BlockPos p) {
        if (!Scan.passable(l, p) || !Scan.passable(l, p.above())) return false;
        BlockPos below = p.below();
        BlockState bs = l.getBlockState(below);
        if (Scan.danger(bs)) return false;
        if (!bs.getCollisionShape(l, below).isEmpty()) return true;
        return l.getFluidState(p).is(FluidTags.WATER);
    }

    private static void moves(ServerLevel l, BlockPos p, List<Move> out) {
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos t = p.relative(dir);
            if (canStand(l, t)) {
                out.add(new Move(t, l.getFluidState(t).is(FluidTags.WATER) ? 2.5 : 1.0));
            } else {
                BlockPos up = t.above();
                if (Scan.passable(l, p.above(2)) && canStand(l, up)) {
                    out.add(new Move(up, 2.2));
                } else if (Scan.passable(l, t) && Scan.passable(l, t.above())) {
                    for (int k = 1; k <= 3; k++) {
                        BlockPos d = t.below(k);
                        if (canStand(l, d)) {
                            out.add(new Move(d, 1.5 + k));
                            break;
                        }
                        if (!Scan.passable(l, d)) break;
                    }
                }
            }
        }
    }

    private static double h(BlockPos a, BlockPos t) {
        if (t == null) return 0;
        double dx = a.getX() - t.getX(), dy = a.getY() - t.getY(), dz = a.getZ() - t.getZ();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Путь от start до любой клетки, удовлетворяющей goal. Если цель недостижима, возвращает путь к самой близкой клетке к hint. */
    public static List<BlockPos> find(ServerLevel l, BlockPos start, Predicate<BlockPos> goal,
                                      BlockPos hint, int maxNodes) {
        PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble(Node::f));
        Map<BlockPos, Double> g = new HashMap<>();
        Node s = new Node(start, null, 0, h(start, hint));
        open.add(s);
        g.put(start, 0.0);
        Node best = s;
        double bestH = h(start, hint);
        List<Move> mv = new ArrayList<>(8);
        int iter = 0;
        while (!open.isEmpty() && iter++ < maxNodes) {
            Node n = open.poll();
            if (n.g() > g.getOrDefault(n.pos(), Double.MAX_VALUE)) continue;
            if (goal.test(n.pos())) return build(n);
            double hh = h(n.pos(), hint);
            if (hh < bestH) {
                bestH = hh;
                best = n;
            }
            mv.clear();
            moves(l, n.pos(), mv);
            for (Move m : mv) {
                double ng = n.g() + m.cost();
                if (ng < g.getOrDefault(m.pos(), Double.MAX_VALUE)) {
                    g.put(m.pos(), ng);
                    open.add(new Node(m.pos(), n, ng, ng + h(m.pos(), hint)));
                }
            }
        }
        if (hint != null && best != s && bestH < h(start, hint) - 2) return build(best);
        return null;
    }

    private static List<BlockPos> build(Node n) {
        LinkedList<BlockPos> r = new LinkedList<>();
        while (n.parent() != null) {
            r.addFirst(n.pos());
            n = n.parent();
        }
        return r;
    }
}
