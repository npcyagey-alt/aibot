package dev.aibot.bot;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Список ботов (config/aibot-roster.txt): при запуске сервера они появляются сами,
 * а после смерти возрождаются на месте гибели и забирают свои вещи.
 */
public final class BotManager {
    private BotManager() { }

    private static final Map<String, Vec3> ROSTER = new LinkedHashMap<>();
    private static final List<Pending> PENDING = new ArrayList<>();
    private static int saveTimer;

    private static final class Pending {
        final String name;
        final ServerLevel level;
        final Vec3 pos;
        int ticks = 100;

        Pending(String name, ServerLevel level, Vec3 pos) {
            this.name = name;
            this.level = level;
            this.pos = pos;
        }
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("aibot-roster.txt");
    }

    public static void add(String name, Vec3 pos) {
        ROSTER.put(name, pos);
        save();
    }

    public static void forget(String name) {
        ROSTER.remove(name);
        PENDING.removeIf(p -> p.name.equals(name));
        save();
    }

    public static void onDeath(BotPlayer bot) {
        String name = bot.getGameProfile().name();
        if (!ROSTER.containsKey(name)) return;
        PENDING.add(new Pending(name, (ServerLevel) bot.level(), bot.position()));
    }

    public static void load(MinecraftServer server) {
        ROSTER.clear();
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                String[] t = line.trim().split("\\s+");
                if (t.length < 4) continue;
                ROSTER.put(t[0], new Vec3(Double.parseDouble(t[1]), Double.parseDouble(t[2]), Double.parseDouble(t[3])));
            }
        } catch (IOException | NumberFormatException e) {
            System.err.println("[aibot] cannot read roster: " + e);
        }
        ServerLevel overworld = server.overworld();
        for (Map.Entry<String, Vec3> e : ROSTER.entrySet()) {
            if (server.getPlayerList().getPlayerByName(e.getKey()) == null) {
                // позиция/мир берутся из сохранённых данных игрока; e.getValue() нужен только для нового бота
                BotPlayer.spawn(server, overworld, e.getKey(), e.getValue(), 0, 0, false);
            }
        }
    }

    public static void tick(MinecraftServer server) {
        for (int i = PENDING.size() - 1; i >= 0; i--) {
            Pending p = PENDING.get(i);
            if (--p.ticks > 0) continue;
            PENDING.remove(i);
            if (server.getPlayerList().getPlayerByName(p.name) == null) {
                BotPlayer.spawn(server, p.level, p.name, p.pos, 0, 0, true);
            }
        }
        if (++saveTimer >= 1200) {
            saveTimer = 0;
            for (String name : ROSTER.keySet()) {
                ServerPlayer pl = server.getPlayerList().getPlayerByName(name);
                if (pl != null) ROSTER.put(name, pl.position());
            }
            save();
        }
    }

    private static void save() {
        try {
            List<String> lines = new ArrayList<>();
            for (Map.Entry<String, Vec3> e : ROSTER.entrySet()) {
                Vec3 v = e.getValue();
                lines.add(e.getKey() + " " + v.x + " " + v.y + " " + v.z);
            }
            Files.write(file(), lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("[aibot] cannot save roster: " + e);
        }
    }
}
