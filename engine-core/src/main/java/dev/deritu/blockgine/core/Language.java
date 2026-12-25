package dev.deritu.blockgine.core;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The words of the interface. The English text is its own key, so whatever has no translation yet still reads well.
 * A translation is a JSON file named after its code, such as {@code es.json}, that maps English to the other language.
 */
public final class Language {
    public static final String ENGLISH = "en", NAME = "@name";
    private static final System.Logger LOG = System.getLogger("Blockgine/Language");
    private static final Pattern HOLE = Pattern.compile("\\{[A-Za-z0-9_.]+}"), NUMBER = Pattern.compile("\\d{1,2}");
    public static final String CODE = "[a-z]{2,3}(_[a-z]{2,4})?";
    public static final int MAX_FILE = 1 << 20;
    /** Letters that a translation of a game may always have more than its text, and four times as many besides. */
    private static final int LONGER = 100;

    private final Map<String, Map<String, String>> all = new TreeMap<>(Map.of(ENGLISH, new HashMap<>(Map.of(NAME, "English"))));
    private volatile String code = ENGLISH;
    private volatile Map<String, String> words = Map.of();
    /** Those of the game on screen, by language, and the ones of the language in use. */
    private Map<String, Map<String, String>> game = Map.of();
    private volatile Map<String, String> gameWords = Map.of();

    private static List<String> holes(String text) {
        List<String> found = new ArrayList<>();
        Matcher matcher = HOLE.matcher(text);
        while (matcher.find()) found.add(matcher.group());
        Collections.sort(found);
        return found;
    }

    /** The words of a translation. Throws {@link IllegalArgumentException} when the file is something else. */
    public static Map<String, String> read(String json) {
        try {
            Map<String, String> read = json.length() > MAX_FILE ? null : new Gson().fromJson(json, new TypeToken<Map<String, String>>() {}.getType());
            if (read != null) return read;
        } catch (JsonParseException e) {
            throw new IllegalArgumentException("Damaged translation", e);
        }
        throw new IllegalArgumentException("Damaged translation");
    }

    /**
     * The words of a game, by language, in place of those of the game before. They only count where the engine has none: a game that
     * came from a stranger cannot change what a button of the engine says, in English neither. A blank one is a text that waits for its translation.
     */
    public void game(Map<String, Map<String, String>> translations) {
        game(sift(translations));
    }

    /** The words of a game that count, by language, for {@link #game(Words)}. */
    public record Words(Map<String, Map<String, String>> kept) {
        public static final Words NONE = new Words(Map.of());
    }

    /** What {@link #game(Map)} keeps. It takes a while with large files, and another thread can do it as long as nobody adds words to the engine. */
    public Words sift(Map<String, Map<String, String>> translations) {
        Map<String, Map<String, String>> kept = new HashMap<>();
        translations.forEach((language, texts) -> {
            Map<String, String> good = new HashMap<>();
            texts.forEach((english, text) -> {
                // What is drawn in each frame is as long as what its author wrote, more or less.
                if (text == null || text.isBlank() || text.length() > LONGER + 4 * english.length() || !holes(english).equals(holes(text))) return;
                if (all.values().stream().noneMatch(words -> words.containsKey(english))) good.put(english, text);
            });
            kept.put(language, good);
        });
        return new Words(kept);
    }

    /** The same with what {@link #sift} gave. */
    public void game(Words words) {
        game = words.kept;
        gameWords = game.getOrDefault(code, Map.of());
    }

    private String own(String english) {
        String text = words.get(english);
        return text != null ? text : gameWords.get(english);
    }

    /** Adds words to a language. The last ones win. Returns the English texts whose translation was left out because it lost a {hole}. */
    public List<String> add(String language, String json) {
        if (!language.matches(CODE)) throw new IllegalArgumentException("Not a language code: " + language);
        Map<String, String> read;
        try {
            read = new Gson().fromJson(json, new TypeToken<Map<String, String>>() {}.getType());
        } catch (JsonParseException e) {
            throw new IllegalArgumentException("Damaged translation " + language, e);
        }
        if (read == null) throw new IllegalArgumentException("Empty translation " + language);
        Map<String, String> target = all.computeIfAbsent(language, key -> new HashMap<>());
        List<String> wrong = new ArrayList<>();
        read.forEach((english, text) -> {
            if (text == null || text.isBlank() || !holes(english).equals(holes(text))) wrong.add(english);
            else target.put(english, text);
        });
        use(code);
        return wrong;
    }

    /** Adds {@code <code>.json} of every code from the program itself. */
    public Language addShipped(Class<?> owner, String folder, Collection<String> codes) {
        for (String language : codes) {
            try (InputStream in = owner.getResourceAsStream(folder + "/" + language + ".json")) {
                if (in == null) throw new IllegalStateException("Missing translation " + folder + "/" + language);
                add(language, new String(in.readAllBytes(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new IllegalStateException("Cannot read the translation " + language, e);
            }
        }
        return this;
    }

    /** Adds every translation that someone left in a folder. A damaged one is reported and skipped. */
    public Language addFolder(Path folder) {
        if (!Files.isDirectory(folder)) return this;
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                try {
                    if (Files.size(file) > MAX_FILE) throw new IllegalArgumentException("Too large");
                    String name = file.getFileName().toString();
                    List<String> wrong = add(name.substring(0, name.length() - 5).toLowerCase(Locale.ROOT), Files.readString(file));
                    if (!wrong.isEmpty()) LOG.log(System.Logger.Level.WARNING, file + ": without a valid translation " + wrong);
                } catch (IOException | IllegalArgumentException e) {
                    LOG.log(System.Logger.Level.WARNING, "Translation skipped: " + file, e);
                }
            }
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Cannot read the translations of " + folder, e);
        }
        return this;
    }

    public List<String> codes() {
        return List.copyOf(all.keySet());
    }

    public String code() {
        return code;
    }

    /** The name of a language in that language. */
    public String name(String language) {
        return all.getOrDefault(language, Map.of()).getOrDefault(NAME, language);
    }

    /** The closest language there is: {@code es_mx} finds {@code es}, and one that nobody wrote is English. */
    public String closest(String wanted) {
        String full = wanted == null ? "" : wanted.toLowerCase(Locale.ROOT).replace('-', '_'), base = full.split("_", 2)[0];
        if (all.containsKey(full)) return full;
        if (all.containsKey(base)) return base;
        return all.keySet().stream().filter(c -> !base.isEmpty() && c.startsWith(base + "_")).findFirst().orElse(ENGLISH);
    }

    public void use(String wanted) {
        code = closest(wanted);
        words = Map.copyOf(all.get(code));
        gameWords = game.getOrDefault(code, Map.of());
    }

    /** The language after this one, for a button. */
    public void next() {
        List<String> codes = codes();
        use(codes.get((codes.indexOf(code) + 1) % codes.size()));
    }

    /** The text in this language. {@code {0}} takes the first value, {@code {1}} the second one. */
    public String tr(String english, Object... values) {
        if (english == null) return "";
        String text = own(english);
        if (text == null) text = english;
        if (values.length == 0) return text;
        return HOLE.matcher(text).replaceAll(match -> {
            String inside = match.group().substring(1, match.group().length() - 1);
            // Many of them are asked for in each frame, and "matches" would make its pattern again each time.
            int i = NUMBER.matcher(inside).matches() ? Integer.parseInt(inside) : -1;
            return Matcher.quoteReplacement(i >= 0 && i < values.length ? String.valueOf(values[i]) : match.group());
        });
    }

    /** A finished sentence, such as the one another computer sent. It also finds those that end in a value. */
    public String sentence(String english) {
        if (english == null) return "";
        if (own(english) != null) return own(english);
        String best = null;
        for (String key : words.keySet()) {
            if (key.length() > 3 && key.endsWith("{0}") && holes(key).size() == 1 && english.startsWith(key.substring(0, key.length() - 3))
                    && (best == null || key.length() > best.length())) best = key;
        }
        return best == null ? english : tr(best, english.substring(best.length() - 3));
    }
}
