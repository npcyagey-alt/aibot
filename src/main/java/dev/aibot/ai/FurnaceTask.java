package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.function.Predicate;

/**
 * Печь: забрать готовое и загрузить сырьё (руда, мясо) + уголь как топливо.
 * Бот не ждёт у печи: плавится само, пока он занимается другими делами.
 */
public class FurnaceTask extends Task {
    private static final Item[] RAW = {Items.RAW_IRON, Items.BEEF, Items.PORKCHOP, Items.MUTTON, Items.CHICKEN, Items.RABBIT};
    private static final Predicate<ItemStack> COAL = Inv.of(Items.COAL, Items.CHARCOAL);
    private Task sub;

    public static int rawIron(BotPlayer b) { return Inv.count(b, Inv.of(Items.RAW_IRON)); }

    public static int rawMeat(BotPlayer b) {
        return Inv.count(b, Inv.of(Items.BEEF, Items.PORKCHOP, Items.MUTTON, Items.CHICKEN, Items.RABBIT));
    }

    public static int coal(BotPlayer b) { return Inv.count(b, COAL); }

    private static Item pickRaw(BotPlayer b) {
        for (Item it : RAW) if (Inv.has(b, Inv.of(it))) return it;
        return null;
    }

    public static BlockPos find(BotPlayer b) {
        ServerLevel l = (ServerLevel) b.level();
        return Scan.findNearest(l, b.position(), 32, 12, p -> l.getBlockEntity(p) instanceof AbstractFurnaceBlockEntity);
    }

    /** Сколько предметов сейчас плавится/ждёт в ближайшей печи. */
    public static int pending(BotPlayer b) {
        BlockPos fp = find(b);
        if (fp == null) return 0;
        ServerLevel l = (ServerLevel) b.level();
        return l.getBlockEntity(fp) instanceof AbstractFurnaceBlockEntity f ? f.getItem(0).getCount() : 0;
    }

    /** Есть ли смысл идти к печи (забрать или загрузить). */
    public static boolean worthwhile(BotPlayer b) {
        boolean canLoad = (rawIron(b) > 0 || rawMeat(b) >= 2) && coal(b) > 0;
        BlockPos fp = find(b);
        if (fp == null) return canLoad && Inv.count(b, Recipes.COBBLE) + Inv.count(b, Inv.of(Items.FURNACE)) * 8 >= 8;
        ServerLevel l = (ServerLevel) b.level();
        if (!(l.getBlockEntity(fp) instanceof AbstractFurnaceBlockEntity f)) return false;
        return !f.getItem(2).isEmpty() || (canLoad && f.getItem(0).isEmpty());
    }

    @Override
    public Status tick(BotPlayer bot) {
        if (sub != null) {
            Status s = sub.tick(bot);
            if (s == Status.RUNNING) return Status.RUNNING;
            sub.stop(bot);
            sub = null;
            if (s == Status.FAILED) return Status.FAILED;
        }
        ServerLevel l = (ServerLevel) bot.level();
        BlockPos fp = find(bot);
        if (fp == null) {
            if (!Inv.has(bot, Inv.of(Items.FURNACE))) sub = new CraftTask(Recipes.FURNACE);
            else sub = new PlaceNearTask(Items.FURNACE);
            return Status.RUNNING;
        }
        if (bot.getEyePosition().distanceTo(Vec3.atCenterOf(fp)) > 4.0) {
            sub = GoToTask.near(fp, 3.5, 500);
            return Status.RUNNING;
        }
        if (!(l.getBlockEntity(fp) instanceof AbstractFurnaceBlockEntity f)) return Status.FAILED;
        bot.releaseMovement();
        bot.lookAt(Vec3.atCenterOf(fp));

        ItemStack out = f.getItem(2);
        if (!out.isEmpty()) {
            Inv.give(bot, out.copy());
            f.setItem(2, ItemStack.EMPTY);
        }
        if (f.getItem(0).isEmpty()) {
            Item raw = pickRaw(bot);
            if (raw != null && coal(bot) > 0) {
                int n = Math.min(Inv.count(bot, Inv.of(raw)), 32);
                Inv.take(bot, Inv.of(raw), n);
                f.setItem(0, new ItemStack(raw, n));
                if (f.getItem(1).isEmpty()) {
                    int c = Math.min(coal(bot), (n + 7) / 8);
                    Inv.take(bot, COAL, c);
                    f.setItem(1, new ItemStack(Items.COAL, c));
                }
            }
        }
        return Status.SUCCESS;
    }

    @Override
    public void stop(BotPlayer bot) {
        if (sub != null) sub.stop(bot);
        bot.releaseMovement();
    }
}
