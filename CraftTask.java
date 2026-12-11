package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Скрафтить предмет; для 3x3-рецептов сам находит верстак или ставит свой. */
public class CraftTask extends Task {
    private final Recipes.Recipe recipe;
    private Task sub;

    public CraftTask(Recipes.Recipe recipe) {
        this.recipe = recipe;
    }

    @Override
    public String label() { return "Craft(" + recipe.name() + ")"; }

    @Override
    public Status tick(BotPlayer bot) {
        if (sub != null) {
            Status s = sub.tick(bot);
            if (s == Status.RUNNING) return Status.RUNNING;
            sub.stop(bot);
            sub = null;
            if (s == Status.FAILED) return Status.FAILED;
        }
        if (!recipe.table()) return done(bot);

        ServerLevel l = (ServerLevel) bot.level();
        Vec3 eye = bot.getEyePosition();
        BlockPos t = Scan.findNearest(l, bot.position(), 5, 3, p -> l.getBlockState(p).is(Blocks.CRAFTING_TABLE));
        if (t != null && eye.distanceTo(Vec3.atCenterOf(t)) <= 4.2) return done(bot);

        BlockPos far = Scan.findNearest(l, bot.position(), 24, 8, p -> l.getBlockState(p).is(Blocks.CRAFTING_TABLE));
        if (far != null) {
            sub = GoToTask.near(far, 3.5, 400);
            return Status.RUNNING;
        }
        if (!Inv.has(bot, Inv.of(net.minecraft.world.item.Items.CRAFTING_TABLE))) {
            if (!Recipes.craft(bot, Recipes.CRAFTING_TABLE)) return Status.FAILED;
        }
        sub = new PlaceNearTask(net.minecraft.world.item.Items.CRAFTING_TABLE);
        return Status.RUNNING;
    }

    private Status done(BotPlayer bot) {
        bot.releaseMovement();
        boolean ok = Recipes.craft(bot, recipe);
        if (ok) Recipes.equipArmor(bot);
        return ok ? Status.SUCCESS : Status.FAILED;
    }

    @Override
    public void stop(BotPlayer bot) {
        if (sub != null) sub.stop(bot);
        bot.releaseMovement();
    }
}
