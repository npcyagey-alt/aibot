package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Крафт без GUI: рецепты зашиты в коде (это надёжнее, чем API рецептов, которое часто меняется).
 * Доски и палки делаются автоматически из брёвен.
 */
public final class Recipes {
    private Recipes() { }

    public enum Kind { PLANKS, STICK, COBBLE, IRON, DIAMOND }

    public record Ing(Kind kind, Predicate<ItemStack> p, int n) { }

    public record Recipe(String name, Item out, int outCount, boolean table, List<Ing> ings) { }

    public static final Predicate<ItemStack> LOG = Inv.tag(ItemTags.LOGS);
    public static final Predicate<ItemStack> PLANKS = Inv.tag(ItemTags.PLANKS);
    public static final Predicate<ItemStack> STICK = Inv.of(Items.STICK);
    public static final Predicate<ItemStack> COBBLE = Inv.of(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.BLACKSTONE);
    public static final Predicate<ItemStack> IRON = Inv.of(Items.IRON_INGOT);
    public static final Predicate<ItemStack> DIAMOND = Inv.of(Items.DIAMOND);

    private static Recipe tool(String n, Item out, Kind k, Predicate<ItemStack> m, int mc, int sticks) {
        List<Ing> l = new ArrayList<>();
        l.add(new Ing(k, m, mc));
        if (sticks > 0) l.add(new Ing(Kind.STICK, STICK, sticks));
        return new Recipe(n, out, 1, true, l);
    }

    public static final Recipe CRAFTING_TABLE = new Recipe("crafting_table", Items.CRAFTING_TABLE, 1, false,
            List.of(new Ing(Kind.PLANKS, PLANKS, 4)));
    public static final Recipe FURNACE = new Recipe("furnace", Items.FURNACE, 1, true,
            List.of(new Ing(Kind.COBBLE, COBBLE, 8)));

    public static final Recipe WOODEN_PICKAXE = tool("wooden_pickaxe", Items.WOODEN_PICKAXE, Kind.PLANKS, PLANKS, 3, 2);
    public static final Recipe WOODEN_SWORD = tool("wooden_sword", Items.WOODEN_SWORD, Kind.PLANKS, PLANKS, 2, 1);
    public static final Recipe STONE_PICKAXE = tool("stone_pickaxe", Items.STONE_PICKAXE, Kind.COBBLE, COBBLE, 3, 2);
    public static final Recipe STONE_SWORD = tool("stone_sword", Items.STONE_SWORD, Kind.COBBLE, COBBLE, 2, 1);
    public static final Recipe STONE_AXE = tool("stone_axe", Items.STONE_AXE, Kind.COBBLE, COBBLE, 3, 2);
    public static final Recipe IRON_PICKAXE = tool("iron_pickaxe", Items.IRON_PICKAXE, Kind.IRON, IRON, 3, 2);
    public static final Recipe IRON_SWORD = tool("iron_sword", Items.IRON_SWORD, Kind.IRON, IRON, 2, 1);
    public static final Recipe DIAMOND_PICKAXE = tool("diamond_pickaxe", Items.DIAMOND_PICKAXE, Kind.DIAMOND, DIAMOND, 3, 2);
    public static final Recipe DIAMOND_SWORD = tool("diamond_sword", Items.DIAMOND_SWORD, Kind.DIAMOND, DIAMOND, 2, 1);
    public static final Recipe IRON_HELMET = tool("iron_helmet", Items.IRON_HELMET, Kind.IRON, IRON, 5, 0);
    public static final Recipe IRON_CHESTPLATE = tool("iron_chestplate", Items.IRON_CHESTPLATE, Kind.IRON, IRON, 8, 0);
    public static final Recipe IRON_LEGGINGS = tool("iron_leggings", Items.IRON_LEGGINGS, Kind.IRON, IRON, 7, 0);
    public static final Recipe IRON_BOOTS = tool("iron_boots", Items.IRON_BOOTS, Kind.IRON, IRON, 4, 0);

    public static int woodEquiv(BotPlayer b) {
        return Inv.count(b, LOG) * 4 + Inv.count(b, PLANKS);
    }

    private static int[] woodNeeds(BotPlayer b, Recipe r) {
        int planks = 0, sticks = 0;
        for (Ing i : r.ings()) {
            if (i.kind() == Kind.PLANKS) planks += i.n();
            else if (i.kind() == Kind.STICK) sticks += i.n();
        }
        int haveSticks = Inv.count(b, STICK);
        int batches = haveSticks >= sticks ? 0 : (sticks - haveSticks + 3) / 4;
        return new int[]{planks + batches * 2, sticks, batches};
    }

    /** Сколько ещё досок (в пересчёте) не хватает для рецепта. */
    public static int woodDeficit(BotPlayer b, Recipe r) {
        return Math.max(0, woodNeeds(b, r)[0] - woodEquiv(b));
    }

    public static boolean canCraft(BotPlayer b, Recipe r) {
        for (Ing i : r.ings()) {
            if (i.kind() == Kind.PLANKS || i.kind() == Kind.STICK) continue;
            if (Inv.count(b, i.p()) < i.n()) return false;
        }
        return woodDeficit(b, r) == 0;
    }

    private static boolean ensurePlanks(BotPlayer b, int n) {
        while (Inv.count(b, PLANKS) < n) {
            if (!Inv.take(b, LOG, 1)) return false;
            Inv.give(b, new ItemStack(Items.OAK_PLANKS, 4));
        }
        return true;
    }

    public static boolean craft(BotPlayer b, Recipe r) {
        if (!canCraft(b, r)) return false;
        int[] need = woodNeeds(b, r);
        int haveSticks = Inv.count(b, STICK);
        while (haveSticks < need[1]) {
            if (!ensurePlanks(b, 2)) return false;
            Inv.take(b, PLANKS, 2);
            Inv.give(b, new ItemStack(Items.STICK, 4));
            haveSticks += 4;
        }
        int planksForItem = 0;
        for (Ing i : r.ings()) if (i.kind() == Kind.PLANKS) planksForItem += i.n();
        if (planksForItem > 0 && !ensurePlanks(b, planksForItem)) return false;
        for (Ing i : r.ings()) {
            if (!Inv.take(b, i.p(), i.n())) return false;
        }
        Inv.give(b, new ItemStack(r.out(), r.outCount()));
        return true;
    }

    /** Надеть лучшую броню из инвентаря в пустые слоты. */
    public static void equipArmor(BotPlayer b) {
        equip(b, EquipmentSlot.HEAD, Items.DIAMOND_HELMET, Items.IRON_HELMET);
        equip(b, EquipmentSlot.CHEST, Items.DIAMOND_CHESTPLATE, Items.IRON_CHESTPLATE);
        equip(b, EquipmentSlot.LEGS, Items.DIAMOND_LEGGINGS, Items.IRON_LEGGINGS);
        equip(b, EquipmentSlot.FEET, Items.DIAMOND_BOOTS, Items.IRON_BOOTS);
    }

    private static void equip(BotPlayer b, EquipmentSlot slot, Item... best) {
        if (!b.getItemBySlot(slot).isEmpty()) return;
        for (Item it : best) {
            if (Inv.take(b, Inv.of(it), 1)) {
                b.setItemSlot(slot, new ItemStack(it));
                return;
            }
        }
    }
}
