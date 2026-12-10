package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.function.Predicate;

/** Съесть еду из инвентаря. */
public class EatTask extends Task {
    private int ticks;
    private boolean started;

    @Override
    public int priority() { return 90; }

    @Override
    public Status tick(BotPlayer bot) {
        if (++ticks > 120) return Status.FAILED;
        bot.releaseMovement();
        if (!started) {
            if (!bot.canEat(false)) return Status.SUCCESS;
            Predicate<ItemStack> cooked = Inv.of(Items.COOKED_BEEF, Items.COOKED_PORKCHOP, Items.COOKED_MUTTON,
                    Items.COOKED_CHICKEN, Items.COOKED_RABBIT, Items.BREAD, Items.COOKED_COD, Items.COOKED_SALMON);
            if (!Inv.selectFirst(bot, cooked, Inv.FOOD)) return Status.FAILED;
            ItemStack stack = bot.getItemInHand(InteractionHand.MAIN_HAND);
            bot.gameMode.useItem(bot, (ServerLevel) bot.level(), stack, InteractionHand.MAIN_HAND);
            started = true;
            return Status.RUNNING;
        }
        return bot.isUsingItem() ? Status.RUNNING : Status.SUCCESS;
    }
}
