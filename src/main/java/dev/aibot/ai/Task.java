package dev.aibot.ai;

import dev.aibot.bot.BotPlayer;

/** Одно действие бота (идти, ломать, крафтить...). tick() вызывается каждый игровой тик. */
public abstract class Task {
    public enum Status { RUNNING, SUCCESS, FAILED }

    /** Выше число = важнее; срочные задачи (бой, бегство) прерывают обычные. */
    public int priority() { return 0; }

    public abstract Status tick(BotPlayer bot);

    /** Вызывается, когда задача закончилась или была прервана. */
    public void stop(BotPlayer bot) { bot.releaseMovement(); }

    public String label() { return getClass().getSimpleName().replace("Task", ""); }
}
