package dev.aibot.talk;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Фразы бота (перенесены из мода "Боря", без реплик про кота).
 * Формат файла assets/aibot/lines.txt, секции "=== ключ":
 *   # заголовок
 *   взгляд ...    (служебная строка: общий взгляд)
 *   голос ...     (служебная строка: общий голос)
 *   N. Текст фразы [тег] [тег] {подстановка}
 * Теги: [тебе], [взгляд X], [голос X], [пауза N] и "повадки" - служебные, из текста вырезаются.
 * Все остальные теги - УСЛОВИЯ: фраза подходит, только если все её условия есть в контексте.
 */
public final class Lines {

    public record Phrase(String text, Set<String> conditions, boolean toPlayer, String gaze, String voice, double pause) { }

    private static final Pattern TAG = Pattern.compile("\\[([^\\]]*)\\]");
    private static final Pattern NUMBERED = Pattern.compile("^(\\d+)\\.\\s*(.*)$");
    private static final Pattern PAUSE = Pattern.compile("^пауза\\s+(\\d+(?:[.,]\\d+)?)$");
    private static final Set<String> BEHAVIOUR = Set.of("пятится", "не моргает", "храбрится", "прячется",
            "под кровать", "смотрит на вещи", "вена", "на рельсы", "мурчит", "моргнуть");

    private static final Map<String, List<Phrase>> ALL = new HashMap<>();
    private static final Random RND = new Random();
    private static boolean loaded;

    private Lines() { }

    public static synchronized void load() {
        if (loaded) return;
        loaded = true;
        String key = null;
        List<String> block = new ArrayList<>();
        for (String line : readAll("/assets/aibot/lines.txt")) {
            if (line.startsWith("=== ")) {
                flush(key, block);
                key = line.substring(4).strip();
                block = new ArrayList<>();
            } else {
                block.add(line);
            }
        }
        flush(key, block);
    }

    private static void flush(String key, List<String> block) {
        if (key == null) return;
        List<Phrase> list = parse(block);
        if (!list.isEmpty()) ALL.put(key, list);
    }

    public static Set<String> keys() {
        load();
        return ALL.keySet();
    }

    /** Случайная подходящая фраза или null. Подстановки {вещь}, {где} и т.п. берутся из vars. */
    public static Phrase pick(String key, Set<String> context, Map<String, String> vars) {
        load();
        List<Phrase> list = ALL.get(key);
        if (list == null) return null;
        List<Phrase> ok = new ArrayList<>();
        for (Phrase p : list) {
            if (context.containsAll(p.conditions())) ok.add(p);
        }
        if (ok.isEmpty()) return null;
        // фразы без условий берём реже, если есть фраза под конкретную ситуацию
        List<Phrase> specific = new ArrayList<>();
        for (Phrase p : ok) if (!p.conditions().isEmpty()) specific.add(p);
        List<Phrase> from = (!specific.isEmpty() && RND.nextInt(3) != 0) ? specific : ok;
        Phrase p = from.get(RND.nextInt(from.size()));
        String text = p.text();
        if (vars != null) {
            for (Map.Entry<String, String> e : vars.entrySet()) text = text.replace("{" + e.getKey() + "}", e.getValue());
        }
        return new Phrase(text, p.conditions(), p.toPlayer(), p.gaze(), p.voice(), p.pause());
    }

    private static List<Phrase> parse(List<String> lines) {
        List<Phrase> out = new ArrayList<>();
        String gaze = "обычный", voice = "спокойно";
        for (String raw : lines) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.startsWith("взгляд ")) { gaze = line.substring(7).strip(); continue; }
            if (line.startsWith("голос ")) { voice = line.substring(6).strip(); continue; }
            Matcher m = NUMBERED.matcher(line);
            if (!m.matches()) continue;
            String body = m.group(2);
            Set<String> cond = new LinkedHashSet<>();
            boolean toPlayer = false;
            String g = gaze, v = voice;
            double pause = 0;
            Matcher t = TAG.matcher(body);
            while (t.find()) {
                String tag = t.group(1).strip().toLowerCase();
                Matcher pm = PAUSE.matcher(tag);
                if (pm.matches()) pause += Double.parseDouble(pm.group(1).replace(',', '.'));
                else if (tag.equals("тебе")) toPlayer = true;
                else if (tag.startsWith("взгляд ")) g = tag.substring(7).strip();
                else if (tag.startsWith("голос ")) v = tag.substring(6).strip();
                else if (BEHAVIOUR.contains(tag)) { /* повадка, на текст не влияет */ }
                else if (!tag.isEmpty()) cond.add(tag);
            }
            String text = TAG.matcher(body).replaceAll("").replaceAll("\\s+", " ").strip();
            if (text.isEmpty()) continue;
            out.add(new Phrase(text, cond, toPlayer, g, v, pause));
        }
        return out;
    }

    private static List<String> readAll(String resource) {
        List<String> res = new ArrayList<>();
        try (InputStream in = Lines.class.getResourceAsStream(resource)) {
            if (in == null) return res;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String s;
                while ((s = r.readLine()) != null) res.add(s);
            }
        } catch (Exception ignored) {
            // нет файла - нет фраз
        }
        return res;
    }
}
