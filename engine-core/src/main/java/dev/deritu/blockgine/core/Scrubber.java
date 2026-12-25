package dev.deritu.blockgine.core;

import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Takes out of a text what says who somebody is or where they are: the names that it was told, folders of the computer, addresses, keys and
 * invitations. Whatever may be one of them goes: it is better to lose a word that was harmless.
 */
public final class Scrubber {
    /** The longest text that is looked at, and how much is thrown away at a cut, because half of a name is not found any more. */
    private static final int MOST = 4000, EDGE = 400;
    /** From this many letters on a name is also taken out of the middle of a word. */
    private static final int LONG = 4;
    public static final String SOMEBODY = "<name>", FOLDER = "<folder>", ADDRESS = "<address>", KEY = "<key>", MAIL = "<mail>";

    // Those with many parts do not go back (++) or have a limit: Java would need a deeper stack for each part, and a level may have any text.

    /** The folder of a user, whatever the system, with the name even if it has spaces, and what is inside but for the last part. */
    private static final Pattern HOME = Pattern.compile("(?i)(?:(?<![a-z0-9])[a-z]:(?:[\\\\/]+[^\\\\/:*?\"<>|\\r\\n]+){0,30}?|(?:[\\\\/]+[^\\s\\\\/:*?\"<>|]+){0,30}?)[\\\\/]+(?:users|home|documents and settings)[\\\\/]+[^\\\\/:*?\"'<>|\\r\\n]+(?:[\\\\/]+[^\\\\/:*?\"'<>|\\r\\n]+(?=[\\\\/]))*+");
    /** What is inside of one that was found, because people give their folders any name. */
    private static final Pattern INSIDE = Pattern.compile(FOLDER + "(?:[\\\\/]+[^\\\\/:*?\"'<>|\\r\\n]+(?=[\\\\/]))++");
    private static final Pattern WINDOWS = Pattern.compile("(?i)(?<![a-z0-9])[a-z]:[\\\\/]+(?:[^\\\\/:*?\"<>|\\r\\n]+[\\\\/]+)*+");
    private static final Pattern SHARED = Pattern.compile("\\\\\\\\+[^\\\\/:*?\"<>|\\r\\n]+(?:[\\\\/]+[^\\\\/:*?\"<>|\\r\\n]+)*+[\\\\/]*");
    private static final Pattern UNIX = Pattern.compile("(?<![\\p{L}\\p{N}_.<>)/-])~?/(?:[^\\s/:*?\"<>|]+/)++");
    private static final Pattern EMAIL = Pattern.compile("[^\\s@<>\"']+@[^\\s@<>\"']+\\.[^\\s@<>\"']+");
    private static final String BYTE = "(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)";
    private static final Pattern IPV4 = Pattern.compile("(?<![\\d.])" + BYTE + "(?:\\." + BYTE + "){3}(?![\\d.]*\\d)(?::\\d{1,5})?");
    private static final Pattern IPV6 = Pattern.compile("(?i)\\[?(?<![0-9a-z:])(?=[:0-9a-f]*[0-9a-f])(?=[0-9a-f:]*::|(?:[0-9a-f]{1,4}:){6})(?:[0-9a-f]{0,4}:){2,7}(?:" + BYTE + "(?:\\." + BYTE + "){3}|[0-9a-f]{0,4})(?:%\\w+)?(?![0-9a-z:])]?(?::\\d{1,5})?");
    /** The name of a computer with its port. A place in the source, such as {@code DepthsApp.java:12}, looks the same and stays. */
    private static final Pattern HOST = Pattern.compile("(?i)(?<![\\w.-])(?:(?:[a-z0-9-]+\\.)++(?!java:|json:)[a-z][a-z0-9-]*:\\d{2,5}|[a-z][a-z0-9-]*:\\d{4,5})(?!\\d)");
    private static final Pattern UUID = Pattern.compile("(?i)(?<![0-9a-f])[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}(?![0-9a-f])");
    private static final Pattern LETTERS = Pattern.compile("(?<![A-Za-z0-9])[A-Za-z0-9+=]{20,}(?![A-Za-z0-9])");

    private final Map<Path, String> folders = new LinkedHashMap<>();
    private final Set<String> names = new LinkedHashSet<>(), keys = new LinkedHashSet<>();

    /** What a folder is called instead. Tell the inner ones first. */
    public Scrubber folder(Path folder, String called) {
        if (folder != null && folder.toAbsolutePath().normalize().getNameCount() > 0) folders.putIfAbsent(folder.toAbsolutePath().normalize(), called);
        return this;
    }

    /** Of a player, of the user or of a computer. Null and nothing are fine. */
    public Scrubber name(String name) {
        String clean = name == null ? "" : tidy(name);
        if (!clean.isEmpty()) names.add(clean);
        return this;
    }

    public Scrubber names(Iterable<String> all) {
        for (String name : all) name(name);
        return this;
    }

    /** Something that opens a door, or the address of one. */
    public Scrubber key(String key) {
        if (key != null && key.strip().length() >= 3) keys.add(key.strip());
        return this;
    }

    /** One line and at most {@code most} letters, with nothing of that in it. */
    public String clean(String text, int most) {
        String clean = known(cut(text));
        clean = EMAIL.matcher(clean).replaceAll(MAIL);
        clean = UUID.matcher(clean).replaceAll(KEY);
        clean = LETTERS.matcher(clean).replaceAll(match -> Matcher.quoteReplacement(mixed(match.group()) ? match.group() : KEY));
        clean = IPV6.matcher(clean).replaceAll(ADDRESS);
        clean = HOST.matcher(clean).replaceAll(ADDRESS);
        clean = IPV4.matcher(clean).replaceAll(ADDRESS);
        return shorter(people(clean), most);
    }

    /** For versions and names of parts of a computer, whose numbers may look like an address. Only what is known goes. */
    public String version(String text, int most) {
        return shorter(people(known(cut(text))), most);
    }

    private static String shorter(String text, int most) {
        return text.length() <= most ? text : text.substring(0, most - 1).strip() + "\u2026";
    }

    /** Whether it is a long word of a program, such as UnsupportedOperationException. */
    private static boolean mixed(String word) {
        return word.chars().allMatch(Character::isLetter) && word.chars().anyMatch(Character::isUpperCase) && word.chars().filter(Character::isLowerCase).count() > word.length() / 2;
    }

    private static String cut(String text) {
        String all = String.valueOf(text);
        return tidy(all.length() <= MOST ? all : all.substring(0, MOST - EDGE));
    }

    /** Without what cannot be seen: it could hide a name, or begin another line of the file. */
    private static String tidy(String text) {
        return Normalizer.normalize(text.replaceAll("\\p{Cf}+", ""), Normalizer.Form.NFC).replaceAll("[\\p{Cc}\\p{Zl}\\p{Zp}\\s]+", " ").strip();
    }

    private String known(String text) {
        String clean = text;
        for (String key : keys) clean = Pattern.compile(Pattern.quote(tidy(key)) + "(?::\\d{1,5}(?!\\d))?", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(clean).replaceAll(KEY);
        for (Map.Entry<Path, String> folder : folders.entrySet()) {
            // With either slash, once or twice, as in an address of Java or in a text between quotes.
            List<String> parts = new ArrayList<>();
            for (Path part : folder.getKey()) parts.add(Pattern.quote(tidy(part.toString())).replace(" ", "\\E(?: |%20)\\Q"));
            String root = folder.getKey().getRoot() == null ? "" : folder.getKey().getRoot().toString().replaceAll("[\\\\/]+", "");
            clean = Pattern.compile((root.isEmpty() ? "" : "(?:" + Pattern.quote(root) + ")?") + "[\\\\/]+" + String.join("[\\\\/]+", parts) + "(?![\\p{L}\\p{N}_.-])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                    .matcher(clean).replaceAll(Matcher.quoteReplacement(folder.getValue()));
        }
        clean = INSIDE.matcher(clean).replaceAll(FOLDER);
        clean = SHARED.matcher(clean).replaceAll(FOLDER);
        clean = HOME.matcher(clean).replaceAll(FOLDER);
        clean = WINDOWS.matcher(clean).replaceAll(FOLDER + "/");
        return UNIX.matcher(clean).replaceAll(FOLDER + "/");
    }

    private String people(String text) {
        String clean = text;
        // The longest first, or a part of it would stay behind a shorter one.
        for (String name : names.stream().sorted((a, b) -> b.length() - a.length()).toList()) {
            String found = Pattern.quote(name).replace(" ", "\\E(?: |%20)\\Q");
            if (name.codePointCount(0, name.length()) < LONG) found = "(?<![\\p{L}\\p{N}])" + found + "(?![\\p{L}\\p{N}])";
            // Never inside of what already took the place of something.
            clean = Pattern.compile("(<[a-z]+>)|" + found, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(clean)
                    .replaceAll(match -> match.group(1) != null ? Matcher.quoteReplacement(match.group(1)) : SOMEBODY);
        }
        return clean;
    }
}
