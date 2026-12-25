package dev.deritu.blockgine.logic;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import dev.deritu.blockgine.scene.Component;

/**
 * Somebody to talk to. What is said is a small graph: each {@link Line} has its words, and up to four answers that lead to other lines.
 * {@link Talk} is one conversation with it, which only the server has.
 */
public final class Talker extends Component implements SignalUser {
    /** More of them in one level, or of lines in one of them, are refused. */
    public static final int MAX = 64, MAX_LINES = 100;
    public static final int MAX_ANSWERS = 4, MAX_WHEN = 6, MAX_DEEDS = 8;
    public static final int MAX_NAME = 40, MAX_TEXT = 300, MAX_ANSWER = 80, MAX_WORD = 100, MAX_ID = 100_000;
    /** Of items, coins and steps. */
    public static final int MAX_NUMBER = 9999;

    /** What has to be so for a line to be said. */
    public static final class When {
        public enum Kind {
            /** This signal went out in the level. */
            SIGNAL,
            /** The player has this many of an item. */
            ITEM,
            /** The player heard the line with this number before. */
            HEARD,
            /** The task did not begin yet. */
            TASK_NEW,
            /** It began and is not done. */
            TASK_ON,
            /** It is at the step with this number. The first one is 1. */
            TASK_STEP,
            TASK_DONE;

            public boolean task() {
                return ordinal() >= TASK_NEW.ordinal();
            }

            public boolean number() {
                return this == ITEM || this == HEARD || this == TASK_STEP;
            }
        }

        public Kind kind = Kind.TASK_NEW;
        /** The signal, the item or the task. */
        public String text = "";
        public int number = 1;
        /** Only when it is not so. */
        public boolean not;

        public When() {}

        public When(Kind kind, String text, int number) {
            this.kind = kind;
            this.text = text;
            this.number = number;
        }

        public When copy() {
            When copy = new When(kind, text, number);
            copy.not = not;
            return copy;
        }
    }

    /** What happens when a line is said. */
    public static final class Deed {
        public enum Kind {
            SIGNAL, GIVE, TAKE,
            /** Gives them, or takes them when the number is less than 0. */
            COINS,
            START, FINISH,
            /** Shows the scene of an object. */
            SCENE;

            /** Whether it changes what the player has, so that it happens once for each. */
            public boolean once() {
                return this == GIVE || this == TAKE || this == COINS;
            }

            public boolean number() {
                return once();
            }
        }

        public Kind kind = Kind.SIGNAL;
        /** The signals, the item, the task or the object. */
        public String text = "";
        public int number = 1;

        public Deed() {}

        public Deed(Kind kind, String text, int number) {
            this.kind = kind;
            this.text = text;
            this.number = number;
        }

        public Deed copy() {
            return new Deed(kind, text, number);
        }
    }

    public static final class Answer {
        /** With nothing in it, it only goes on. */
        public String text = "";
        /** The number of the line that comes then, or 0 to end. */
        public int to;

        public Answer() {}

        public Answer(String text, int to) {
            this.text = text;
            this.to = to;
        }

        public Answer copy() {
            return new Answer(text, to);
        }
    }

    public static final class Line {
        /** Its number, which stays when others come and go. */
        public int id;
        public String text = "";
        /** A conversation begins with the first of these whose conditions hold. */
        public boolean begins;
        /** What it gives and takes, it gives and takes each time and not only the first one. */
        public boolean again;
        public List<When> when = new ArrayList<>();
        public List<Deed> does = new ArrayList<>();
        public List<Answer> answers = new ArrayList<>();

        public Line() {}

        public Line(int id, String text) {
            this.id = id;
            this.text = text;
        }

        public Line copy() {
            Line copy = new Line(id, text);
            copy.begins = begins;
            copy.again = again;
            for (When each : when) copy.when.add(each.copy());
            for (Deed each : does) copy.does.add(each.copy());
            for (Answer each : answers) copy.answers.add(each.copy());
            return copy;
        }
    }

    /** What the window says of who it is. With nothing in it, the name of its object. */
    public String name = "";
    /** An item or a picture instead of its own face. */
    public String picture = "";
    public List<Line> lines = new ArrayList<>();

    public String called() {
        return !name.isBlank() ? name.strip() : entity() == null ? "" : entity().name.strip();
    }

    /** Whether somebody means this one with a name. */
    public boolean is(String wanted) {
        String clean = wanted == null ? "" : wanted.strip();
        return !clean.isEmpty() && (clean.equalsIgnoreCase(name.strip()) || entity() != null && (clean.equalsIgnoreCase(entity().name.strip()) || clean.equals("#" + entity().id())));
    }

    /** The line with that number, or null. */
    public Line line(int id) {
        for (Line line : lines) if (line.id == id) return line;
        return null;
    }

    /** How many answers away from the beginning each line is, in the order in which they are reached. Those that nobody can get to are not there. */
    public Map<Integer, Integer> steps() {
        Map<Integer, Integer> steps = new LinkedHashMap<>();
        for (Line line : lines) if (line.begins) steps.put(line.id, 0);
        List<Integer> next = new ArrayList<>(steps.keySet());
        for (int i = 0; i < next.size(); i++) {
            for (Answer answer : line(next.get(i)).answers) {
                if (steps.containsKey(answer.to) || line(answer.to) == null) continue;
                steps.put(answer.to, steps.get(next.get(i)) + 1);
                next.add(answer.to);
            }
        }
        return steps;
    }

    /** A number that no line has. */
    public int free() {
        int most = 0;
        for (Line line : lines) most = Math.max(most, line.id);
        if (most < MAX_ID) return most + 1;
        int id = 1;
        while (line(id) != null) id++;
        return id;
    }

    /** Brings what came from a file to what is possible. Throws IllegalArgumentException when it is too much. */
    public void check(String owner) {
        name = Cutscene.shorter(name, MAX_NAME);
        picture = Cutscene.shorter(picture, MAX_WORD);
        lines = some(lines);
        if (lines.size() > MAX_LINES) throw new IllegalArgumentException(owner + " has more than " + MAX_LINES + " lines");
        Set<Integer> taken = new HashSet<>();
        for (Line line : lines) {
            if (line.id < 1 || line.id > MAX_ID || !taken.add(line.id)) {
                // Two with the same number cannot be told apart.
                line.id = 1;
                while (!taken.add(line.id)) line.id++;
            }
            line.text = Cutscene.shorter(line.text, MAX_TEXT);
            line.when = some(line.when);
            line.does = some(line.does);
            line.answers = some(line.answers);
            if (line.when.size() > MAX_WHEN || line.does.size() > MAX_DEEDS || line.answers.size() > MAX_ANSWERS) throw new IllegalArgumentException(owner + " has a line with too much in it");
            for (When when : line.when) {
                if (when.kind == null) throw new IllegalArgumentException(owner + " has a condition of no known kind");
                when.text = Cutscene.shorter(when.text, MAX_WORD);
                when.number = Math.clamp(when.number, 1, when.kind == When.Kind.HEARD ? MAX_ID : MAX_NUMBER);
            }
            for (Deed deed : line.does) {
                if (deed.kind == null) throw new IllegalArgumentException(owner + " does something of no known kind");
                deed.text = Cutscene.shorter(deed.text, MAX_WORD);
                deed.number = Math.clamp(deed.number, deed.kind == Deed.Kind.COINS ? -MAX_NUMBER : 1, MAX_NUMBER);
            }
            for (Answer answer : line.answers) {
                answer.text = Cutscene.shorter(answer.text, MAX_ANSWER);
                answer.to = Math.clamp(answer.to, 0, MAX_ID);
            }
        }
    }

    static <T> List<T> some(List<T> list) {
        return list == null ? new ArrayList<>() : new ArrayList<>(list.stream().filter(Objects::nonNull).toList());
    }

    @Override
    public List<String> sends() {
        List<String> names = new ArrayList<>();
        for (Line line : lines) for (Deed deed : line.does) if (deed.kind == Deed.Kind.SIGNAL) names.addAll(SignalUser.names(deed.text));
        return names;
    }

    @Override
    public List<String> hears() {
        List<String> names = new ArrayList<>();
        for (Line line : lines) for (When when : line.when) if (when.kind == When.Kind.SIGNAL) names.addAll(SignalUser.names(when.text));
        return names;
    }

    @Override
    public void rename(Map<String, String> names) {
        for (Line line : lines) {
            for (Deed deed : line.does) if (deed.kind == Deed.Kind.SIGNAL) deed.text = SignalUser.renamed(deed.text, names);
            for (When when : line.when) if (when.kind == When.Kind.SIGNAL) when.text = SignalUser.renamed(when.text, names);
        }
    }
}
