package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;

/** Постоять n тиков (например, пока плавится руда). */
public class IdleTask extends Task {
    private int left;

    public IdleTask(int ticks) {
        this.left = ticks;
    }

    @Override
    public Status tick(BotPlayer bot) {
        bot.releaseMovement();
        return --left <= 0 ? Status.SUCCESS : Status.RUNNING;
    }
}
