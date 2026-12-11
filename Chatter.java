package dev.aibot.talk;

import dev.aibot.Store;
import dev.aibot.ai.FightTask;
import dev.aibot.ai.Inv;
import dev.aibot.ai.Scan;
import dev.aibot.ai.Task;
import dev.aibot.bot.BotPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Сам решает, когда боту заговорить: погода, огонь, вода, голод, усталость, мобы, цветы, руда, бои, мысли вслух. */
public final class Chatter {
    private static final Random RND = new Random();
    private static final int GLOBAL_GAP = 400;     // 20 с между репликами
    private static final int NEAR = 24;

    /** Русские теги-условия для фраз про врагов. */
    private static final Map<String, String> FOE_TAG = Map.of(
            "zombie", "зомби", "husk", "зомби", "drowned", "зомби", "skeleton", "скелет",
            "creeper", "крипер", "spider", "паук", "cave_spider", "паук", "witch", "ведьма", "enderman", "эндермен");

    private final Map<String, Long> lastByKey = new HashMap<>();
    private long nextGlobal;
    private long nextAmbient = 3000;
    private boolean init;
    private boolean wasRain, wasThunder, wasFire, wasWater, wasFighting;
    private long inWaterSince = -1;
    private int lastFood = 20;
    private long askedAt = -1000000;
    private long stareTicks;
    private LivingEntity fightTarget;

    private boolean say(BotPlayer b, String key, Set<String> ctx, long now, int keyGap, boolean urgent) {
        if (!urgent && now < nextGlobal) return false;
        Long last = lastByKey.get(key);
        if (last != null && now - last < keyGap) return false;
        if (!Say.say(b, key, ctx, Map.of())) return false;
        lastByKey.put(key, now);
        nextGlobal = now + GLOBAL_GAP;
        return true;
    }

    private boolean say(BotPlayer b, String key, long now, int keyGap, boolean urgent) {
        return say(b, key, Set.of(), now, keyGap, urgent);
    }

    private ServerPlayer nearPlayer(BotPlayer b, double r) {
        ServerPlayer best = null;
        double bd = r;
        for (ServerPlayer p : b.level().getServer().getPlayerList().getPlayers()) {
            if (p == b || p instanceof BotPlayer || p.level() != b.level()) continue;
            double d = p.distanceTo(b);
            if (d < bd) { bd = d; best = p; }
        }
        return best;
    }

    private static String pathOf(Entity e) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
    }

    private static Set<String> foeTags(Entity e, int count) {
        Set<String> s = new HashSet<>();
        String t = FOE_TAG.get(pathOf(e));
        if (t != null) s.add(t);
        if (count >= 3) s.add("много");
        return s;
    }

    public void tick(BotPlayer b) {
        if (!b.isAlive()) return;
        ServerLevel l = (ServerLevel) b.level();
        long now = l.getServer().getTickCount();
        boolean rain = l.isRaining(), thunder = l.isThundering(), fire = b.isOnFire(), water = b.isInWater();
        int food = b.getFoodData().getFoodLevel();
        if (!init) {
            init = true;
            wasRain = rain; wasThunder = thunder; wasFire = fire; wasWater = water; lastFood = food;
            nextAmbient = now + 3000 + RND.nextInt(3000);
        }
        String name = b.getGameProfile().name();
        ServerPlayer near = nearPlayer(b, NEAR);

        // --- первая встреча: один раз за всё время ---
        if (near != null && Store.get("bot." + name + ".met", "0").equals("0")) {
            if (say(b, "first_meet", now, 0, true)) Store.put("bot." + name + ".met", "1");
        }

        // --- срочное: огонь ---
        if (fire && !wasFire) say(b, "on_fire", now, 600, true);

        // --- усталость ---
        int drop = b.needs.takeDrop();
        if (drop == 0) say(b, "no_strength", now, 1200, true);
        else if (drop == 1 || drop == 2) say(b, "tired", now, 2400, true);

        // --- погода ---
        if (rain && !wasRain) say(b, "rain_start", now, 1200, false);
        if (!rain && wasRain) say(b, "rain_end", now, 1200, false);
        if (thunder && !wasThunder && near != null) say(b, "lightning", now, 2400, false);

        // --- вода ---
        if (water && !wasWater) inWaterSince = now;
        if (water && inWaterSince >= 0 && now - inWaterSince > 40 && RND.nextInt(200) == 0) {
            say(b, "water_in", now, 3600, false);
        }
        if (!water && wasWater) {
            if (inWaterSince >= 0 && now - inWaterSince > 40) say(b, "water_out", now, 1800, false);
            inWaterSince = -1;
        }

        // --- голод: просит еду, потом напоминает, потом благодарит ---
        if (near != null && food <= 10) {
            if (now - askedAt > 4800) {
                if (say(b, askedAt < 0 || now - askedAt > 20000 ? "hunger_ask" : "hunger_remind", now, 0, false)) {
                    askedAt = now;
                }
            }
        }
        if (food - lastFood >= 3 && now - askedAt < 3600) {
            if (say(b, "hunger_thanks", now, 6000, true)) askedAt = -1000000;
        }
        lastFood = food;

        // --- бой: начало и победа ---
        Task cur = b.brain == null ? null : b.brain.current();
        boolean fighting = cur instanceof FightTask;
        if (fighting) {
            FightTask ft = (FightTask) cur;
            if (!wasFighting) say(b, "fight_start", foeTags(ft.target(), 1), now, 600, false);
            fightTarget = ft.target();
        } else if (wasFighting && fightTarget != null && !fightTarget.isAlive()) {
            say(b, "fight_won", foeTags(fightTarget, 1), now, 600, false);
            fightTarget = null;
        }
        wasFighting = fighting;

        // --- заметил врага ---
        if (now % 20 == 0 && !fighting) {
            List<Mob> foes = l.getEntitiesOfClass(Mob.class, b.getBoundingBox().inflate(14),
                    e -> e.isAlive() && e.getType().getCategory() == MobCategory.MONSTER);
            if (!foes.isEmpty()) {
                Mob foe = foes.get(0);
                String key = foe.getType() == EntityTypes.CREEPER ? "foe_creeper" : "foe_seen";
                say(b, key, foeTags(foe, foes.size()), now, 1800, false);
            }
        }

        // --- первые находки: уголь, железо, золото, алмаз и т.д. ---
        if (now % 40 == 20) firstFinds(b, name, now);

        // --- что вокруг: звери и цветы, когда рядом игрок ---
        if (near != null && now % 80 == 40) {
            reactMobs(b, l, name, now);
            reactFlowers(b, l, now);
        }

        // --- на него смотрят ---
        if (near != null && near.distanceTo(b) < 6.0) {
            Vec3 toBot = b.getEyePosition().subtract(near.getEyePosition()).normalize();
            if (near.getLookAngle().dot(toBot) > 0.985) stareTicks++; else stareTicks = 0;
            if (stareTicks > 120 && say(b, "stare", now, 6000, false)) stareTicks = 0;
        } else {
            stareTicks = 0;
        }

        // --- мысли вслух, когда рядом игрок ---
        if (now >= nextAmbient) {
            nextAmbient = now + 6000 + RND.nextInt(6000);
            if (near != null) {
                String key;
                boolean night = Scan.isNight(l);
                if (night && !rain) key = RND.nextBoolean() ? "moon" : "thought";
                else if (!night && !rain) key = RND.nextBoolean() ? "sun" : "thought";
                else key = "thought";
                say(b, key, now, 3000, false);
            }
        }

        wasRain = rain; wasThunder = thunder; wasFire = fire; wasWater = water;
    }

    private void firstFinds(BotPlayer b, String name, long now) {
        check(b, name, now, "mine_first_coal", Items.COAL);
        check(b, name, now, "mine_first_iron", Items.RAW_IRON, Items.IRON_INGOT);
        check(b, name, now, "mine_first_gold", Items.RAW_GOLD, Items.GOLD_INGOT);
        check(b, name, now, "mine_first_diamond", Items.DIAMOND);
        check(b, name, now, "mine_first_emerald", Items.EMERALD);
        check(b, name, now, "mine_first_lapis", Items.LAPIS_LAZULI);
        check(b, name, now, "mine_first_redstone", Items.REDSTONE);
    }

    private void check(BotPlayer b, String name, long now, String key, net.minecraft.world.item.Item... items) {
        String flag = "bot." + name + ".first." + key;
        if (!Store.get(flag, "0").equals("0")) return;
        if (!Inv.has(b, Inv.of(items))) return;
        Store.put(flag, "1");
        say(b, key, Set.of(), now, 0, true);
    }

    private void reactMobs(BotPlayer b, ServerLevel l, String name, long now) {
        List<LivingEntity> list = l.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(8),
                e -> e != b && e.isAlive() && !(e instanceof Player) && e.getType().getCategory() != MobCategory.MONSTER);
        for (LivingEntity e : list) {
            String key = pathOf(e);
            if (!Lines.keys().contains(key)) continue;
            Set<String> ctx = new HashSet<>();
            String seen = "bot." + name + ".seen." + key;
            if (Store.get(seen, "0").equals("0")) { ctx.add("впервые"); Store.put(seen, "1"); } else ctx.add("уже видел");
            if (e.distanceTo(b) < 4.0) ctx.add("близко");
            if (list.size() == 1) ctx.add("нет других");
            if (say(b, key, ctx, now, 36000, false)) return;
        }
    }

    private void reactFlowers(BotPlayer b, ServerLevel l, long now) {
        Set<String> found = new HashSet<>();
        BlockPos o = b.blockPosition();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    String path = BuiltInRegistries.BLOCK.getKey(l.getBlockState(o.offset(dx, dy, dz)).getBlock()).getPath();
                    if (Lines.keys().contains("flower_" + path)) found.add("flower_" + path);
                }
            }
        }
        if (found.isEmpty()) return;
        if (found.size() >= 3) { say(b, "flower_many", now, 36000, false); return; }
        for (String k : found) if (say(b, k, now, 36000, false)) return;
    }
}
