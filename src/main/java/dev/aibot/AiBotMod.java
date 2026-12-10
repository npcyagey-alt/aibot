package dev.aibot;

import dev.aibot.bot.BotCommand;
import dev.aibot.bot.BotManager;
import net.fabricmc.api.ModInitializer;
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
        ServerTickEvents.END_SERVER_TICK.register(BotManager::tick);
    }
}
