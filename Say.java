package dev.aibot.talk;

import dev.aibot.bot.BotPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.Set;

/** Бот говорит фразу из Lines в общий чат. */
public final class Say {

    private Say() { }

    /** @return true, если фраза нашлась и отправлена */
    public static boolean say(BotPlayer bot, String key, Set<String> context, Map<String, String> vars) {
        Lines.Phrase p = Lines.pick(key, context, vars);
        if (p == null) return false;
        Component msg = Component.literal("<" + bot.getGameProfile().name() + "> " + p.text());
        for (ServerPlayer pl : bot.level().getServer().getPlayerList().getPlayers()) {
            pl.sendSystemMessage(msg);
        }
        return true;
    }
}
