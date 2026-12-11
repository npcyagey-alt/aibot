package dev.aibot;

import dev.aibot.bot.BotCommand;
import dev.aibot.bot.BotManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

public class AiBotMod implements ModInitializer {
    public static final String MOD_ID = "aibot";

    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register(
                (dispatcher, registryAccess, environment) -> BotCommand.register(dispatcher));
        ServerLifecycleEvents.SERVER_STARTED.register(BotManager::load);
        // ПКМ по боту пустой рукой открывает меню приказов в чате
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (entity instanceof dev.aibot.bot.BotPlayer bot && player instanceof ServerPlayer sp
                    && !sp.isShiftKeyDown() && sp.getItemInHand(hand).isEmpty()) {
                dev.aibot.bot.Orders.menu(bot, sp);
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });
        ServerTickEvents.END_SERVER_TICK.register(BotManager::tick);
        ServerTickEvents.END_SERVER_TICK.register(s -> { if (s.getTickCount() % 600 == 0) dev.aibot.Store.flush(); });
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> dev.aibot.Store.flush());
    }
}
