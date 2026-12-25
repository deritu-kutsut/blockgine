package dev.deritu.crystaldepths;

import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;

/** What a {@link Goal} with a kind asks for, while it is played: its time, its waves, what was collected, the checkpoints and what is defended. The rules of the match say what happens, see {@link Rules}. */
final class Quest {
    /** Seconds between two enemies from the same place. */
    private static final float BEAT = 0.4f;
    /** With a time to hold out, the next wave does not wait longer than this for the last enemies of the one before. */
    static final float IMPATIENT = 40;

    interface Rules {
        /** One more of a wave. */
        void come(String enemy, Entity from);

        /** Those of the waves that are still standing. */
        int left();

        /** Whether there may be one more. */
        boolean room();

        /** Where a checkpoint is, that something may carry. */
        Box now(Checkpoint point, Box box);

        void happened(String event, Vector3f at, float amount);

        void win();

        void lose();
    }

    /**
     * A quest half way, in a {@link Moment}. {@code due} are the enemies of the wave that did not come yet, {@code got} what was collected, {@code passed} how many checkpoints, {@code back} which one of those with the same number was the last, and
     * {@code health} what is left of each thing that is defended.
     */
    record Was(float time, int wave, float pause, float since, List<String> due, int got, int passed, int back, List<Float> health) {}

    /** Something to defend, with the middle of its floor and the places around it from where it is hit. */
    static final class Ward {
        final Guarded what;
        final Body body;
        float health;

        private Ward(Guarded made) {
            what = made.checked();
            body = new Body(what.width, what.height);
            body.position.set(CrystalDepthsGame.place(made.entity()));
            health = what.health;
        }
    }

    /** Checkpoints with the same number: any of them will do. */
    private record Stage(List<Checkpoint> places, List<Box> boxes, float seconds) {}

    private final Goal goal;
    private final Rules rules;
    private final List<List<String>> waves;
    private final List<WavePlace> places;
    private final List<Stage> stages = new ArrayList<>();
    final List<Ward> wards = new ArrayList<>();
    /** What there is to collect: {@code coin}, {@code potion}, the item, or null for everything that the level has. */
    private final String common;
    private final Goods wanted;
    private final int all;
    private float time, pause, since, beat;
    private int wave, got, passed;
    /** Where the last checkpoint was passed, or null. */
    private Checkpoint back;
    private final List<String> due = new ArrayList<>();

    /** Null for a level that has neither a goal of these nor checkpoints. */
    static Quest of(Scene level, Goal goal, Items items, Rules rules) {
        if (goal != null && goal.sides()) return null;
        boolean special = goal != null && goal.special();
        return special || !level.all(Checkpoint.class).isEmpty() ? new Quest(level, special ? goal : new Goal(), items, rules) : null;
    }

    private Quest(Scene level, Goal goal, Items items, Rules rules) {
        this.goal = goal;
        this.rules = rules;
        waves = goal.armies();
        places = level.all(WavePlace.class);
        pause = goal.rest();
        List<Checkpoint> checkpoints = level.all(Checkpoint.class);
        if (checkpoints.size() > Checkpoint.MOST) throw new IllegalArgumentException("More than " + Checkpoint.MOST + " checkpoints");
        checkpoints.stream().sorted(Comparator.comparingInt(point -> point.order)).forEach(point -> {
            boolean same = !stages.isEmpty() && stages.getLast().places.getFirst().order == point.order;
            Stage stage = same ? stages.getLast() : new Stage(new ArrayList<>(), new ArrayList<>(), point.gives());
            if (!same) stages.add(stage);
            stage.places.add(point);
            stage.boxes.add(point.place());
        });
        Contest.Collected collected = goal.is(Goal.COLLECT) ? collected(level, goal, items) : new Contest.Collected(null, null, 0);
        common = collected.common();
        wanted = collected.wanted();
        all = collected.all();
        if (goal.is(Goal.RACE) && stages.isEmpty()) throw new IllegalArgumentException("The race has no checkpoints");
        if (goal.is(Goal.WAVES) && waves.isEmpty()) throw new IllegalArgumentException("The goal has no waves");
        if (goal.is(Goal.SURVIVE) && goal.seconds() == 0) throw new IllegalArgumentException("The goal does not say how long to survive");
        if (!waves.isEmpty() && places.isEmpty()) throw new IllegalArgumentException("The waves have no place to come from");
        if (places.size() > WavePlace.MOST) throw new IllegalArgumentException("More than " + WavePlace.MOST + " places for the waves");
        if (!goal.is(Goal.DEFEND)) return;
        List<Guarded> guarded = level.all(Guarded.class);
        if (guarded.isEmpty()) throw new IllegalArgumentException("There is nothing to defend");
        if (guarded.size() > Guarded.MOST) throw new IllegalArgumentException("More than " + Guarded.MOST + " things to defend");
        if (goal.seconds() == 0 && waves.isEmpty()) throw new IllegalArgumentException("The goal has neither a time nor waves");
        for (Guarded each : guarded) {
            CrystalDepthsGame.still(each.entity());
            wards.add(new Ward(each));
        }
    }

    /** What there is to collect, for this and for {@link Contest}. */
    static Contest.Collected collected(Scene level, Goal goal, Items items) {
        String name = Foe.text(goal.item).strip(), common = CrystalDepthsGame.common(name);
        Goods wanted = name.isEmpty() || common != null ? null : items.find(name);
        if (!name.isEmpty() && common == null && wanted == null) throw new IllegalArgumentException("There is no item called " + name);
        int there = 0;
        for (Pickup pickup : level.all(Pickup.class)) there = (int) Math.min(Goal.MOST_COLLECTED, (long) there + worth(name, common, wanted, pickup, items));
        int all = goal.count > 0 ? Math.min(goal.count, Goal.MOST_COLLECTED) : there;
        if (all == 0) throw new IllegalArgumentException("There is nothing to collect");
        return new Contest.Collected(common, wanted, all);
    }

    /** What an item of the level counts for this goal, or 0. */
    static int worth(Goal goal, Pickup pickup, Items items) {
        String name = Foe.text(goal.item).strip(), common = CrystalDepthsGame.common(name);
        return worth(name, common, name.isEmpty() || common != null ? null : items.find(name), pickup.checked(items), items);
    }

    private static int worth(String name, String common, Goods wanted, Pickup pickup, Items items) {
        if (name.isEmpty()) return 1;
        if (common != null) return common.equals("coin") ? pickup.coins : pickup.potions;
        return wanted != null && pickup.goods(items) == wanted ? pickup.count : 0;
    }

    /** What somebody took of what an enemy or a barrel left. */
    static int worth(Contest.Collected collected, String type, Goods goods, int count) {
        return collected != null && (goods != null ? goods == collected.wanted() : type.equals(collected.common())) ? count : 0;
    }

    private int worth(Pickup pickup, Items items) {
        return worth(Foe.text(goal.item).strip(), common, wanted, pickup, items);
    }

    // ---- What happens ----

    /** {@code heroes} are those on their feet, and {@code fallen} whether there are others on the floor. */
    void tick(float seconds, Collection<Body> heroes, boolean fallen) {
        time += seconds;
        if (heroes.isEmpty() && fallen && goal.lives() == 0 && (goal.is(Goal.SURVIVE) || goal.is(Goal.WAVES))) {
            rules.lose();
            return;
        }
        pass(heroes);
        if (goal.is(Goal.RACE) && passed == stages.size() || goal.is(Goal.COLLECT) && got >= all || goal.timed() && time >= goal.seconds()) {
            rules.win();
            return;
        }
        if (goal.limited() && left() <= 0) {
            rules.lose();
            return;
        }
        if (waves.isEmpty()) return;
        fight(seconds);
        if (!goal.timed() && wave >= waves.size() && beaten()) rules.win();
    }

    private void pass(Collection<Body> heroes) {
        if (passed == stages.size()) return;
        Stage stage = stages.get(passed);
        for (int i = 0; i < stage.boxes.size(); i++) {
            Box box = rules.now(stage.places.get(i), stage.boxes.get(i));
            for (Body hero : heroes) {
                if (!box.overlaps(hero.box())) continue;
                back = stage.places.get(i);
                passed++;
                rules.happened("checkpoint", hero.position, passed);
                return;
            }
        }
    }

    private boolean beaten() {
        return due.isEmpty() && rules.left() == 0;
    }

    private void fight(float seconds) {
        since += seconds;
        if ((beat -= seconds) <= 0 && !due.isEmpty()) {
            beat = BEAT;
            int number = (wave - 1) % waves.size() + 1;
            List<WavePlace> open = places.stream().filter(place -> place.wave == number(number)).toList();
            if (open.isEmpty()) open = places.stream().filter(place -> place.wave <= 0).toList();
            // Better from anywhere than a wave that never ends.
            for (WavePlace place : open.isEmpty() ? places : open) if (!due.isEmpty() && rules.room()) rules.come(due.removeFirst(), place.entity());
        }
        // With a time to hold out the waves begin again after the last one.
        if (wave >= waves.size() && !goal.timed()) return;
        boolean late = goal.timed() && wave > 0 && due.isEmpty() && since > IMPATIENT;
        if (!late && (wave > 0 && !beaten() || (pause -= seconds) > 0)) return;
        wave++;
        due.addAll(waves.get((wave - 1) % waves.size()));
        pause = goal.rest();
        since = 0;
        rules.happened("wave", null, wave);
    }

    /** What the author called the wave that is this one in the order. */
    private int number(int order) {
        return goal.waves.stream().filter(wave -> wave != null && wave.many() > 0).map(Goal.Wave::number).distinct().sorted().skip(order - 1).findFirst().orElse(order);
    }

    /** Somebody picked up something of the level. */
    void took(Pickup pickup, Items items) {
        if (goal.is(Goal.COLLECT)) got = Math.min(all, got + worth(pickup, items));
    }

    /** Somebody took what an enemy or a barrel left. {@code type} is that of {@link Look#DROP}, {@code coin} or {@code potion}. */
    void took(String type, Goods goods, int count) {
        if (goal.is(Goal.COLLECT) && (goods != null ? goods == wanted : type.equals(common))) got = Math.min(all, got + count);
    }

    /** The place where whoever falls comes back, or null for the usual one. */
    Entity back() {
        return back == null ? null : back.entity();
    }

    void hurt(Ward ward, float amount) {
        if (ward.health <= 0 || !(amount > 0)) return;
        ward.health = Math.max(0, ward.health - amount);
        rules.happened("guarded", ward.body.position, amount);
        if (ward.health == 0) rules.lose();
    }

    /** Seconds that the team has. */
    private float left() {
        float more = 0;
        for (int i = 0; i < Math.min(passed, stages.size()); i++) more += stages.get(i).seconds;
        return goal.seconds() + more - time;
    }

    // ---- What the players see, and the saves ----

    /** For {@link QuestPanel}. */
    void stats(Map<String, Float> out) {
        if (goal.limited() || goal.timed()) out.put("goalTime", Math.max(0, left()));
        if (goal.is(Goal.COLLECT)) {
            out.put("goalGot", (float) got);
            out.put("goalOf", (float) all);
        }
        if (!stages.isEmpty()) {
            out.put("passed", (float) passed);
            out.put("checkpoints", (float) stages.size());
        }
        if (!waves.isEmpty()) {
            out.put("wave", (float) wave);
            out.put("waves", goal.timed() ? 0f : waves.size());
            out.put("waveLeft", (float) (due.size() + rules.left()));
            if (beaten() && (goal.timed() || wave < waves.size())) out.put("waveIn", Math.max(0, pause));
        }
        for (int i = 0; i < wards.size(); i++) out.put("guarded" + i, wards.get(i).health / wards.get(i).what.health);
    }

    Was save() {
        return new Was(time, wave, pause, since, List.copyOf(due), got, passed, back == null ? 0 : stages.get(passed - 1).places.indexOf(back), wards.stream().map(ward -> ward.health).toList());
    }

    /** The file may have been edited, so only what is possible here counts. */
    void restore(Was was) {
        if (was == null) return;
        time = Foe.limit(was.time, 0, 1e6f, 0);
        wave = Math.clamp(was.wave, 0, waves.isEmpty() ? 0 : goal.timed() ? 1_000_000 : waves.size());
        pause = Foe.limit(was.pause, 0, goal.rest(), goal.rest());
        since = Foe.limit(was.since, 0, 1e6f, 0);
        List<String> army = wave == 0 ? List.of() : new ArrayList<>(waves.get((wave - 1) % waves.size()));
        for (String name : Moment.some(was.due)) if (army.remove(name)) due.add(name);
        got = Math.clamp(was.got, 0, all);
        passed = Math.clamp(was.passed, 0, stages.size());
        if (passed > 0) back = stages.get(passed - 1).places.get(Math.clamp(was.back, 0, stages.get(passed - 1).places.size() - 1));
        List<Float> health = Moment.some(was.health);
        for (int i = 0; i < Math.min(health.size(), wards.size()); i++) wards.get(i).health = Foe.limit(health.get(i), 1, wards.get(i).what.health, wards.get(i).what.health);
    }

    /** Where to go next, for whoever draws or plays it: the places of the next checkpoint, from what the server says. */
    static List<Checkpoint> next(Scene level, Map<String, Float> stats) {
        int passed = stats.getOrDefault("passed", 0f).intValue();
        List<Integer> orders = level.all(Checkpoint.class).stream().map(point -> point.order).distinct().sorted().toList();
        return passed >= orders.size() || !stats.containsKey("checkpoints") ? List.of() : level.all(Checkpoint.class).stream().filter(point -> point.order == orders.get(passed)).toList();
    }
}
