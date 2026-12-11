package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import dev.aibot.bot.Home;
import dev.aibot.bot.Order;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Автономный "мозг": без LLM, по приоритетам.
 * Планировщик НЕ хранит состояние: каждый раз смотрит на инвентарь и мир, поэтому после
 * смерти, перезапуска сервера или смены задачи бот сам продолжает с нужного места.
 */
public class Brain {
    public boolean enabled = true;

    private Task current;
    private int failStreak, age;
    private final Map<Integer, Integer> itemTries = new HashMap<>();

    private static final Predicate<ItemStack> ANY_PICK = Inv.of(Items.WOODEN_PICKAXE, Items.STONE_PICKAXE,
            Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE);
    private static final Predicate<ItemStack> STONE_PICK = Inv.of(Items.STONE_PICKAXE, Items.IRON_PICKAXE,
            Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE);
    private static final Predicate<ItemStack> IRON_PICK = Inv.of(Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE,
            Items.NETHERITE_PICKAXE);
    private static final Predicate<ItemStack> DIAMOND_PICK = Inv.of(Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE);
    private static final Predicate<ItemStack> ANY_SWORD = Inv.of(Items.WOODEN_SWORD, Items.STONE_SWORD,
            Items.IRON_SWORD, Items.DIAMOND_SWORD, Items.NETHERITE_SWORD);
    private static final Predicate<ItemStack> STONE_SWORD = Inv.of(Items.STONE_SWORD, Items.IRON_SWORD,
            Items.DIAMOND_SWORD, Items.NETHERITE_SWORD);
    private static final Predicate<ItemStack> IRON_SWORD = Inv.of(Items.IRON_SWORD, Items.DIAMOND_SWORD,
            Items.NETHERITE_SWORD);
    private static final Predicate<ItemStack> DIAMOND_SWORD = Inv.of(Items.DIAMOND_SWORD, Items.NETHERITE_SWORD);

    public Task current() { return current; }

    public String status() {
        return current == null ? "idle" : current.label();
    }

    // =====================================================================
    //  Главный цикл
    // =====================================================================

    public void tick(BotPlayer b) {
        age++;
        ServerLevel l = (ServerLevel) b.level();
        if (age % 100 == 0) Recipes.equipArmor(b);
        boolean spent = b.needs.exhausted();   // без сил: бросает обычные дела и отдыхает
        if (spent && current != null && current.priority() <= 0) {
            current.stop(b);
            current = null;
        }

        if (age % 5 == 0) {
            Task em = emergency(b, l);
            if (em != null && (current == null || em.priority() > current.priority())) {
                swap(b, em);
            }
        }
        if (current != null) {
            Task.Status s = current.tick(b);
            if (s != Task.Status.RUNNING) {
                current.stop(b);
                failStreak = s == Task.Status.FAILED ? failStreak + 1 : 0;
                current = null;
            }
        }
        if (current == null) {
            if (spent) return;
            if (failStreak >= 2) {
                failStreak = 0;
                current = new ExploreTask(40);   // не получается здесь: идём в другое место
            } else {
                current = decide(b, l);
                if (current == null) current = new ExploreTask(30);
            }
        }
    }

    private void swap(BotPlayer b, Task t) {
        if (current != null) current.stop(b);
        current = t;
    }

    // =====================================================================
    //  Срочное: бой, бегство, еда
    // =====================================================================

    private Task emergency(BotPlayer b, ServerLevel l) {
        boolean sealed = current instanceof ShelterTask st && st.sealed();
        Mob h = nearestHostile(b, l, sealed ? 2.5 : 9.0);
        if (h != null) {
            if (b.getHealth() <= 6 || h.getMaxHealth() > 40) {
                return current instanceof FleeTask ? null : new FleeTask(h);
            }
            if (current instanceof FightTask ft && ft.target() == h) return null;
            if (current instanceof FleeTask) return null;
            return new FightTask(h, 100);
        }
        if (b.getFoodData().getFoodLevel() <= 12 && b.canEat(false) && Inv.has(b, Inv.FOOD)
                && !(current instanceof EatTask)) {
            return new EatTask();
        }
        return null;
    }

    private Mob nearestHostile(BotPlayer b, ServerLevel l, double r) {
        return l.getEntitiesOfClass(Mob.class, b.getBoundingBox().inflate(r), m -> {
                    if (!m.isAlive() || m.getType().getCategory() != MobCategory.MONSTER) return false;
                    EntityType<?> t = m.getType();
                    boolean neutral = t == EntityTypes.ENDERMAN || t == EntityTypes.ZOMBIFIED_PIGLIN || t == EntityTypes.PIGLIN;
                    return !neutral || m.getTarget() == b;
                }).stream()
                .min(Comparator.comparingDouble(b::distanceToSqr)).orElse(null);
    }

    private LivingEntity nearestAnimal(BotPlayer b, ServerLevel l, double r) {
        return l.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(r), e -> {
                    EntityType<?> t = e.getType();
                    return e.isAlive() && !e.isBaby() && (t == EntityTypes.COW || t == EntityTypes.PIG
                            || t == EntityTypes.SHEEP || t == EntityTypes.CHICKEN);
                }).stream()
                .min(Comparator.comparingDouble(b::distanceToSqr)).orElse(null);
    }

    // =====================================================================
    //  Обычное решение
    // =====================================================================

    private Task decide(BotPlayer b, ServerLevel l) {
        // 1. подобрать брошенные/выпавшие вещи рядом (в т.ч. свои после смерти)
        ItemEntity item = l.getEntitiesOfClass(ItemEntity.class, b.getBoundingBox().inflate(10), Entity::isAlive)
                .stream().filter(i -> itemTries.getOrDefault(i.getId(), 0) < 2)
                .min(Comparator.comparingDouble(b::distanceToSqr)).orElse(null);
        if (item != null) {
            itemTries.merge(item.getId(), 1, Integer::sum);
            if (itemTries.size() > 500) itemTries.clear();
            return new CollectTask(item.position(), 10, 200);
        }
        // 2. поесть, если проголодался
        if (b.getFoodData().getFoodLevel() <= 14 && b.canEat(false) && Inv.has(b, Inv.FOOD)) return new EatTask();
        // 2b. приказы игрока, дом и сон
        Task ordered = ordered(b, l);
        if (ordered != null) return ordered;
        // 3. ночью на поверхности: убежище
        if (Scan.isNight(l) && l.canSeeSky(b.blockPosition()) && Inv.count(b, ShelterTask.BLOCKS) >= 10) {
            return new ShelterTask();
        }
        // 4. развитие
        return progression(b, l);
    }

    private static final Predicate<ItemStack> BED = Inv.tag(ItemTags.BEDS);

    /** Приказы (идти за мной, стой, домой, дерево), затем кровать: поставить и лечь спать ночью. */
    private Task ordered(BotPlayer b, ServerLevel l) {
        long now = l.getServer().getTickCount();
        switch (b.order) {
            case FOLLOW -> {
                if (b.orderBy != null) return new FollowTask(b.orderBy);
                b.order = Order.AUTO;
            }
            case STAY -> {
                return new IdleTask(40);
            }
            case HOME -> {
                net.minecraft.core.BlockPos h = Home.get(b);
                if (h == null || b.blockPosition().distSqr(h) <= 16) {
                    b.order = Order.AUTO;
                } else {
                    return GoToTask.near(h, 2.5, 1200);
                }
            }
            case WOOD -> {
                if (Inv.count(b, Recipes.LOG) >= 16) return new GiveLogsTask(b.orderBy);
                return gatherLogs(b, l, 16);
            }
            default -> { }
        }
        net.minecraft.core.BlockPos home = Home.get(b);
        if (home == null && Inv.has(b, BED)) return new PlaceBedTask();
        if (home != null && Scan.isNight(l) && now >= b.nextSleepTry) return new SleepTask(home);
        return null;
    }

    private boolean underground(BotPlayer b, ServerLevel l) {
        return !l.canSeeSky(b.blockPosition());
    }

    private Task progression(BotPlayer b, ServerLevel l) {
        // --- дерево и первые инструменты ---
        if (!Inv.has(b, ANY_PICK)) return make(b, l, Recipes.WOODEN_PICKAXE);
        if (!Inv.has(b, ANY_SWORD)) return make(b, l, Recipes.WOODEN_SWORD);
        // --- камень ---
        if (!Inv.has(b, STONE_PICK)) return make(b, l, Recipes.STONE_PICKAXE);
        if (!Inv.has(b, STONE_SWORD)) return make(b, l, Recipes.STONE_SWORD);
        // --- еда ---
        if (Inv.count(b, Inv.FOOD) < 4) {
            Task f = foodTask(b, l);
            if (f != null) return f;
        }
        // --- запас камня (печь, убежище) ---
        if (Inv.count(b, Recipes.COBBLE) < 20) return gatherStone(b, 24);
        // --- печь: забрать готовое/загрузить сырьё ---
        if (FurnaceTask.worthwhile(b)) return new FurnaceTask();
        // --- железо ---
        if (!Inv.has(b, IRON_PICK)) return make(b, l, Recipes.IRON_PICKAXE);
        if (!Inv.has(b, IRON_SWORD)) return make(b, l, Recipes.IRON_SWORD);
        // --- алмазы ---
        if (!Inv.has(b, DIAMOND_PICK)) return make(b, l, Recipes.DIAMOND_PICKAXE);
        if (!Inv.has(b, DIAMOND_SWORD)) return make(b, l, Recipes.DIAMOND_SWORD);
        // --- железная броня ---
        if (b.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty()
                && !Inv.has(b, Inv.of(Items.IRON_CHESTPLATE))) return make(b, l, Recipes.IRON_CHESTPLATE);
        if (b.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.LEGS).isEmpty()
                && !Inv.has(b, Inv.of(Items.IRON_LEGGINGS))) return make(b, l, Recipes.IRON_LEGGINGS);
        if (b.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty()
                && !Inv.has(b, Inv.of(Items.IRON_HELMET))) return make(b, l, Recipes.IRON_HELMET);
        if (b.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET).isEmpty()
                && !Inv.has(b, Inv.of(Items.IRON_BOOTS))) return make(b, l, Recipes.IRON_BOOTS);
        // --- всё есть: жить: запас еды и побродить ---
        if (Inv.count(b, Inv.FOOD) < 10) {
            Task f = foodTask(b, l);
            if (f != null) return f;
        }
        if (underground(b, l)) return new SurfaceTask();
        return null;   // -> Explore
    }

    // =====================================================================
    //  Как получить недостающее для рецепта
    // =====================================================================

    private Task make(BotPlayer b, ServerLevel l, Recipes.Recipe r) {
        if (Recipes.canCraft(b, r)) return new CraftTask(r);
        for (Recipes.Ing i : r.ings()) {
            switch (i.kind()) {
                case PLANKS, STICK -> {
                    int deficit = Recipes.woodDeficit(b, r);
                    if (deficit > 0) {
                        int logsNow = Inv.count(b, Recipes.LOG);
                        return gatherLogs(b, l, logsNow + (deficit + 3) / 4 + 1);
                    }
                }
                case COBBLE -> {
                    if (Inv.count(b, i.p()) < i.n()) return gatherStone(b, Math.max(i.n(), 8));
                }
                case IRON -> {
                    if (Inv.count(b, i.p()) < i.n()) return obtainIron(b, l, i.n());
                }
                case DIAMOND -> {
                    if (Inv.count(b, i.p()) < i.n()) {
                        return ore(b, l, "diamond", s -> s.is(net.minecraft.world.level.block.Blocks.DIAMOND_ORE) || s.is(net.minecraft.world.level.block.Blocks.DEEPSLATE_DIAMOND_ORE),
                                Inv.of(Items.DIAMOND), i.n(), -54);
                    }
                }
            }
        }
        return new CraftTask(r);
    }

    private Task gatherLogs(BotPlayer b, ServerLevel l, int want) {
        if (underground(b, l)) return new SurfaceTask();
        return new GatherTask("logs", s -> s.is(BlockTags.LOGS), Inv.tag(ItemTags.LOGS), want, 24, false);
    }

    private Task gatherStone(BotPlayer b, int want) {
        return new GatherTask("stone", s -> s.is(net.minecraft.world.level.block.Blocks.STONE)
                || s.is(net.minecraft.world.level.block.Blocks.DEEPSLATE),
                Recipes.COBBLE, want, 20, false);
    }

    /** Нужно n слитков железа: считаем слитки + сырое + то, что уже плавится. */
    private Task obtainIron(BotPlayer b, ServerLevel l, int n) {
        int ingots = Inv.count(b, Recipes.IRON);
        int raw = FurnaceTask.rawIron(b);
        int pend = FurnaceTask.pending(b);
        if (raw > 0 && FurnaceTask.coal(b) == 0) {
            return ore(b, l, "coal", s -> s.is(net.minecraft.world.level.block.Blocks.COAL_ORE) || s.is(net.minecraft.world.level.block.Blocks.DEEPSLATE_COAL_ORE), Inv.of(Items.COAL), 6, 45);
        }
        if (raw > 0 && FurnaceTask.worthwhile(b)) return new FurnaceTask();
        if (ingots + raw + pend >= n) {
            if (FurnaceTask.worthwhile(b)) return new FurnaceTask();
            return new IdleTask(100);   // ждём, пока доплавится
        }
        int want = FurnaceTask.rawIron(b) + (n - ingots - raw - pend);
        return ore(b, l, "iron", s -> s.is(BlockTags.IRON_ORES), Inv.of(Items.RAW_IRON), want, 16);
    }

    /** Руда: сначала видимая на поверхности/рядом, иначе подземная вылазка до нужной высоты. */
    private Task ore(BotPlayer b, ServerLevel l, String name, Predicate<BlockState> st,
                     Predicate<ItemStack> have, int want, int targetY) {
        net.minecraft.core.BlockPos p = Scan.findNearest(l, b.position(), 28, 14,
                pos -> st.test(l.getBlockState(pos)) && Scan.exposed(l, pos));
        if (p != null) return new GatherTask(name, st, have, want, 28, true);
        return ExpeditionTask.ore(name, st, have, want, targetY);
    }

    private Task foodTask(BotPlayer b, ServerLevel l) {
        if (FurnaceTask.rawMeat(b) >= 2 && FurnaceTask.coal(b) > 0 && FurnaceTask.worthwhile(b)) return new FurnaceTask();
        if (underground(b, l)) return new SurfaceTask();
        LivingEntity a = nearestAnimal(b, l, 40);
        if (a != null) return new FightTask(a, 0);
        return null;   // животных нет: дальше выберется другое дело (побродить)
    }

}
