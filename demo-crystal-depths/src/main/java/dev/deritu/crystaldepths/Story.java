package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.logic.Talk;
import dev.deritu.blockgine.logic.TaskBook;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.logic.Zone;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.joml.Vector3f;

/**
 * The conversations and the tasks of a match. {@link CrystalDepthsGame} has one, and does for it what changes the players. Each player has
 * their own conversation and what they heard, and the tasks are of the whole team.
 */
final class Story {
    /** The answer that ends a conversation, which can always be given. */
    static final int LEAVE = 63;
    /** Metres from where a conversation began that end it. */
    static final float FAR = 4;
    /** Metres from an object without a zone that count as being there. */
    static final float THERE = 3;
    /** The most that is kept of what somebody heard, and of the signals that went out. */
    static final int MAX_HEARD = 1000, MAX_GONE = 1000, MAX_NAME = 120;
    /** Ticks between two looks at who has something to say, and at what the team has and where it is. */
    private static final int MARKS = 10, LOOKS = 5;
    /** What is over somebody: something to hear, or a task that needs them. */
    static final int NEWS = 1, ASKED = 2;

    /** One player. */
    interface Hero {
        Body body();

        boolean alive();

        Mind mind();

        int has(String item);

        int coins();

        void give(String item, int count);

        void take(String item, int count);

        /** Less than 0 takes them. */
        void pay(int coins);
    }

    interface Rules {
        Collection<? extends Hero> heroes();

        void send(String signals);

        void scene(Entity object);

        /** As in {@link TaskBook.Host#changed}. {@code index} is its number in the level. */
        void changed(Tasks.Task task, int index, int step);

        /** Something that a save has to know. */
        void store();
    }

    /** What the story knows of a player. */
    static final class Mind {
        private Talk talk;
        private final Vector3f place = new Vector3f();
        private final Set<String> heard = new LinkedHashSet<>();
        /** What is over each one who talks, by their order in the level. */
        private int[] marks = {};

        boolean talking() {
            return talk != null;
        }

        boolean marked(int talker) {
            return talker < marks.length && marks[talker] != 0;
        }

        void end() {
            talk = null;
        }

        List<String> heard() {
            return List.copyOf(heard);
        }

        /** From a save, which may say anything. */
        void heard(List<String> was) {
            heard.clear();
            Moment.some(was).stream().filter(name -> name.length() <= MAX_NAME).limit(MAX_HEARD).forEach(heard::add);
        }
    }

    final List<Talker> talkers;
    private final List<Tasks.Task> tasks = new ArrayList<>();
    private final TaskBook book;
    final Scene level;
    private final Rules rules;
    private final Set<String> gone = new LinkedHashSet<>();
    /** What the numbers for the players are called, so that no name is put together in each tick. */
    private final String[] marks, steps, counts;
    private final Map<String, Entity> places = new HashMap<>();
    private int tick;

    /** {@code was} and {@code gone} are from a save, or null. */
    Story(Scene level, List<TaskBook.Was> was, List<String> gone, Rules rules) {
        this.level = level;
        this.rules = rules;
        talkers = level.all(Talker.class);
        if (talkers.size() > Talker.MAX) throw new IllegalArgumentException("More than " + Talker.MAX + " people to talk to");
        tasks.addAll(tasks(level));
        if (gone != null) Moment.some(gone).stream().filter(name -> name.length() <= MAX_NAME).limit(MAX_GONE).forEach(this.gone::add);
        marks = talkers.stream().map(talker -> "mark" + talker.entity().id()).toArray(String[]::new);
        steps = new String[tasks.size()];
        counts = new String[tasks.size()];
        Arrays.setAll(steps, i -> "task" + i);
        Arrays.setAll(counts, i -> "taskCount" + i);
        book = new TaskBook(tasks, Moment.some(was), new TaskBook.Host() {
            @Override
            public boolean wentOut(String signal) {
                return Story.this.gone.contains(signal);
            }

            @Override
            public void changed(Tasks.Task task, int step) {
                rules.changed(task, tasks.indexOf(task), step);
                rules.store();
            }
        });
    }

    TaskBook book() {
        return book;
    }

    /** The signals that went out, for a save. */
    List<String> gone() {
        return List.copyOf(gone);
    }

    void signal(String name) {
        // A task that begins with this one already finds it.
        if (gone.size() < MAX_GONE && name.length() <= MAX_NAME) gone.add(name);
        book.signal(name);
    }

    void defeated(Predicate<String> is) {
        book.defeated(is);
    }

    void tick() {
        tick++;
        for (Hero hero : rules.heroes()) {
            Mind mind = hero.mind();
            if (mind.talk == null) continue;
            if (!hero.alive() || hero.body().position.distance(mind.place) > FAR) mind.end();
            // What another one does may change what can be answered.
            else if (tick % LOOKS == 0) mind.talk.look();
        }
        if (tick % LOOKS == 0) for (int i = 0; i < tasks.size(); i++) look(i);
        if (!talkers.isEmpty() && tick % MARKS == 0) for (Hero hero : rules.heroes()) mark(hero);
    }

    /** Whether a step is done that only asks to be somewhere or to have something. */
    private void look(int index) {
        Tasks.Step now = book.now(index);
        if (now == null || now.kind != Tasks.Kind.REACH && (now.kind != Tasks.Kind.BRING || !now.who.isBlank())) return;
        if (now.kind == Tasks.Kind.REACH) {
            Entity place = places.computeIfAbsent(now.what, name -> named(level, name));
            if (place == null) return;
            for (Hero hero : rules.heroes()) {
                if (!hero.alive() || !there(hero.body(), place)) continue;
                book.done(index);
                return;
            }
            return;
        }
        int most = 0;
        for (Hero hero : rules.heroes()) most = Math.max(most, hero.has(now.what));
        book.has(index, most);
    }

    /** The object with that name, or with that number after a #, or null. */
    static Entity named(Scene level, String name) {
        String wanted = name == null ? "" : name.strip();
        if (wanted.isEmpty()) return null;
        for (Entity entity : level.entities()) if (wanted.equalsIgnoreCase(entity.name.strip())) return entity;
        return wanted.matches("#\\d{1,9}") ? level.entity(Integer.parseInt(wanted.substring(1))) : null;
    }

    private static boolean there(Body body, Entity place) {
        boolean zone = false;
        for (Component component : place.components()) {
            Box box = component instanceof Zone some ? some.box() : component instanceof Area room ? room.box() : null;
            if (box == null) continue;
            zone = true;
            if (box.overlaps(body.box())) return true;
        }
        return !zone && place.worldMatrix().getTranslation(new Vector3f()).distance(body.position) <= THERE;
    }

    // ---- Conversations ----

    private Talk.Listener listener(Hero hero) {
        return new Talk.Listener() {
            @Override
            public boolean wentOut(String signal) {
                return gone.contains(signal);
            }

            @Override
            public int has(String item) {
                return hero.has(item);
            }

            @Override
            public int coins() {
                return hero.coins();
            }

            @Override
            public int task(String name) {
                return book.step(name);
            }

            @Override
            public boolean heard(Talker who, int line) {
                return hero.mind().heard.contains(key(who, line));
            }

            @Override
            public void hear(Talker who, int line) {
                if (hero.mind().heard.size() < MAX_HEARD && hero.mind().heard.add(key(who, line))) rules.store();
            }

            @Override
            public void give(String item, int count) {
                hero.give(item, count);
            }

            @Override
            public void take(String item, int count) {
                hero.take(item, count);
            }

            @Override
            public void pay(int coins) {
                hero.pay(coins);
            }

            @Override
            public void start(String task) {
                book.start(task);
            }

            @Override
            public void finish(String task) {
                book.finish(task);
            }

            @Override
            public void scene(Talker who, String object) {
                Entity entity = named(level, object);
                if (entity != null) rules.scene(entity);
            }

            @Override
            public void send(String signals) {
                rules.send(signals);
            }
        };
    }

    private static String key(Talker who, int line) {
        return who.entity().id() + ":" + line;
    }

    /** Whether a step of a task is about talking to this one, and it can be done now. */
    private boolean asks(Hero hero, Talker who, int index) {
        Tasks.Step now = book.now(index);
        return now != null && now.asks(who) && (now.kind == Tasks.Kind.TALK || hero.has(now.what) >= now.count);
    }

    private boolean asks(Hero hero, Talker who) {
        for (int i = 0; i < tasks.size(); i++) if (asks(hero, who, i)) return true;
        return false;
    }

    /** Whether this one has something to say to this player now. */
    boolean speaks(Hero hero, Talker who) {
        return Talk.opening(who, listener(hero)) != null || asks(hero, who);
    }

    /** False when there is nothing to say. What was asked for is given before the first words do anything. */
    boolean begin(Hero hero, Talker who) {
        Talk.Listener listener = listener(hero);
        Talker.Line first = Talk.opening(who, listener);
        boolean met = false;
        for (int i = 0; i < tasks.size(); i++) {
            if (!asks(hero, who, i)) continue;
            Tasks.Step now = book.now(i);
            if (now.kind == Tasks.Kind.BRING) hero.take(now.what, now.count);
            book.done(i);
            met = true;
        }
        // What the task took cannot pay for the first words as well.
        if (first == null || met && !Talk.pays(who, first, listener)) {
            // They may have something to say about it.
            if (met) first = Talk.opening(who, listener);
            if (first == null) return met;
        }
        Mind mind = hero.mind();
        mind.place.set(hero.body().position);
        mind.talk = new Talk(who, listener, first);
        mark(hero);
        return true;
    }

    /** Only what was offered, and only to the line that is on. */
    boolean answer(Hero hero, int index, int turn) {
        Mind mind = hero.mind();
        if (mind.talk == null || mind.talk.turn() != turn) return false;
        if (index == LEAVE) {
            mind.end();
            return true;
        }
        if (hero.body().position.distance(mind.place) > FAR || !mind.talk.answer(index)) return false;
        if (mind.talk.line() == null) mind.end();
        mark(hero);
        return true;
    }

    private void mark(Hero hero) {
        Mind mind = hero.mind();
        if (mind.marks.length != talkers.size()) mind.marks = new int[talkers.size()];
        Talk.Listener listener = listener(hero);
        for (int i = 0; i < talkers.size(); i++) {
            Talker who = talkers.get(i);
            Talker.Line first = Talk.opening(who, listener);
            mind.marks[i] = asks(hero, who) ? ASKED : first != null && !listener.heard(who, first.id) ? NEWS : 0;
        }
    }

    /** What the screen of a player needs to know. The words are in the level, which everybody has. */
    void stats(Hero hero, Map<String, Float> out) {
        Mind mind = hero.mind();
        for (int i = 0; i < mind.marks.length; i++) if (mind.marks[i] != 0) out.put(marks[i], (float) mind.marks[i]);
        boolean any = false;
        for (int i = 0; i < steps.length; i++) {
            int step = book.step(i);
            if (step == 0) continue;
            any = true;
            out.put(steps[i], (float) step);
            if (book.count(i) > 0) out.put(counts[i], (float) book.count(i));
        }
        if (any) out.put("taskNow", (float) book.newest());
        if (mind.talk == null || mind.talk.line() == null) return;
        out.put("talk", (float) mind.talk.who().entity().id());
        out.put("talkLine", (float) mind.talk.line().id);
        out.put("talkOffers", (float) mind.talk.offers());
        out.put("talkTurn", (float) mind.talk.turn());
    }

    /** All the tasks of a level, as the players see them too. */
    static List<Tasks.Task> tasks(Scene level) {
        List<Tasks.Task> all = new ArrayList<>();
        for (Tasks each : level.all(Tasks.class)) for (Tasks.Task task : each.tasks) if (all.size() < Tasks.MAX) all.add(task);
        return all;
    }

    /** The signals that tasks send and wait for. */
    static List<String> signals(List<Tasks.Task> tasks, boolean sent) {
        Tasks all = new Tasks();
        all.tasks = new ArrayList<>(tasks);
        return sent ? SignalUser.sent(all) : SignalUser.heard(all);
    }
}
