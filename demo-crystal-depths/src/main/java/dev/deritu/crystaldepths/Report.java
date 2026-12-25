package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.FrameTimes;
import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.core.Scrubber;
import dev.deritu.blockgine.core.Troubles;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * What somebody who tries the engine can send to whoever makes it: one file of text that says with what and how it went, and never who it was.
 * It is only written in {@code blockgine/reports}. Every value goes through the {@link Scrubber}, because names of levels and what went wrong come
 * from anywhere. It is always in English, for whoever gets it.
 */
final class Report {
    static final String FOLDER = "reports";
    private static final int VALUE = 300, MOST = 40_000;
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm-ss", Locale.ROOT), TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT).withZone(ZoneOffset.UTC);

    private final Scrubber scrubber;
    /** What {@link #text} joins. Looking for names takes a while, so another thread does it. */
    private final List<Supplier<String>> parts = new ArrayList<>();

    Report(Scrubber scrubber) {
        this.scrubber = scrubber;
        write("""
                Report of Blockgine
                ==================
                Saved by whoever plays, with the button of the options. Nothing was sent: read it, and give it to whoever asked for it.
                It has no names of players, of the user or of the computer, and no folders of the user, addresses, invitations, keys or chat.
                It has the names of the plugins, of the game and the level that were played, and of what failed in them.
                What was taken out for that is between < and >.
                """);
        line("Written", TIME.format(java.time.Instant.now()) + " UTC");
    }

    Report title(String title) {
        return write("\n" + title + "\n" + "-".repeat(title.length()) + "\n");
    }

    /** Any text, from anybody. */
    Report say(String name, String value) {
        parts.add(() -> name + ": " + scrubber.clean(value, VALUE) + "\n");
        return this;
    }

    /** Of a version, a card or a driver, whose numbers may look like an address. */
    Report version(String name, String value) {
        parts.add(() -> scrubber.version(name, 40) + ": " + scrubber.version(value, 10 * VALUE) + "\n");
        return this;
    }

    /** What this class or the engine wrote, such as a number. */
    Report line(String name, Object value) {
        return write(name + ": " + value + "\n");
    }

    private Report write(String made) {
        parts.add(() -> made);
        return this;
    }

    void match(MatchNotes match) {
        title("The last match");
        if (match == null) {
            write("None since the engine was opened.\n");
            return;
        }
        say("Played", match.what);
        line("As", switch (match.role) {
            case ALONE -> "one player";
            case HOST -> "the host of a co-op match";
            case GUEST -> "a guest of a co-op match";
        });
        say("It ended", match.end == null ? "not yet" : match.end);
        FrameTimes times = match.times;
        if (times.count() == 0) line("Frames", "none was seen");
        else {
            line("Frames", times.count() + " in " + number(times.seconds()) + " seconds, " + number(times.count() / times.seconds()) + " each second, " + 100L * match.traced / times.count() + "% with ray tracing");
            line("Milliseconds of a frame", "average " + number(1000 * times.seconds() / times.count()) + ", half of them under " + number(times.under(0.5)) + ", 99 of 100 under " + number(times.under(0.99)) + ", 999 of 1000 under "
                    + number(times.under(0.999)) + ", the longest " + number(times.worst()) + (times.worst() >= 250 ? " or more" : ""));
            line("Slow frames", times.over(34) + " of 34 ms or more, " + times.over(100) + " of 100 or more, " + times.over(250) + " of 250 or more");
        }
        if (match.role == MatchNotes.Role.ALONE) return;
        line("Players", "at most " + match.players);
        line("Delay", match.looks == 0 ? "not measured" : "there and back " + number(match.delays / (double) match.looks) + " ms on average, " + match.slowest + " at most, seen " + match.looks + " times");
        HeroPredictor.Corrections put = match.corrections();
        line("Corrections of the own hero", put.many() + ", of " + number(put.many() == 0 ? 0 : 100 * put.metres() / put.many()) + " cm on average and " + number(100 * put.most()) + " at most; put somewhere else at once " + put.leaps() + " times");
        line("Times that the connection broke and came back", match.cuts);
    }

    /** What the log has of it is far longer, and has folders of the user in each line. */
    void troubles(List<Troubles.Trouble> troubles) {
        title("The last warnings and errors of the engine");
        if (troubles.isEmpty()) write("None since Minecraft was opened.\n");
        else parts.add(() -> {
            // The last ones say more, and a file that is too long is not read.
            StringBuilder text = new StringBuilder();
            for (int i = troubles.size() - 1; i >= 0; i--) {
                String one = trouble(troubles.get(i));
                if (text.length() + one.length() > MOST) return "Without the first " + (i + 1) + ", for room.\n" + text;
                text.insert(0, one);
            }
            return text.toString();
        });
    }

    private String trouble(Troubles.Trouble trouble) {
        StringBuilder text = new StringBuilder();
        text.append(TIME.format(trouble.when())).append(trouble.error() ? " ERROR " : " WARNING ").append(scrubber.clean(trouble.log(), 60)).append(": ").append(scrubber.clean(trouble.text(), VALUE));
        text.append(trouble.times() > 1 ? " (" + trouble.times() + " times)\n" : "\n");
        for (Troubles.Cause cause : trouble.causes()) {
            text.append("    ").append(scrubber.version(cause.type(), 200)).append(cause.text().isEmpty() ? "" : ": " + scrubber.clean(cause.text(), VALUE)).append('\n');
            for (String place : cause.places()) text.append("        ").append(scrubber.version(place, 200)).append('\n');
        }
        return text.toString();
    }

    static String number(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    String text() {
        // Linux tells the name of the computer here, and Windows and macOS where the app already looked.
        try {
            Path host = Path.of("/etc/hostname");
            if (Files.isRegularFile(host) && Files.size(host) < 300) scrubber.name(Files.readString(host));
        } catch (IOException | RuntimeException e) {
            // Then nothing here knows it.
        }
        StringBuilder text = new StringBuilder();
        for (Supplier<String> part : parts) text.append(part.get());
        return text.toString();
    }

    /** Never over another one. */
    static Path save(Path folder, String text) {
        String name = "report-" + NAME.format(LocalDateTime.now());
        Path file = folder.resolve(name + ".txt");
        for (int i = 2; Files.exists(file); i++) file = folder.resolve(name + "-" + i + ".txt");
        SaveStore.write(file, text);
        return file;
    }
}
