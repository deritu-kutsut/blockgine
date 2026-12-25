package dev.deritu.blockgine.logic;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One player and one {@link Talker} in the middle of a conversation. It only does what the {@link Listener} lets it. */
public final class Talk {
    /** The player, for a conversation. */
    public interface Listener {
        /** Whether this signal went out in the level. */
        boolean wentOut(String signal);

        /** How many of an item they have. */
        int has(String item);

        int coins();

        /** As in {@link TaskBook#step}. */
        int task(String name);

        boolean heard(Talker who, int line);

        /** They hear it now. */
        void hear(Talker who, int line);

        void give(String item, int count);

        void take(String item, int count);

        /** Less than 0 takes them. */
        void pay(int coins);

        void start(String task);

        void finish(String task);

        void scene(Talker who, String object);

        void send(String signals);
    }

    private final Talker who;
    private final Listener listener;
    private Talker.Line line;
    private int offers, turn;

    /** Begins it. {@link #line} is null when there is nothing to say. */
    public Talk(Talker who, Listener listener) {
        this(who, listener, opening(who, listener));
    }

    /** With a line that {@link #opening} gave. */
    public Talk(Talker who, Listener listener, Talker.Line first) {
        this.who = who;
        this.listener = listener;
        if (first != null) say(first);
    }

    /** What it would say first now, or null. */
    public static Talker.Line opening(Talker who, Listener listener) {
        for (Talker.Line line : who.lines) if (line.begins && holds(who, line, listener)) return line;
        return null;
    }

    public Talker who() {
        return who;
    }

    /** What is said now, or null when it is over. */
    public Talker.Line line() {
        return line;
    }

    /** A bit for each answer that can be given now. */
    public int offers() {
        return offers;
    }

    /** It is another one after each answer, so that an old one does not count for a new line. */
    public int turn() {
        return turn;
    }

    /** False, and nothing happens, when that was not offered or is not possible any more. */
    public boolean answer(int index) {
        if (line == null || index < 0 || index >= line.answers.size() || (offers & 1 << index) == 0) return false;
        Talker.Answer answer = line.answers.get(index);
        if (answer.to == 0) {
            end();
            return true;
        }
        Talker.Line next = who.line(answer.to);
        if (next == null || !holds(who, next, listener)) {
            look();
            return false;
        }
        say(next);
        return true;
    }

    public void end() {
        line = null;
        offers = 0;
    }

    /** Looks again at what can be answered. A friend may have changed it. */
    public void look() {
        offers = 0;
        if (line == null) return;
        for (int i = 0; i < line.answers.size(); i++) {
            Talker.Line next = who.line(line.answers.get(i).to);
            if (line.answers.get(i).to == 0 || next != null && holds(who, next, listener)) offers |= 1 << i;
        }
    }

    private void say(Talker.Line next) {
        // One that was heard gives nothing more, and it has to be known before it counts as heard.
        boolean gives = gives(who, next, listener);
        line = next;
        turn = turn + 1 & 63;
        listener.hear(who, next.id);
        for (Talker.Deed deed : next.does) if (gives && deed.kind == Talker.Deed.Kind.TAKE) listener.take(deed.text, deed.number);
        for (Talker.Deed deed : next.does) {
            if (deed.kind.once() && !gives) continue;
            switch (deed.kind) {
                case SIGNAL -> listener.send(deed.text);
                case GIVE -> listener.give(deed.text, deed.number);
                case TAKE -> { }
                case COINS -> listener.pay(deed.number);
                case START -> listener.start(deed.text);
                case FINISH -> listener.finish(deed.text);
                case SCENE -> listener.scene(who, deed.text);
            }
        }
        look();
    }

    private static boolean gives(Talker who, Talker.Line line, Listener listener) {
        return line.again || !listener.heard(who, line.id);
    }

    /** Whether a line can be said: its conditions, and that the player can pay for it. */
    static boolean holds(Talker who, Talker.Line line, Listener listener) {
        for (Talker.When when : line.when) if (holds(who, when, listener) == when.not) return false;
        return pays(who, line, listener);
    }

    /** Whether the player has what a line takes, whatever its conditions say. */
    public static boolean pays(Talker who, Talker.Line line, Listener listener) {
        return !gives(who, line, listener) || pays(line.does, listener);
    }

    private static boolean pays(List<Talker.Deed> does, Listener listener) {
        Map<String, Integer> items = null;
        int coins = 0;
        for (Talker.Deed deed : does) {
            if (deed.kind == Talker.Deed.Kind.COINS) coins -= deed.number;
            if (deed.kind != Talker.Deed.Kind.TAKE) continue;
            if (items == null) items = new HashMap<>();
            String item = deed.text.strip().toLowerCase(java.util.Locale.ROOT);
            if (listener.has(item) < items.merge(item, deed.number, Integer::sum)) return false;
        }
        return coins <= 0 || listener.coins() >= coins;
    }

    private static boolean holds(Talker who, Talker.When when, Listener listener) {
        return switch (when.kind) {
            case SIGNAL -> SignalUser.names(when.text).stream().anyMatch(listener::wentOut);
            case ITEM -> listener.has(when.text) >= when.number;
            case HEARD -> listener.heard(who, when.number);
            case TASK_NEW -> listener.task(when.text) == 0;
            case TASK_ON -> listener.task(when.text) > 0;
            case TASK_STEP -> listener.task(when.text) == when.number;
            case TASK_DONE -> listener.task(when.text) < 0;
        };
    }
}
