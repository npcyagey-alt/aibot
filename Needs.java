package dev.aibot.meter;

import dev.aibot.Store;
import dev.aibot.bot.BotPlayer;

/**
 * Усталость и сытость по мотивам Бори.
 * Энергия 0..10, пояса: <1 без сил, <3 устал, <5 притомился, >=5 бодр.
 * Сытость = настоящий голод игрока бота (0..20) пересчитан в 0..10.
 */
public final class Needs {
    public static final double PER_MINUTE = 0.14285714285714285;     // как у Бори: 10 -> 0 примерно за 70 минут
    public static final double SLEEP_PER_TICK = 9.159186664224216E-4; // сон: полная ночь = +10
    /** Пока нет кроватей: отдых стоя восстанавливает 1 единицу в минуту. Уберём, когда перенесём сон. */
    public static final double REST_PER_TICK = 1.0 / 1200.0;

    public double energy = 10.0;
    private boolean resting;
    private int lastLevel = 3;
    private int droppedTo = -1;
    private boolean loaded;
    private long lastSave;

    public int level() {
        return energy < 1.0 ? 0 : energy < 3.0 ? 1 : energy < 5.0 ? 2 : 3;
    }

    /** Без сил: бот бросает дела и отдыхает, пока энергия не поднимется до 5. */
    public boolean exhausted() { return resting; }

    public boolean tired() { return energy < 3.0; }

    public double satiety(BotPlayer b) { return b.getFoodData().getFoodLevel() / 2.0; }

    public void set(double v) {
        energy = Math.max(0.0, Math.min(10.0, v));
        lastLevel = level();
        if (energy >= 5.0) resting = false;
        if (energy <= 1.0) resting = true;
    }

    /** Если пояс усталости упал с прошлого вызова, возвращает новый пояс, иначе -1 (однократно). */
    public int takeDrop() {
        int d = droppedTo;
        droppedTo = -1;
        return d;
    }

    public void tick(BotPlayer b) {
        String name = b.getGameProfile().name();
        if (!loaded) {
            loaded = true;
            try {
                set(Double.parseDouble(Store.get("bot." + name + ".energy", "10")));
            } catch (NumberFormatException e) {
                set(10.0);
            }
        }
        if (energy <= 1.0) resting = true;
        else if (energy >= 5.0) resting = false;

        if (b.isSleeping()) {
            energy = Math.min(10.0, energy + SLEEP_PER_TICK);
        } else if (resting) {
            energy = Math.min(10.0, energy + REST_PER_TICK);
        } else {
            double work = 1.0;
            boolean fighting = b.brain != null && b.brain.status().startsWith("Fight");
            if (b.isMining() || fighting) work = Math.max(work, 2.0);
            if (b.isInWater() && b.getDeltaMovement().lengthSqr() > 1.0E-4) work = Math.max(work, 1.5);
            if (b.isSprinting()) work = Math.max(work, 1.1);
            double sat = satiety(b);
            double hunger = sat < 2.0 ? 2.0 : sat < 5.0 ? 1.2 : 1.0;
            energy = Math.max(0.0, energy - PER_MINUTE * work * hunger / 1200.0);
        }

        int now = level();
        if (now < lastLevel) droppedTo = now;
        lastLevel = now;

        long t = b.level().getServer().getTickCount();
        if (t - lastSave > 1200) {
            lastSave = t;
            Store.put("bot." + name + ".energy", String.format(java.util.Locale.ROOT, "%.3f", energy));
        }
    }
}
