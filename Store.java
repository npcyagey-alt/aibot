package dev.aibot;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Маленькое хранилище состояния ботов: config/aibot/state.properties (энергия, "уже знакомились" и т.п.). */
public final class Store {
    private static final Properties P = new Properties();
    private static boolean loaded, dirty;

    private Store() { }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("aibot").resolve("state.properties");
    }

    private static synchronized void ensure() {
        if (loaded) return;
        loaded = true;
        Path f = file();
        if (Files.exists(f)) {
            try (InputStream in = Files.newInputStream(f)) {
                P.load(in);
            } catch (IOException ignored) {
                // начнём с пустого
            }
        }
    }

    public static synchronized String get(String key, String def) {
        ensure();
        return P.getProperty(key, def);
    }

    public static synchronized void put(String key, String value) {
        ensure();
        if (!value.equals(P.getProperty(key))) {
            P.setProperty(key, value);
            dirty = true;
        }
    }

    public static synchronized void flush() {
        if (!dirty) return;
        dirty = false;
        try {
            Path f = file();
            Files.createDirectories(f.getParent());
            try (OutputStream out = Files.newOutputStream(f)) {
                P.store(out, "aibot state");
            }
        } catch (IOException ignored) {
            // не критично
        }
    }
}
