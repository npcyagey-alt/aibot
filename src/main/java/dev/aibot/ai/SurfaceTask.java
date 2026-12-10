package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;
import net.minecraft.server.level.ServerLevel;

/** Выбраться на поверхность: сначала по готовым ходам, если не вышло, прокопать лестницу вверх. */
public class SurfaceTask extends Task {
    private Task sub;
    private boolean dug;

    @Override
    public Status tick(BotPlayer bot) {
        ServerLevel l = (ServerLevel) bot.level();
        if (l.canSeeSky(bot.blockPosition())) return Status.SUCCESS;
        if (sub == null) {
            sub = GoToTask.where(p -> l.canSeeSky(p), null, 1500);
        }
        Status s = sub.tick(bot);
        if (s == Status.RUNNING) return Status.RUNNING;
        sub.stop(bot);
        if (s == Status.SUCCESS) return Status.SUCCESS;
        if (dug) return Status.FAILED;
        dug = true;
        sub = ExpeditionTask.toSurface();
        return Status.RUNNING;
    }

    @Override
    public void stop(BotPlayer bot) {
        if (sub != null) sub.stop(bot);
        bot.releaseMovement();
    }
}
