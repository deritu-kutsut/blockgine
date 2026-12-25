package dev.deritu.blockgine.logic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/** How far a team is with the {@link Tasks} of its game. */
public final class TaskBook {
    public interface Host {
        /** Whether this signal went out in the level before. */
        boolean wentOut(String signal);

        /** A task began, came to another step or is done, see {@link TaskBook#step}. */
        void changed(Tasks.Task task, int step);
    }

    /** What a save has of one that began. {@code step} is as in {@link TaskBook#step}. */
    public record Was(String task, int step, int count) {}

    private static final class State {
        int step, count;
    }

    private final List<Tasks.Task> tasks;
    private final Map<String, Integer> names = new HashMap<>();
    private final State[] states;
    private final Host host;
    /** The one that changed last. */
    private int newest = -1;

    /** {@code was} may come from any file. What it says of tasks that are not there is lost. */
    public TaskBook(List<Tasks.Task> tasks, List<Was> was, Host host) {
        this.tasks = List.copyOf(tasks);
        this.host = host;
        states = new State[tasks.size()];
        for (int i = 0; i < states.length; i++) {
            states[i] = new State();
            names.putIfAbsent(tasks.get(i).key(), i);
        }
        if (was == null) return;
        for (Was each : was.stream().filter(Objects::nonNull).toList()) {
            Integer at = names.get(Tasks.key(each.task));
            if (at == null) continue;
            State state = states[at];
            int most = tasks.get(at).steps.size();
            // One that is past its last step now, because the game changed, is done.
            state.step = each.step < 0 || each.step > most ? -1 : each.step;
            state.count = state.step <= 0 ? 0 : Math.clamp(each.count, 0, tasks.get(at).steps.get(state.step - 1).count - 1);
            if (state.step > 0) newest = at;
        }
    }

    public List<Tasks.Task> tasks() {
        return tasks;
    }

    /** 0 when it did not begin or there is none, -1 when it is done, and otherwise the number of its step. The first one is 1. */
    public int step(String name) {
        Integer at = names.get(Tasks.key(name));
        return at == null ? 0 : states[at].step;
    }

    public int step(int index) {
        return states[index].step;
    }

    /** How much of its step is done. */
    public int count(int index) {
        return states[index].count;
    }

    /** The one that changed last of those that are not done, or -1. */
    public int newest() {
        if (newest >= 0 && states[newest].step > 0) return newest;
        for (int i = states.length - 1; i >= 0; i--) if (states[i].step > 0) return i;
        return -1;
    }

    /** What there is to do now in this one, or null. */
    public Tasks.Step now(int index) {
        int step = states[index].step;
        return step <= 0 ? null : tasks.get(index).steps.get(step - 1);
    }

    /** False when there is none with that name or it began before. */
    public boolean start(String name) {
        Integer at = names.get(Tasks.key(name));
        if (at == null || states[at].step != 0) return false;
        enter(at, 1);
        return true;
    }

    /** Goes on to the next step, or to the end after the last one. A task that did not begin begins. */
    public boolean advance(String name) {
        Integer at = names.get(Tasks.key(name));
        if (at == null || states[at].step < 0) return false;
        enter(at, states[at].step + 1);
        return true;
    }

    /** Ends it, whatever is left of it. */
    public boolean finish(String name) {
        Integer at = names.get(Tasks.key(name));
        if (at == null || states[at].step < 0) return false;
        enter(at, tasks.get(at).steps.size() + 1);
        return true;
    }

    private void enter(int at, int step) {
        Tasks.Task task = tasks.get(at);
        State state = states[at];
        state.count = 0;
        state.step = step > task.steps.size() ? -1 : step;
        newest = at;
        host.changed(task, state.step);
        // Something that went out before may never go out again. The host may have changed it meanwhile.
        if (state.step != step || step <= 0) return;
        Tasks.Step now = task.steps.get(step - 1);
        if (now.kind == Tasks.Kind.SIGNAL && SignalUser.names(now.what).stream().anyMatch(host::wentOut)) add(at, 1);
    }

    private void add(int at, int amount) {
        State state = states[at];
        Tasks.Step step = now(at);
        if (step == null || amount <= 0) return;
        if ((long) state.count + amount >= step.count) enter(at, state.step + 1);
        else state.count += amount;
    }

    /** A signal went out. */
    public void signal(String name) {
        for (int i = 0; i < states.length; i++) {
            Tasks.Step now = now(i);
            // One that begins with it does not count it twice.
            if (now != null && now.kind == Tasks.Kind.SIGNAL && SignalUser.names(now.what).contains(name)) add(i, 1);
            else if (states[i].step == 0 && SignalUser.names(tasks.get(i).on).contains(name)) enter(i, 1);
        }
    }

    /** An enemy fell. {@code is} says whether a name means it. */
    public void defeated(Predicate<String> is) {
        for (int i = 0; i < states.length; i++) {
            Tasks.Step now = now(i);
            if (now != null && now.kind == Tasks.Kind.DEFEAT && (now.what.isBlank() || is.test(now.what))) add(i, 1);
        }
    }

    /** Does the step that a task is at, whatever is left of it. */
    public void done(int index) {
        if (states[index].step > 0) enter(index, states[index].step + 1);
    }

    /** How many there are now, for a step that only asks to have them. It may be less than before. */
    public void has(int index, int count) {
        Tasks.Step now = now(index);
        if (now == null) return;
        if (count >= now.count) done(index);
        else states[index].count = Math.max(0, count);
    }

    /** For a save. */
    public List<Was> saved() {
        List<Was> all = new ArrayList<>();
        int last = newest();
        for (int i = 0; i < states.length; i++) if (states[i].step != 0 && i != last) all.add(new Was(tasks.get(i).key(), states[i].step, states[i].count));
        // The last one is the newest when it is read.
        if (last >= 0) all.add(new Was(tasks.get(last).key(), states[last].step, states[last].count));
        return List.copyOf(all);
    }
}
