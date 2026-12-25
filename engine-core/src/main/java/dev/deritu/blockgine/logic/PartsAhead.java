package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.PhysicsWorld;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;

/**
 * The moving parts of a guest, for the prediction. The server says where they were, and the commands of the guest will be heard some ticks later,
 * when they are already further on. So each command of the prediction moves them as the match will do, with the hero that is on them.
 *
 * <p>How far a mover is on its way follows from where it is, so nothing more has to travel. The way that a script gives something is in its state, see {@link Slide}, and otherwise follows from how it begins.
 * Only those near the hero are worked out. They are also seen there, or the hero would be next to them and not on them: they get ahead little by
 * little, along their way, while the hero comes. What stands on them goes with them, and the others are seen as late as always.
 */
public final class PartsAhead {
    /** Ticks that are remembered of each part, and how many of them have passed already at most. */
    private static final int KEPT = 256, PAST = 32;
    /** Metres, and how much more for each metre that it goes in a tick. */
    private static final float NEAR = 4, NEARER = 20;
    /** Seconds until one that comes near is seen where the hero is. */
    private static final float CATCH_UP = 0.4f;
    /** How fast what is seen comes to what is corrected, in 1 / seconds, without a jump of its place nor of its speed. */
    private static final float SPRING = 10;
    /** How much of what the line changes is believed in each news. */
    private static final float BELIEVE = 0.05f;
    /** News until the line is known. */
    private static final int SETTLES = 40;
    /** The same after a long cut: whoever stands still is soon heard as before, and whoever goes on is late until they rest. */
    private static final int FEWER = 10;
    /** Metres. What is corrected by more than this was taken somewhere else, and is seen there at once. */
    private static final float APART = 3;
    /** Metres or radians that a mover may be off its way, for the rounding. */
    private static final float ROUND = 2e-3f;

    /** Where something is: metres from home, and radians. */
    private static final class Pose {
        final Vector3f offset = new Vector3f();
        float turn;

        /** x, y, z and the turn. */
        float get(int n) {
            return n == 3 ? turn : offset.get(n);
        }

        void set(int n, float value) {
            if (n == 3) turn = value;
            else offset.setComponent(n, value);
        }
    }

    /** A way that begins and ends smoothly, as {@link MovingPart#smooth}, worked out from how far something is after each tick. */
    private static final class Glide {
        /** Since it began. */
        int ticks;
        /** How many ticks it takes, or 0 while that is not known, and how far it goes. */
        float all, whole;
        /** How far it is now, in metres or radians. */
        float gone;

        /** It is {@code now} from where it began, and was {@code before} until the last tick. */
        void read(float now, float before) {
            gone = now;
            double k = ++ticks, j = k - 1, was = all;
            // Both are whole * (3 (k / all)² - 2 (k / all)³), so one divided by the other only leaves how many ticks it takes.
            double length = 2 * (k * k * k * before - j * j * j * now) / (3 * (k * k * before - j * j * now));
            // One that began again in the middle is another one.
            boolean good = ticks > 1 && Double.isFinite(length) && length > k - 1 && length < 1e5 && !(ticks > 8 && Math.abs(length - was) > 0.1 * length);
            all = good ? (float) length : 0;
            if (good) whole = now / MovingPart.smooth(Math.min(1, ticks / all));
        }

        /** Whether it can say more. */
        boolean known() {
            return all > 0 || ticks < 3 || gone < ROUND;
        }

        /** How much further it is some ticks later. */
        float then(int later) {
            if (gone < 1e-5f) return 0;
            float t = (float) (ticks + later);
            // One tick is not enough to know, but they all begin like this.
            return all == 0 ? gone * (t * t / (ticks * ticks) - 1) : whole * MovingPart.smooth(Math.min(1, t / all)) - gone;
        }
    }

    private static final class Track {
        final MovingPart part;
        final Group group;
        /** x, y, z and the turn of each tick, from home, round and round. */
        final float[] way = new float[KEPT * 4];
        /** Where it was in the last news on its own, how far it went since the ones before and how much more that was than before. The turn is the last of each four. */
        final float[] was = new float[4], step = new float[4], more = new float[4], goes = new float[4];
        /** Where it was when it began to move, and its way since then when a script takes it. */
        final float[] from = new float[4];
        final Glide path = new Glide(), spin = new Glide();
        /** Whether it stood still before that, ticks since the last news, and news without a move. */
        boolean stood;
        int later, quiet;
        /** On the way of its mover, from 0 to 1, or not a number when a script moves it too. */
        float progress = Float.NaN, now;
        boolean moves, back, returns;
        /** Which way its mover takes it at the tick that the parts are at, and the ticks when that changes and changes again, or 0. */
        boolean leaves;
        int change, again;
        /** It changed in the ticks that the server did not say yet, so it moves although it stood still. */
        boolean begins;
        /** What scripts do with it, as the news said and as it is at the tick that the parts are at, while {@link #slides}. Then {@link #now} is where its mover rests. */
        final Slide shifts = new Slide(), spins = new Slide();
        boolean slides;
        /** Where it is seen, where the others see it, and what is still left of the last corrections. */
        final Pose shown = new Pose(), late = new Pose(), slip = new Pose();
        /** Each second: how fast it is seen to go, and how much of that is of the corrections. */
        final Pose speed = new Pose(), slipping = new Pose();

        Track(MovingPart part, Group group) {
            this.part = part;
            this.group = group;
        }

        void keep(int tick, Vector3f offset, float turn) {
            int at = Math.floorMod(tick, KEPT) * 4;
            way[at] = offset.x;
            way[at + 1] = offset.y;
            way[at + 2] = offset.z;
            way[at + 3] = turn;
        }

        boolean moved(int tick) {
            int a = Math.floorMod(tick, KEPT) * 4, b = Math.floorMod(tick - 1, KEPT) * 4;
            return way[a] != way[b] || way[a + 1] != way[b + 1] || way[a + 2] != way[b + 2] || way[a + 3] != way[b + 3];
        }

        void at(float tick, Pose out) {
            int first = (int) Math.floor(tick), a = Math.floorMod(first, KEPT) * 4, b = Math.floorMod(first + 1, KEPT) * 4;
            float t = tick - first;
            if (t == 0) b = a;
            out.offset.set(way[a] + (way[b] - way[a]) * t, way[a + 1] + (way[b + 1] - way[a + 1]) * t, way[a + 2] + (way[b + 2] - way[a + 2]) * t);
            out.turn = way[a + 3] + (way[b + 3] - way[a + 3]) * t;
        }
    }

    /** What moves together. */
    private static final class Group {
        final List<Track> tracks = new ArrayList<>();
        /** Whether the hero is near, and from 0 to 1 how much ahead of the others it is seen. */
        boolean near;
        float share;
    }

    private final PhysicsWorld world;
    private final List<Group> groups = new ArrayList<>();
    private final Map<Integer, Track> tracks = new HashMap<>();
    private final List<Track> all = new ArrayList<>();
    /** Who may be taken along. */
    private final List<Body> crowd = new ArrayList<>();
    private final Vector3f shift = new Vector3f(), to = new Vector3f(), stood = new Vector3f();
    /** Ticks, which are counted by the news: of the last ones, of the one that will hear the last command, and the one that the parts are at now. */
    private int news, last, at;
    /** Commands that the server had not heard, and how many of those are heard together with others, so that nothing moves in between. */
    private int waiting, together;
    /** News in a row in which they are heard at quite another time. */
    private int astray;
    /** How many ticks that was at the beginning, and whether a command was given since the last news. */
    private float worst;
    private boolean stepped;
    /** How many ticks later than believed the commands seem to be heard. */
    private float later;
    /** The ticks that the hero and the others are seen at. */
    private float ahead, late, beat, rate = 30;
    /** Whether the last tick moved the hero. */
    private boolean begun, dirty, taken;

    /** {@code parts} are all those of the world. */
    public PartsAhead(PhysicsWorld world, List<MovingPart> parts) {
        this.world = world;
        for (MovingPart root : parts) {
            if (root.parent != null) continue;
            Group group = new Group();
            for (MovingPart part : root.family) {
                Track track = new Track(part, group);
                group.tracks.add(track);
                tracks.put(part.id, track);
            }
            groups.add(group);
        }
        for (MovingPart part : parts) all.add(tracks.get(part.id));
    }

    /** The server said where they are, and all of them are there. {@code waiting} commands of this player were not heard yet, and come again after this. */
    public void news(int waiting, Body body) {
        news++;
        at = news;
        this.waiting = waiting;
        if (!begun) {
            begun = true;
            last = news + waiting;
            ahead = last;
            late = news;
        }
        // The line brings the commands in heaps, but the place where they are heard hardly changes.
        float error = news + waiting - last;
        // News that come one after another at once, after a long cut, are from when nobody heard this player. And then the match hears two commands in each tick until
        // it has none left, so it is not another line while there are fewer each time.
        if (stepped) {
            astray = Math.abs(error) > 2 ? astray + 1 : 0;
            if (astray == 1) worst = Math.abs(error);
            if (astray > (Math.abs(error) > PAST ? FEWER : SETTLES) && Math.abs(error) < worst * 0.75f) {
                astray = 1;
                worst = Math.abs(error);
            }
        }
        // At the beginning, or when the line is another one, they are heard at another time from now on.
        if (news < SETTLES || astray > (Math.abs(error) > PAST ? FEWER : SETTLES) || error < -PAST) {
            last = news + waiting;
            later = astray = 0;
        }
        // After a cut many news come at once, and say little.
        else if (stepped && Math.abs(error) < 8) later += (Math.clamp(error, -1.5f, 1.5f) - later) * BELIEVE;
        if (Math.abs(later) > 0.75f) {
            last += Math.round(later);
            later -= Math.round(later);
        }
        last = Math.clamp(last, news + (waiting > 0 ? 1 : 0), news + KEPT - PAST - 2);
        together = Math.max(0, waiting - (last - news));
        stepped = false;
        for (int i = 0; i < all.size(); i++) read(all.get(i));
        for (int i = 0; i < groups.size(); i++) {
            Group group = groups.get(i);
            group.near = false;
            for (int k = 0; k < group.tracks.size(); k++) {
                Track track = group.tracks.get(k);
                float[] v = track.step;
                float reach = NEAR + NEARER * ((float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]) + Math.abs(v[3]) * 3);
                group.near = group.near || track.part.far(body) < reach;
            }
        }
        dirty = true;
    }

    private void read(Track track) {
        MovingPart part = track.part;
        part.unravel();
        track.keep(news, part.offset, part.turn);
        float[] was = track.was, step = track.step;
        boolean moved = false;
        for (int i = 0; i < 4; i++) {
            float value = i == 3 ? part.localTurn : part.local.get(i), gone = news == 1 ? 0 : value - was[i];
            track.more[i] = gone - step[i];
            step[i] = gone;
            was[i] = value;
            // Less than this is only the rounding of what carries it.
            moved |= Math.abs(gone) > 2e-5f;
        }
        if (track.quiet > 1 || !moved && news > 1) {
            track.stood = true;
            track.path.ticks = track.spin.ticks = 0;
            for (int i = 0; i < 4; i++) track.from[i] = was[i] - step[i];
        }
        track.quiet = moved ? 0 : track.quiet + 1;
        // Where it turns round it hardly moves.
        track.moves = moved || track.moves && part.mover.loop && track.quiet < 3 && (track.progress == 0 || track.progress == 1);
        if (moved) follow(track);
        float before = track.progress;
        track.progress = Float.NaN;
        if (!moved && Float.isNaN(before) && part.change == 0) return;
        Mover mover = part.mover;
        float length = mover.moveX * mover.moveX + mover.moveY * mover.moveY + mover.moveZ * mover.moveZ;
        double turn = Math.toRadians(mover.turn), smooth = length > 1e-4f ? (part.local.x * mover.moveX + part.local.y * mover.moveY + part.local.z * mover.moveZ) / (double) length : turn != 0 ? part.localTurn / turn : 0;
        float progress = MovingPart.rough(smooth);
        if (part.way(progress).distance(part.local) > ROUND || Math.abs(part.turned(progress) - part.localTurn) > ROUND) return;
        track.progress = progress;
        if (!moved) return;
        if (!Float.isNaN(before) && before != progress) track.back = progress < before;
        if (mover.loop && progress == 1) track.back = true;
        if (mover.loop && progress == 0) track.back = false;
    }

    private static void follow(Track track) {
        float[] was = track.was, step = track.step, from = track.from;
        float x = was[0] - from[0], y = was[1] - from[1], z = was[2] - from[2], bx = x - step[0], by = y - step[1], bz = z - step[2];
        track.path.read((float) Math.sqrt(x * x + y * y + z * z), (float) Math.sqrt(bx * bx + by * by + bz * bz));
        track.spin.read(Math.abs(was[3] - from[3]), Math.abs(was[3] - from[3] - step[3]));
    }

    /** The hero is where the server says, and the commands that it did not hear come now. */
    public void begin(Body body, float seconds) {
        for (int i = 0; i < all.size(); i++) {
            Track track = all.get(i);
            track.now = track.progress;
            track.returns = track.back;
            track.later = 0;
            track.leaves = track.part.goes;
            track.change = track.part.change == 0 ? 0 : news + track.part.change;
            track.again = track.part.again == 0 ? 0 : news + track.part.again;
            track.begins = false;
            script(track);
            System.arraycopy(track.step, 0, track.goes, 0, 4);
        }
        // Those that are late, while the match goes on without them.
        for (int i = last - news - waiting; i > 0; i--) tick(body, seconds);
    }

    /** Whether the way that a script gives it is known, and how far on it the news say that it is. */
    private void script(Track track) {
        MovingPart part = track.part;
        track.slides = false;
        if (part.shift == null) return;
        float rests = part.goes ? 1 : 0;
        Vector3f way = part.way(rests);
        float x = part.local.x - way.x, y = part.local.y - way.y, z = part.local.z - way.z, turn = part.localTurn - part.turned(rests);
        if (!ready(track.shifts, part.shift, part.begins(false), x, y, z) || !ready(track.spins, part.spin, part.begins(true), turn, 0, 0)) return;
        track.slides = true;
        track.now = rests;
        track.returns = !part.goes;
    }

    private boolean ready(Slide slide, Slide said, int ticks, float x, float y, float z) {
        slide.set(said);
        if (!said.told) {
            // Nothing was said of it, so it stays where it is.
            slide.from.set(x, y, z);
            slide.to.set(x, y, z);
            slide.progress = 1;
        } else if (!slide.find(x, y, z)) return false;
        for (int i = 0; i < slide.next.size(); i++) {
            Slide.Next next = slide.next.get(i);
            slide.next.set(i, new Slide.Next(news + Math.max(1, ticks) + next.tick(), next.to(), next.seconds()));
        }
        return true;
    }

    /** One command was done. {@code body} is who may be taken along, or null. */
    public void step(Body body, float seconds) {
        if (waiting > 0) {
            waiting--;
            if (together > 0) together--;
            else tick(body, seconds);
            return;
        }
        last++;
        stepped = true;
        beat = 0;
        // Without news for so long nobody knows.
        if (last - news < KEPT - PAST - 1) tick(body, seconds);
        else last--;
        dirty = true;
    }

    /** Adds how far the last tick took the hero. */
    public void took(Body body, Vector3f sum) {
        if (taken) sum.add(body.position).sub(stood);
    }

    private void tick(Body body, float seconds) {
        at++;
        if (body != null) stood.set(body.position);
        crowd.clear();
        if (body != null) crowd.add(body);
        crowd.addAll(world.crowd);
        for (int i = 0; i < all.size(); i++) {
            Track track = all.get(i);
            if (track.change != 0 && at >= track.change) {
                track.leaves = !track.leaves;
                track.change = track.again;
                track.again = 0;
                track.begins = true;
            }
            if (track.slides) track.begins |= track.shifts.begin(at) | track.spins.begin(at) | track.shifts.progress < 1 | track.spins.progress < 1;
            if ((track.moves || track.begins) && (track.group.near || track.group.share > 0)) go(track, seconds);
        }
        for (int i = 0; i < all.size(); i++) if (all.get(i).group.near || all.get(i).group.share > 0) all.get(i).keep(at, all.get(i).part.offset, all.get(i).part.turn);
        taken = body != null && !stood.equals(body.position);
    }

    private void go(Track track, float seconds) {
        MovingPart part = track.part;
        if (track.slides) {
            // Its mover may be told to go meanwhile.
            track.returns = !track.leaves;
            track.now = part.go(world, track.now, track.returns, track.shifts.now(), track.spins.now().x, seconds, crowd);
            track.shifts.go(part, world, track.shifts, track.spins, part.way(track.now), part.turned(track.now), seconds, crowd);
            track.spins.go(part, world, track.shifts, track.spins, part.way(track.now), part.turned(track.now), seconds, crowd);
            return;
        }
        if (!Float.isNaN(track.now)) {
            if (!part.mover.loop || !track.leaves) track.returns = !track.leaves;
            else if (track.now >= 1) track.returns = true;
            else if (track.now <= 0) track.returns = false;
            track.now = part.go(world, track.now, track.returns, shift.zero(), 0, seconds, crowd);
            return;
        }
        // A script left it somewhere else, and its mover did not take it from there yet.
        if (!track.moves) return;
        float x = part.local.x, y = part.local.y, z = part.local.z, turn = part.localTurn;
        if (track.stood && track.path.known() && track.spin.known()) {
            float[] was = track.was, from = track.from;
            track.later++;
            float far = track.path.gone < 1e-5f ? 0 : track.path.then(track.later) / track.path.gone;
            to.set(was[0] + (was[0] - from[0]) * far, was[1] + (was[1] - from[1]) * far, was[2] + (was[2] - from[2]) * far);
            go(part, x, y, z, turn, was[3] + Math.signum(was[3] - from[3]) * track.spin.then(track.later));
            return;
        }
        // As it was going, until it would turn round.
        float[] goes = track.goes, step = track.step;
        float same = 0;
        for (int i = 0; i < 4; i++) {
            goes[i] += track.more[i];
            same += goes[i] * step[i];
        }
        if (same <= 0) {
            java.util.Arrays.fill(goes, 0);
            return;
        }
        to.set(x + goes[0], y + goes[1], z + goes[2]);
        go(part, x, y, z, turn, turn + goes[3]);
    }

    /** From one place to {@link #to}, in steps as small as those of the match. */
    private void go(MovingPart part, float x, float y, float z, float turn, float turned) {
        float dx = to.x - x, dy = to.y - y, dz = to.z - z;
        int steps = MovingPart.steps((float) Math.sqrt(dx * dx + dy * dy + dz * dz) + Math.abs(turned - turn) * part.reach());
        for (int i = 1; i <= steps; i++) {
            float share = (float) i / steps;
            if (!part.move(world, to.set(x + dx * share, y + dy * share, z + dz * share), turn + (turned - turn) * share, crowd)) return;
        }
    }

    // ---- What is seen ----

    /** Time goes by on the screen. The others are seen {@code behind} ticks before the last news. */
    public void frame(float seconds, float ticks, float behind) {
        if (!begun) return;
        rate = seconds > 0 ? ticks / seconds : rate;
        float soft = (float) Math.exp(-SPRING * seconds);
        beat += ticks;
        late = news - behind;
        // Between the last two commands, so that they go smoothly while the hero is on them too.
        float goal = last - 1 + Math.min(1, beat);
        ahead += ticks;
        ahead += Math.abs(goal - ahead) > 8 ? goal - ahead : (goal - ahead) * Math.min(1, 4 * seconds);
        for (int i = 0; i < groups.size(); i++) {
            Group group = groups.get(i);
            if (!group.near && group.share == 0) continue;
            group.share = Math.clamp(group.share + (group.near ? seconds : -seconds) / CATCH_UP, 0, 1);
            for (int k = 0; k < group.tracks.size(); k++) {
                Track track = group.tracks.get(k);
                Pose slip = track.slip, slipping = track.slipping;
                for (int n = 0; n < 4; n++) {
                    if (group.share == 0) {
                        slip.set(n, 0);
                        slipping.set(n, 0);
                    }
                    float x = slip.get(n), v = slipping.get(n), both = (v + SPRING * x) * seconds;
                    slip.set(n, (x + both) * soft);
                    slipping.set(n, (v - SPRING * both) * soft);
                }
                track.at(late(), track.late);
                see(track);
            }
        }
    }

    /** The place on its way for the moment that it is seen at. */
    private float moment(Group group) {
        return Math.min(late() + (ahead - late()) * group.share, last);
    }

    /** The others stop where the news end. */
    private float late() {
        return Math.clamp(late, news - PAST + 1, news);
    }

    private void see(Track track) {
        track.at(moment(track.group), track.shown);
        track.at(moment(track.group) - 1, track.speed);
        for (int n = 0; n < 4; n++) {
            float pose = track.shown.get(n);
            track.speed.set(n, (pose - track.speed.get(n)) * rate + track.slipping.get(n));
            track.shown.set(n, pose + track.slip.get(n));
        }
    }

    /** After news or a command: whatever was thought before is still seen for a moment. */
    private void settle() {
        if (!dirty) return;
        dirty = false;
        for (int i = 0; i < groups.size(); i++) {
            Group group = groups.get(i);
            if (group.share == 0) continue;
            for (int k = 0; k < group.tracks.size(); k++) {
                Track track = group.tracks.get(k);
                Pose slip = track.slip, slipping = track.slipping;
                track.at(late(), track.late);
                track.at(moment(group), slip);
                track.at(moment(group) - 1, slipping);
                for (int n = 0; n < 4; n++) {
                    float pose = slip.get(n);
                    slipping.set(n, track.speed.get(n) - (pose - slipping.get(n)) * rate);
                    slip.set(n, track.shown.get(n) - pose);
                }
                if (slip.offset.length() < APART) continue;
                for (int n = 0; n < 4; n++) {
                    slip.set(n, 0);
                    slipping.set(n, 0);
                }
                see(track);
            }
        }
    }

    /** The one that carries the hero, or null. {@code lag} is from where they are in the prediction to where they are seen, which is on the part that is seen. */
    public Object under(Body body, Vector3f lag) {
        settle();
        Track on = null;
        for (int i = 0; i < all.size() && on == null; i++) {
            Track track = all.get(i);
            // An edge that turns may come under somebody again and again without taking them anywhere.
            if (track.group.share > 0 && (taken || !track.moved(at)) && track.part.holds(body.position.x, body.position.y, body.position.z, body.width / 2, track.part.offset, track.part.turn)) on = track;
        }
        carried(on, body.position.x, body.position.y, body.position.z, false, lag);
        return on;
    }

    /** The same for somebody or something else, {@code half} metres to each side, and from where it is seen without this class. */
    public Object under(EntityState late, float half, Vector3f lag) {
        settle();
        Track on = null;
        for (int i = 0; i < all.size() && on == null; i++) {
            Track track = all.get(i);
            if (track.group.share > 0 && track.part.holds(late.x(), late.y(), late.z(), half, track.late.offset, track.late.turn)) on = track;
        }
        carried(on, late.x(), late.y(), late.z(), true, lag);
        return on;
    }

    /** How far something on a part is taken from the place where the others see it, or from where the prediction has it, to where the part is seen. */
    private static Vector3f carried(Track on, float x, float y, float z, boolean late, Vector3f out) {
        if (on == null) return out.zero();
        Vector3f home = on.part.home, from = late ? on.late.offset : on.part.offset;
        out.set(x - from.x - home.x, 0, z - from.z - home.z).rotateY(on.shown.turn - (late ? on.late.turn : on.part.turn));
        return out.add(home.x + on.shown.offset.x - x, on.shown.offset.y - from.y, home.z + on.shown.offset.z - z);
    }

    /** Where one of them is seen. */
    public EntityState seen(EntityState state) {
        settle();
        Track track = tracks.get(state.id());
        if (track == null || track.group.share == 0) return state;
        Vector3f home = track.part.home, offset = track.shown.offset;
        return new EntityState(state.id(), state.type(), home.x + offset.x, home.y + offset.y, home.z + offset.z, track.shown.turn, state.verticalSpeed(), state.animation(), state.animationStart(), state.health());
    }
}
