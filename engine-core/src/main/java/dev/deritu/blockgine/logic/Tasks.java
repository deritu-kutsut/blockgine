package dev.deritu.blockgine.logic;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import dev.deritu.blockgine.scene.Component;

/** The tasks of a game, for the whole team. {@link TaskBook} knows how far they are, which only the server has. */
public final class Tasks extends Component implements SignalUser {
    /** More of them, or of steps in one of them, are refused. */
    public static final int MAX = 64, MAX_STEPS = 20;
    public static final int MAX_NAME = 40, MAX_TITLE = 60, MAX_TEXT = 300, MAX_SAID = 120, MAX_COUNT = 9999;

    public enum Kind {
        /** A signal goes out. */
        SIGNAL,
        /** So many of a kind of enemy fall, or of any when there is none. */
        DEFEAT,
        /** Somebody of the team has so many of an item, or gives them to somebody by talking. */
        BRING,
        /** Somebody of the team gets to an object. */
        REACH,
        /** Somebody of the team talks to somebody. */
        TALK;

        public boolean count() {
            return this == SIGNAL || this == DEFEAT || this == BRING;
        }
    }

    /** One thing to do. The next one begins when it is done. */
    public static final class Step {
        public Kind kind = Kind.SIGNAL;
        /** What the players read. */
        public String text = "";
        /** The signal, the enemy, the item, or the object to get to or to talk to. */
        public String what = "";
        /** To whom the items go, or nobody when it is enough to have them. */
        public String who = "";
        public int count = 1;

        public Step() {}

        public Step(Kind kind, String text, String what, int count) {
            this.kind = kind;
            this.text = text;
            this.what = what;
            this.count = count;
        }

        public Step copy() {
            Step copy = new Step(kind, text, what, count);
            copy.who = who;
            return copy;
        }

        /** Whether it is about talking to this one. */
        public boolean asks(Talker other) {
            return kind == Kind.TALK && other.is(what) || kind == Kind.BRING && other.is(who);
        }
    }

    public static final class Task {
        /** What conversations, scripts and saves call it. */
        public String name = "";
        public String title = "", text = "";
        /** The signals that begin it. Without them only a conversation or a script does. */
        public String on = "";
        /** The signals that go out when it is done. */
        public String signal = "";
        /** What each player gets for it. */
        public int coins;
        public String item = "";
        public int count = 1;
        public List<Step> steps = new ArrayList<>();

        public Task() {}

        public Task(String name, String title, Step... steps) {
            this.name = name;
            this.title = title;
            this.steps.addAll(List.of(steps));
        }

        public String key() {
            return Tasks.key(name);
        }

        public Task copy() {
            Task copy = new Task(name, title);
            copy.text = text;
            copy.on = on;
            copy.signal = signal;
            copy.coins = coins;
            copy.item = item;
            copy.count = count;
            for (Step step : steps) copy.steps.add(step.copy());
            return copy;
        }
    }

    public List<Task> tasks = new ArrayList<>();

    /** Capitals and spaces around a name do not matter. */
    public static String key(String name) {
        return name == null ? "" : name.strip().toLowerCase(Locale.ROOT);
    }

    /** The one with that name, or null. */
    public Task find(String name) {
        String key = key(name);
        for (Task task : tasks) if (task.key().equals(key)) return task;
        return null;
    }

    public static String free(List<Task> tasks) {
        for (int number = tasks.size() + 1; ; number++) {
            String name = "task " + number;
            if (tasks.stream().noneMatch(task -> task.key().equals(name))) return name;
        }
    }

    /** Brings what came from a file to what is possible. Throws IllegalArgumentException when it is too much. */
    public void check(String owner) {
        tasks = Talker.some(tasks);
        if (tasks.size() > MAX) throw new IllegalArgumentException(owner + " has more than " + MAX + " tasks");
        Set<String> names = new HashSet<>();
        for (Task task : tasks) {
            task.name = Cutscene.shorter(task.name, MAX_NAME);
            // Two with the same name cannot be told apart.
            if (task.key().isEmpty() || !names.add(task.key())) {
                int number = 1;
                while (!names.add("task " + number)) number++;
                task.name = "task " + number;
            }
            task.title = Cutscene.shorter(task.title, MAX_TITLE);
            task.text = Cutscene.shorter(task.text, MAX_TEXT);
            task.on = Cutscene.shorter(task.on, Talker.MAX_WORD);
            task.signal = Cutscene.shorter(task.signal, Talker.MAX_WORD);
            task.item = Cutscene.shorter(task.item, Talker.MAX_WORD);
            task.coins = Math.clamp(task.coins, 0, MAX_COUNT);
            task.count = Math.clamp(task.count, 1, MAX_COUNT);
            task.steps = Talker.some(task.steps);
            if (task.steps.size() > MAX_STEPS) throw new IllegalArgumentException(owner + " has a task with more than " + MAX_STEPS + " steps");
            for (Step step : task.steps) {
                if (step.kind == null) throw new IllegalArgumentException(owner + " has a step of no known kind");
                step.text = Cutscene.shorter(step.text, MAX_SAID);
                step.what = Cutscene.shorter(step.what, Talker.MAX_WORD);
                step.who = Cutscene.shorter(step.who, Talker.MAX_WORD);
                step.count = Math.clamp(step.count, 1, MAX_COUNT);
            }
        }
    }

    @Override
    public List<String> sends() {
        List<String> names = new ArrayList<>();
        for (Task task : tasks) names.addAll(SignalUser.names(task.signal));
        return names;
    }

    @Override
    public List<String> hears() {
        List<String> names = new ArrayList<>();
        for (Task task : tasks) {
            names.addAll(SignalUser.names(task.on));
            for (Step step : task.steps) if (step.kind == Kind.SIGNAL) names.addAll(SignalUser.names(step.what));
        }
        return names;
    }

    @Override
    public void rename(Map<String, String> names) {
        for (Task task : tasks) {
            task.on = SignalUser.renamed(task.on, names);
            task.signal = SignalUser.renamed(task.signal, names);
            for (Step step : task.steps) if (step.kind == Kind.SIGNAL) step.what = SignalUser.renamed(step.what, names);
        }
    }
}
