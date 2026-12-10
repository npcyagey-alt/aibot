package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Predicate;

/** Работа с инвентарём бота (только основные 36 слотов). */
public final class Inv {
    private Inv() { }

    public static final int MAIN = 36;

    public static final Predicate<ItemStack> FOOD = s -> s.has(DataComponents.FOOD)
            && !s.is(Items.ROTTEN_FLESH) && !s.is(Items.SPIDER_EYE) && !s.is(Items.PUFFERFISH)
            && !s.is(Items.POISONOUS_POTATO) && !s.is(Items.CHICKEN) && !s.is(Items.CHORUS_FRUIT)
            && !s.is(Items.ENCHANTED_GOLDEN_APPLE) && !s.is(Items.GOLDEN_APPLE)
            && !s.is(Items.SUSPICIOUS_STEW) && !s.is(Items.TROPICAL_FISH);

    public static Predicate<ItemStack> of(Item... items) {
        return s -> {
            for (Item i : items) if (s.is(i)) return true;
            return false;
        };
    }

    public static Predicate<ItemStack> tag(TagKey<Item> t) { return s -> s.is(t); }

    public static int count(BotPlayer b, Predicate<ItemStack> p) {
        Inventory inv = b.getInventory();
        int n = 0;
        for (int i = 0; i < MAIN; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && p.test(s)) n += s.getCount();
        }
        return n;
    }

    public static boolean has(BotPlayer b, Predicate<ItemStack> p) { return count(b, p) > 0; }

    /** Забрать ровно n предметов; если не хватает, ничего не трогает. */
    public static boolean take(BotPlayer b, Predicate<ItemStack> p, int n) {
        if (count(b, p) < n) return false;
        Inventory inv = b.getInventory();
        for (int i = 0; i < MAIN && n > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && p.test(s)) {
                int t = Math.min(n, s.getCount());
                s.shrink(t);
                n -= t;
            }
        }
        return n == 0;
    }

    public static void give(BotPlayer b, ItemStack stack) {
        if (!b.getInventory().add(stack) && !stack.isEmpty()) {
            b.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
        }
    }

    /** Положить подходящий предмет в выбранный слот хотбара. */
    public static boolean select(BotPlayer b, Predicate<ItemStack> p) {
        Inventory inv = b.getInventory();
        ItemStack cur = inv.getItem(inv.getSelectedSlot());
        if (!cur.isEmpty() && p.test(cur)) return true;
        for (int i = 0; i < MAIN; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && p.test(s)) {
                moveToSelected(b, i);
                return true;
            }
        }
        return false;
    }

    /** Взять первый найденный предмет по порядку предикатов (лучшие первыми). */
    @SafeVarargs
    public static boolean selectFirst(BotPlayer b, Predicate<ItemStack>... ordered) {
        for (Predicate<ItemStack> p : ordered) {
            if (select(b, p)) return true;
        }
        return false;
    }

    public static void selectBestTool(BotPlayer b, BlockState st) {
        Inventory inv = b.getInventory();
        int best = -1;
        float bestSpeed = 1.0F;
        for (int i = 0; i < MAIN; i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            float sp = s.getDestroySpeed(st);
            if (sp > bestSpeed) {
                bestSpeed = sp;
                best = i;
            }
        }
        if (best >= 0) moveToSelected(b, best);
    }

    private static void moveToSelected(BotPlayer b, int slot) {
        Inventory inv = b.getInventory();
        if (slot < 9) {
            inv.setSelectedSlot(slot);
            return;
        }
        int sel = inv.getSelectedSlot();
        ItemStack a = inv.getItem(sel);
        inv.setItem(sel, inv.getItem(slot));
        inv.setItem(slot, a);
    }
}
