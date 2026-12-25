package dev.deritu.crystaldepths;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.joml.Vector3f;

/**
 * A match of one team against another, on the server: who is in which one, when it begins, the points, the flags, the places to hold and who won.
 * {@link Quest} does the same for the goals that all have together. Teams have numbers from 1.
 */
final class Contest {
    /** Seconds from when all are ready until it begins, in which nothing reaches whoever comes back, and in which a fall is still of who hurt them last. */
    static final float COUNTDOWN = 3, SAFE = 3, CREDIT = 8;
    /** The most that one blow takes from a rival, of all their health: what was made for enemies would decide at once. */
    static final float MOST_OF_A_BLOW = 0.4f;
    /** Metres from which a flag is taken, and for how long whoever dropped it does not take it again. */
    private static final float REACH = 1.3f, SHY = 1;

    interface Rules {
        void signal(String name);

        void happened(String event, int id, Vector3f at, float amount);

        /** Where a zone is, that something may carry. */
        Box now(Entity entity, Box box, boolean turns);

        /** The floor under a place, or null when there is none or it is one where things are lost. */
        Vector3f floor(Vector3f at);

        /** For something new to see. */
        int id();
    }

    /** What the match needs to know of a player that is on their feet and at the controls. */
    record Hero(int id, Body body) {}

    /** A match half way, in a {@link Moment}. {@code flags} are in the order of the level. */
    record Was(boolean began, float time, List<Float> points, List<Integer> passed, List<Integer> back, List<Dropped> flags) {}

    /** Where a flag lay and for how long more, or null for one at home. Whoever had it left, so it lies where they were. */
    record Dropped(float x, float y, float z, float left) {}

    /** What a player did, that a {@link Moment.Hero} keeps: the team, the rivals that they made fall, their own falls and the flags or things that they brought. */
    record Did(int team, int beat, int fell, int made) {}

    private static final class Member {
        int team, beat, fell, made;
        boolean ready;
    }

    private static final class Team {
        final List<TeamPlace> places = new ArrayList<>();
        float points;
        int passed;
        Checkpoint back;
    }

    static final class Flag {
        final int id, team;
        final TeamFlag what;
        final Vector3f home, at;
        final float yaw;
        /** Who has it, or 0. */
        int carrier;
        boolean away;
        float left, shy;
        int before;

        private Flag(int id, TeamFlag what) {
            this.id = id;
            this.what = what;
            team = what.team;
            home = CrystalDepthsGame.place(what.entity());
            at = new Vector3f(home);
            yaw = CrystalDepthsGame.turned(what.entity());
        }
    }

    private static final class Held {
        final HoldPlace what;
        final Box box;
        /** Whose it is now: 0 nobody, and -1 when several are in it. */
        int by;

        private Held(HoldPlace what) {
            this.what = what;
            box = what.place();
        }
    }

    private final Goal goal;
    private final Rules rules;
    final List<Sides.Side> sides;
    private final List<Team> teams = new ArrayList<>();
    private final Map<Integer, Member> members = new LinkedHashMap<>();
    final List<Flag> flags = new ArrayList<>();
    private final List<Held> held = new ArrayList<>();
    private final List<List<Checkpoint>> stages = new ArrayList<>();
    /** What {@link Quest} knows of collecting. */
    private final Collected collected;
    private float time, starts = -1;
    /** {@code forced}: the host said so, and nothing that a guest does stops it. */
    private boolean began, forced;
    /** Who won, 0 when nobody did, or -1 until it ends. */
    private int winner = -1;

    /** What there is to collect, and how many end it. */
    record Collected(String common, Goods wanted, int all) {}

    /** Null for a level where all are on the same side. */
    static Contest of(Scene level, Goal goal, Items items, Rules rules) {
        if (goal == null || !goal.sides()) {
            if (goal != null && (goal.is(Goal.FALLS) || goal.is(Goal.FLAGS) || goal.is(Goal.HOLD))) throw new IllegalArgumentException("This goal needs teams");
            return null;
        }
        return new Contest(level, goal, items, rules);
    }

    private Contest(Scene level, Goal goal, Items items, Rules rules) {
        this.goal = goal;
        this.rules = rules;
        if (goal.teams.size() < 2) throw new IllegalArgumentException("One team has nobody to play against");
        if (goal.teams.size() > Sides.MOST) throw new IllegalArgumentException("More than " + Sides.MOST + " teams");
        if (goal.is(Goal.SURVIVE) || goal.is(Goal.WAVES) || goal.is(Goal.DEFEND)) throw new IllegalArgumentException("This goal is not for teams");
        sides = Sides.of(goal);
        for (int i = 0; i < sides.size(); i++) teams.add(new Team());
        List<TeamPlace> places = level.all(TeamPlace.class);
        if (places.size() > TeamPlace.MOST) throw new IllegalArgumentException("More than " + TeamPlace.MOST + " places for the teams");
        for (TeamPlace place : places) {
            CrystalDepthsGame.still(place.entity());
            CrystalDepthsGame.place(place.entity());
            if (team(place.team) != null) team(place.team).places.add(place);
        }
        if ((goal.is(Goal.FALLS) || goal.is(Goal.FLAGS) || goal.is(Goal.HOLD)) && goal.points() == 0 && goal.seconds() == 0) throw new IllegalArgumentException("The goal has neither points nor a time");
        if (goal.is(Goal.FALLS) && goal.noFighting) throw new IllegalArgumentException("Nobody falls where nobody fights");
        if (goal.is(Goal.FLAGS)) {
            for (TeamFlag flag : level.all(TeamFlag.class)) {
                if (team(flag.team) == null) continue;
                CrystalDepthsGame.still(flag.entity());
                if (flags.stream().anyMatch(other -> other.team == flag.team)) throw new IllegalArgumentException("A team has two flags");
                if (flag.goods(items, sides.get(flag.team - 1)) == null) throw new IllegalArgumentException("There is no item called " + Foe.text(flag.item).strip());
                flags.add(new Flag(rules.id(), flag));
            }
            if (flags.size() < teams.size()) throw new IllegalArgumentException("Each team needs a flag");
        }
        if (goal.is(Goal.HOLD)) {
            for (HoldPlace place : level.all(HoldPlace.class)) held.add(new Held(place));
            if (held.isEmpty()) throw new IllegalArgumentException("There is no place to hold");
            if (held.size() > HoldPlace.MOST) throw new IllegalArgumentException("More than " + HoldPlace.MOST + " places to hold");
        }
        if (goal.is(Goal.RACE)) {
            TreeMap<Integer, List<Checkpoint>> all = new TreeMap<>();
            for (Checkpoint point : level.all(Checkpoint.class)) all.computeIfAbsent(point.order, key -> new ArrayList<>()).add(point);
            if (all.isEmpty()) throw new IllegalArgumentException("The race has no checkpoints");
            if (all.values().stream().mapToInt(List::size).sum() > Checkpoint.MOST) throw new IllegalArgumentException("More than " + Checkpoint.MOST + " checkpoints");
            stages.addAll(all.values());
        }
        collected = goal.is(Goal.COLLECT) ? Quest.collected(level, goal, items) : null;
    }

    private Team team(int number) {
        return number < 1 || number > teams.size() ? null : teams.get(number - 1);
    }

    // ---- Who is in which one ----

    /** Into the smallest team, or the one where they were. */
    void join(int id, Did was) {
        Member member = new Member();
        if (was != null && team(was.team) != null) {
            member.team = was.team;
            member.beat = Math.clamp(was.beat, 0, 1_000_000);
            member.fell = Math.clamp(was.fell, 0, 1_000_000);
            member.made = Math.clamp(was.made, 0, 1_000_000);
        } else {
            for (int team = 1; team <= teams.size(); team++) if (member.team == 0 || size(team) < size(member.team)) member.team = team;
        }
        members.put(id, member);
        // The one who has just come has to say it too.
        unready();
    }

    void leave(int id) {
        members.remove(id);
    }

    Did did(int id) {
        Member member = members.get(id);
        return member == null ? null : new Did(member.team, member.beat, member.fell, member.made);
    }

    /** 0 for somebody who is not here. */
    int of(int id) {
        Member member = members.get(id);
        return member == null ? 0 : member.team;
    }

    private long size(int team) {
        return members.values().stream().filter(member -> member.team == team).count();
    }

    /** Whether nobody plays yet, because they are still choosing their teams. */
    boolean gathering() {
        return !began;
    }

    /**
     * {@code host}: whoever asks runs the match. Before it begins each one chooses their own team, and the host that of anybody. Later only the host
     * can, and only to a team with fewer players.
     */
    boolean move(int by, int id, int team, boolean host) {
        Member member = members.get(id);
        if (member == null || team(team) == null || member.team == team || winner >= 0) return false;
        if (began ? !host || size(team) >= size(member.team) : by != id && !host) return false;
        member.team = team;
        member.ready = false;
        unready();
        return true;
    }

    boolean ready(int id, boolean now) {
        Member member = members.get(id);
        if (member == null || began) return false;
        member.ready = now;
        if (!now) unready();
        return true;
    }

    /** Not all of them are ready any more. */
    private void unready() {
        if (!forced) starts = -1;
    }

    /** The host does not wait for the others. */
    boolean start() {
        if (began || forced) return false;
        forced = true;
        if (starts < 0) starts = COUNTDOWN;
        return true;
    }

    /** Whether it begins now. {@code able}: nobody still has to say what kind of hero to be. */
    boolean gather(float seconds, boolean able) {
        if (began || members.isEmpty()) return false;
        if (starts < 0 && able && members.values().stream().allMatch(member -> member.ready)) starts = COUNTDOWN;
        if (starts < 0 || (starts -= seconds) > 0) return false;
        began = true;
        return true;
    }

    /** Whether they can hurt each other. Whoever left has no team, and what they threw is of nobody. */
    boolean rivals(int one, int other) {
        return of(one) != 0 && of(other) != 0 && of(one) != of(other);
    }

    /** Where a team comes back: the last checkpoint, or the place that is the farthest from its rivals, or null. */
    Entity back(int id, Collection<Hero> heroes) {
        Team team = team(of(id));
        if (team == null) return null;
        if (team.back != null) return team.back.entity();
        Component best = null;
        float far = -1;
        for (TeamPlace place : team.places) {
            Vector3f at = CrystalDepthsGame.place(place.entity());
            float near = 1e6f;
            for (Hero hero : heroes) if (rivals(id, hero.id)) near = Math.min(near, hero.body.position.distance(at));
            if (near <= far) continue;
            far = near;
            best = place;
        }
        return best == null ? null : best.entity();
    }

    // ---- What happens ----

    /** Returns who won, 0 for nobody, or -1 while it goes on. {@code heroes} are those on their feet. */
    int tick(float seconds, Collection<Hero> heroes) {
        if (!began || winner >= 0) return -1;
        time += seconds;
        for (Flag flag : flags) carry(flag, seconds, heroes);
        for (Held place : held) hold(place, seconds, heroes);
        if (!stages.isEmpty()) for (Hero hero : heroes) pass(hero);
        int most = most();
        float all = target();
        if (all > 0 && teams.stream().anyMatch(team -> team.points >= all) || collected != null && teams.stream().mapToDouble(team -> team.points).sum() >= collected.all && goal.count <= 0) return winner = most;
        return goal.seconds() > 0 && time >= goal.seconds() ? winner = most : -1;
    }

    /** Something else ended it, such as a signal: whoever has more points. */
    int end() {
        return winner < 0 ? winner = most() : winner;
    }

    /** Somebody won it for their team, whatever the points say. */
    int end(int id) {
        return winner < 0 ? winner = of(id) : winner;
    }

    /** What a team needs, or 0 when only the time ends it. */
    private float target() {
        return collected != null ? goal.count > 0 ? collected.all : 0 : !stages.isEmpty() ? stages.size() : goal.points();
    }

    /** The team with more points, or 0 when two have as many. What is not a whole point yet does not count. */
    private int most() {
        int best = 0;
        boolean twice = false;
        for (int i = 1; i <= teams.size(); i++) {
            int points = points(i), than = best == 0 ? -1 : points(best);
            twice = points == than || points < than && twice;
            if (points > than) best = i;
        }
        return twice ? 0 : best;
    }

    /** Those that a level may hear without anybody in it sending them. */
    static List<String> signals(Scene level) {
        int teams = Sides.of(level).size();
        if (teams == 0) return List.of();
        Goal goal = level.all(Goal.class).getFirst();
        List<String> all = new ArrayList<>(List.of("draw"));
        for (int team = 1; team <= teams; team++) {
            all.addAll(List.of("team " + team + " scored", "team " + team + " won"));
            if (goal.is(Goal.HOLD)) all.add("team " + team + " holds a place");
            if (!goal.is(Goal.FLAGS)) continue;
            all.addAll(List.of("team " + team + " brought a flag", "the flag of team " + team + " fell", "the flag of team " + team + " is back"));
            for (int other = 1; other <= teams; other++) if (other != team) all.add("team " + team + " took the flag of team " + other);
        }
        return all;
    }

    int points(int team) {
        return team(team) == null ? 0 : (int) (team(team).points + 0.001f);
    }

    /** One of a script, or of what is done. */
    void score(int number, float points) {
        Team team = team(number);
        if (team == null || !began || winner >= 0 || points == 0) return;
        int before = points(number);
        team.points = Math.clamp(team.points + points, 0, Goal.MOST_COLLECTED);
        if (points(number) > before) rules.signal("team " + number + " scored");
    }

    /** {@code by} is the rival who hurt them last, or 0. */
    void fell(int id, int by) {
        Member member = members.get(id), other = members.get(by);
        if (member == null || winner >= 0) return;
        member.fell++;
        if (other == null || !rivals(id, by)) return;
        other.beat++;
        if (goal.is(Goal.FALLS)) score(other.team, 1);
    }

    /** Somebody picked up something, that counts for their team when it is what has to be collected. */
    void took(int id, int worth) {
        Member member = members.get(id);
        if (collected == null || member == null || worth <= 0) return;
        member.made += worth;
        score(member.team, worth);
    }

    Collected collected() {
        return collected;
    }

    private void pass(Hero hero) {
        int number = of(hero.id);
        Team team = team(number);
        if (team == null || team.passed == stages.size()) return;
        for (Checkpoint point : stages.get(team.passed)) {
            if (!rules.now(point.entity(), point.place(), point.followTurn).overlaps(hero.body.box())) continue;
            team.back = point;
            team.passed++;
            members.get(hero.id).made++;
            rules.happened("checkpoint", hero.id, hero.body.position, team.passed);
            score(number, 1);
            return;
        }
    }

    private void hold(Held place, float seconds, Collection<Hero> heroes) {
        Box box = rules.now(place.what.entity(), place.box, place.what.followTurn);
        int by = 0;
        for (Hero hero : heroes) {
            if (!box.overlaps(hero.body.box())) continue;
            int team = of(hero.id);
            by = by == 0 || by == team ? team : -1;
        }
        if (by != place.by) {
            place.by = by;
            if (by > 0) {
                rules.signal("team " + by + " holds a place");
                rules.happened("held", place.what.entity().id(), new Vector3f(box.centerX(), box.minY(), box.centerZ()), by);
            }
        }
        if (by > 0) score(by, seconds);
    }

    private void carry(Flag flag, float seconds, Collection<Hero> heroes) {
        flag.shy -= seconds;
        if (flag.carrier != 0) {
            Hero hero = heroes.stream().filter(each -> each.id == flag.carrier).findFirst().orElse(null);
            if (hero == null) {
                drop(flag);
                return;
            }
            flag.at.set(hero.body.position);
            int team = of(hero.id);
            // Only a team that still has its own can bring another one.
            Flag own = flags.stream().filter(each -> each.team == team).findFirst().orElse(null);
            if (own == null || own.away || own.carrier != 0 || !touches(hero.body, own.home)) return;
            home(flag);
            members.get(hero.id).made++;
            rules.happened("flag brought", flag.team, flag.home, team);
            rules.signal("team " + team + " brought a flag");
            score(team, 1);
            return;
        }
        if (flag.away && (flag.left -= seconds) <= 0) {
            returned(flag);
            return;
        }
        for (Hero hero : heroes) {
            if (hero.id == flag.before && flag.shy > 0 || !touches(hero.body, flag.at)) continue;
            int team = of(hero.id);
            if (team == flag.team) {
                if (!flag.away) continue;
                returned(flag);
                return;
            }
            // One is enough for each.
            if (flags.stream().anyMatch(other -> other.carrier == hero.id)) continue;
            flag.carrier = hero.id;
            flag.away = true;
            rules.happened("flag taken", flag.team, flag.at, team);
            rules.signal("team " + team + " took the flag of team " + flag.team);
            return;
        }
    }

    private static boolean touches(Body body, Vector3f at) {
        return Math.hypot(body.position.x - at.x, body.position.z - at.z) <= REACH && Math.abs(body.position.y - at.y) < 2;
    }

    private void home(Flag flag) {
        flag.carrier = 0;
        flag.away = false;
        flag.at.set(flag.home);
    }

    private void returned(Flag flag) {
        home(flag);
        rules.happened("flag back", flag.team, flag.home, flag.team);
        rules.signal("the flag of team " + flag.team + " is back");
    }

    /** It lies where they were, or goes home from where nobody could take it. */
    private void drop(Flag flag) {
        flag.before = flag.carrier;
        flag.shy = SHY;
        flag.carrier = 0;
        Vector3f floor = rules.floor(flag.at);
        if (floor == null) {
            returned(flag);
            return;
        }
        flag.at.set(floor);
        flag.left = flag.what.seconds();
        rules.happened("flag dropped", flag.team, flag.at, 0);
        rules.signal("the flag of team " + flag.team + " fell");
    }

    /** Somebody fell, left or let go of the controls. */
    void drop(int id) {
        for (Flag flag : flags) if (flag.carrier == id) drop(flag);
    }

    // ---- What the players see, and the saves ----

    /** Where each flag is, over the head of who carries it. */
    void entities(List<EntityState> out) {
        for (Flag flag : flags) out.add(new EntityState(flag.id, TeamFlag.TYPE + flag.what.entity().id(), flag.at.x, flag.at.y + (flag.carrier == 0 ? 0 : 2), flag.at.z, flag.yaw, 0, flag.carrier != 0 ? "carried" : flag.away ? "fallen" : "home", 0, 1));
    }

    /** For {@link ContestPanel}, {@link Company} and {@link DepthsBot}. All of it can be seen in the level or on its board, so nobody learns what is not theirs. */
    void stats(int id, int host, Map<String, Float> out) {
        out.put("teams", (float) teams.size());
        out.put("team", (float) of(id));
        if (host > 0) out.put("host", (float) host);
        members.forEach((other, member) -> {
            out.put("team" + other, (float) member.team);
            if (!began && member.ready) out.put("ready" + other, 1f);
            if (member.beat > 0) out.put("beat" + other, (float) member.beat);
            if (member.fell > 0) out.put("fell" + other, (float) member.fell);
            if (member.made > 0) out.put("made" + other, (float) member.made);
        });
        if (!began) out.put("gather", starts < 0 ? 0 : (float) Math.ceil(starts));
        for (int i = 1; i <= teams.size(); i++) out.put("points" + i, (float) points(i));
        if (target() > 0) out.put("pointsOf", target());
        else if (collected != null) out.put("goalOf", (float) collected.all);
        if (goal.seconds() > 0) out.put("goalTime", Math.max(0, goal.seconds() - time));
        if (!stages.isEmpty()) {
            out.put("passed", (float) team(of(id)).passed);
            out.put("checkpoints", (float) stages.size());
        }
        for (Flag flag : flags) if (flag.away) out.put("flag" + flag.team, flag.carrier == 0 ? -1f : flag.carrier);
        for (int i = 0; i < held.size(); i++) if (held.get(i).by != 0) out.put("hold" + i, (float) held.get(i).by);
        if (winner >= 0) out.put("winner", (float) winner);
    }

    Was save() {
        return new Was(began, time, teams.stream().map(team -> team.points).toList(), teams.stream().map(team -> team.passed).toList(), teams.stream().map(team -> team.back == null ? 0 : stages.get(team.passed - 1).indexOf(team.back)).toList(),
                flags.stream().map(flag -> flag.away ? new Dropped(flag.at.x, flag.at.y, flag.at.z, flag.carrier == 0 ? flag.left : flag.what.seconds()) : new Dropped(0, 0, 0, 0)).toList());
    }

    /** The file may have been edited, so only what is possible here counts. */
    void restore(Was was) {
        if (was == null) return;
        began = was.began;
        time = Foe.limit(was.time, 0, 1e6f, 0);
        List<Float> points = Moment.some(was.points);
        List<Integer> passed = Moment.some(was.passed), back = Moment.some(was.back);
        List<Dropped> dropped = Moment.some(was.flags);
        for (int i = 0; i < teams.size(); i++) {
            Team team = teams.get(i);
            if (i < points.size()) team.points = Foe.limit(points.get(i), 0, Goal.MOST_COLLECTED, 0);
            if (i < passed.size()) team.passed = Math.clamp(passed.get(i), 0, stages.size());
            if (team.passed > 0) team.back = stages.get(team.passed - 1).get(Math.clamp(i < back.size() ? back.get(i) : 0, 0, stages.get(team.passed - 1).size() - 1));
        }
        for (int i = 0; i < Math.min(flags.size(), dropped.size()); i++) {
            Flag flag = flags.get(i);
            Vector3f at = new Vector3f(dropped.get(i).x, dropped.get(i).y, dropped.get(i).z);
            if (!(dropped.get(i).left > 0) || !at.isFinite()) continue;
            Vector3f floor = rules.floor(at);
            if (floor == null) continue;
            flag.away = true;
            flag.at.set(floor);
            flag.left = Math.min(dropped.get(i).left, flag.what.seconds());
        }
    }
}
