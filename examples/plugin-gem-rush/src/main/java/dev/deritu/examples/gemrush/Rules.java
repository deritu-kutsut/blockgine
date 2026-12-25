package dev.deritu.examples.gemrush;

import dev.deritu.blockgine.core.SaveStore;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.NetGame;
import dev.deritu.blockgine.physics.Body;
import dev.deritu.blockgine.physics.Box;
import dev.deritu.blockgine.physics.PhysicsWorld;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.joml.Vector3f;

/** Who carries, who scores and what hits them. Only the server runs it: the clients see its entities, stats and events. */
final class Rules implements NetGame {
    /** The stat {@code phase}. The stat {@code time} has the seconds left of each one. */
    static final int READY = 0, PLAY = 1, RESULTS = 2;
    static final int MAX_PLAYERS = 8;
    /** Button to begin the next round without waiting. */
    static final int AGAIN = 2;
    static final float ROUND_SECONDS = 90, READY_SECONDS = 3, RESULTS_SECONDS = 12;
    static final float BOULDER_RADIUS = 0.9f;
    /** The ids of the players are below 500. */
    static final int SWEEPER = 500, FIRST_BOULDER = 501, FIRST_GEM = 1000;

    private static final String SAVE = "best";
    /** Time to read the results, before anybody can skip them. */
    private static final float RESULTS_LEAST = 2;
    private static final float GEM_EVERY = 0.7f, GEM_REACH = 0.95f, DASH_REACH = 1.05f, SAFE_SECONDS = 1.5f, WARNING_SECONDS = 1.3f;

    /** What is saved, on the computer that hosts. */
    record Best(int score) {}

    private static final class Player {
        final int slot;
        final String name;
        final Motion motion = new Motion();
        int score;
        /** Seconds during which nothing hits it again. */
        float safe;

        Player(int slot, String name) {
            this.slot = slot;
            this.name = name;
        }
    }

    private static final class Gem {
        final Body body = new Body(0.4f, 0.4f);
        /** Nobody can take back in the air what has just been knocked out of their hands. */
        float wait;
    }

    private static final class Boulder {
        final int lane;
        final float speed;
        float wait = WARNING_SECONDS, way;

        Boulder(int lane, float speed) {
            this.lane = lane;
            this.speed = speed;
        }

        float x() {
            return Arena.LANES.get(lane).x() + Arena.LANES.get(lane).dirX() * way;
        }

        float z() {
            return Arena.LANES.get(lane).z() + Arena.LANES.get(lane).dirZ() * way;
        }
    }

    private final SaveStore saves;
    private final Random random;
    private final PhysicsWorld world = Arena.world();
    private final Map<Integer, Player> players = new LinkedHashMap<>();
    private final Map<Integer, Gem> gems = new LinkedHashMap<>();
    private final Map<Integer, Boulder> boulders = new LinkedHashMap<>();
    private final List<GameEvent> events = new ArrayList<>();
    private int phase, round, best, nextGem = FIRST_GEM, nextBoulder;
    private float left, untilGem, untilBoulder, angle, turning;
    private boolean alone, skip;

    Rules(SaveStore saves, Random random) {
        this.saves = saves;
        this.random = random;
        Best saved = saves.load(SAVE, Best.class);
        best = saved == null ? 0 : Math.max(0, saved.score);
        prepare();
    }

    /** Carrying more at once is worth much more, and that is why people take risks. */
    static int points(int gems) {
        return gems * (gems + 1) / 2;
    }

    @Override
    public int maxPlayers() {
        return MAX_PLAYERS;
    }

    @Override
    public void join(int id, String name) {
        int slot = 0;
        while (used(slot)) slot++;
        Player player = new Player(slot, name);
        players.put(id, player);
        world.add(player.motion.body);
        start(player);
        // The record is for those who play the whole round without help.
        alone = players.size() == 1 && phase == READY;
        event("joined", id, player.motion.body.position, 0);
    }

    private boolean used(int slot) {
        return players.values().stream().anyMatch(player -> player.slot == slot);
    }

    private static void start(Player player) {
        // Three places away from the previous one, so that a few players are not all together.
        double around = Math.PI * 2 * (player.slot * 3 % MAX_PLAYERS) / MAX_PLAYERS;
        player.motion.place((float) Math.sin(around) * 1.35f, (float) Math.cos(around) * 1.35f);
        player.motion.yaw = (float) around;
        player.safe = 0;
    }

    @Override
    public void leave(int id) {
        Player player = players.remove(id);
        if (player == null) return;
        drop(player);
        world.remove(player.motion.body);
        if (players.isEmpty()) prepare();
    }

    @Override
    public void input(int id, InputCommand command, float seconds) {
        Player player = players.get(id);
        if (player == null) return;
        if (player.motion.step(world, command, seconds)) event("dash", id, player.motion.body.position, 0);
        if (phase == RESULTS && left < RESULTS_SECONDS - RESULTS_LEAST && command.button(AGAIN)) skip = true;
    }

    @Override
    public void tick(float seconds) {
        // An empty arena waits.
        if (players.isEmpty()) return;
        world.step(seconds);
        for (Player player : players.values()) player.safe = Math.max(0, player.safe - seconds);
        dashes();
        left = Math.max(0, left - seconds);
        switch (phase) {
            case READY -> {
                if (left == 0) begin();
            }
            case PLAY -> {
                hazards(seconds);
                gems(seconds);
                if (left == 0) finish();
            }
            default -> {
                if (left == 0 || skip) prepare();
            }
        }
    }

    private void prepare() {
        phase = READY;
        left = READY_SECONDS;
        round++;
        skip = false;
        angle = turning = 0;
        clear();
        for (Player player : players.values()) {
            player.score = 0;
            start(player);
        }
    }

    private void begin() {
        phase = PLAY;
        left = ROUND_SECONDS;
        alone = players.size() == 1;
        untilBoulder = 4;
        for (int i = 0; i < 6; i++) newGem();
        event("go", 0, new Vector3f(), round);
    }

    private void finish() {
        phase = RESULTS;
        left = RESULTS_SECONDS;
        turning = 0;
        clear();
        int winner = 0, top = -1;
        for (Map.Entry<Integer, Player> entry : players.entrySet()) {
            entry.getValue().motion.load = 0;
            if (entry.getValue().score <= top) continue;
            winner = entry.getKey();
            top = entry.getValue().score;
        }
        event("over", winner, new Vector3f(), top);
        if (!alone || top <= best) return;
        best = top;
        event("record", winner, new Vector3f(), best);
        // The match does not wait for the disk, nor ends when it is full.
        saves.saveLater(SAVE, new Best(best));
    }

    private void clear() {
        gems.values().forEach(gem -> world.remove(gem.body));
        gems.clear();
        boulders.clear();
    }

    /** From 0 to 1: everything gets faster towards the end. */
    private float late() {
        return 1 - left / ROUND_SECONDS;
    }

    private void hazards(float seconds) {
        turning = (0.75f + 0.6f * late()) * (round % 2 == 0 ? -1 : 1);
        angle = (float) Math.IEEEremainder(angle + turning * seconds, Math.PI * 2);
        Box one = Arena.arm(angle), other = Arena.arm(angle + (float) Math.PI);
        players.forEach((id, player) -> {
            Box box = player.motion.body.box();
            if (!one.overlaps(box) && !other.overlaps(box)) return;
            // Along with the arm and a little outwards.
            Vector3f at = player.motion.body.position;
            float way = Math.signum(turning);
            hit(id, player, at.z * way + at.x * 0.5f, -at.x * way + at.z * 0.5f);
        });

        if ((untilBoulder -= seconds) <= 0) newBoulder();
        boulders.values().removeIf(boulder -> boulder.way >= Arena.LANES.get(boulder.lane).length());
        for (Boulder boulder : boulders.values()) {
            if ((boulder.wait -= seconds) > 0) continue;
            boulder.way += boulder.speed * seconds;
            Arena.Lane lane = Arena.LANES.get(boulder.lane);
            players.forEach((id, player) -> {
                Vector3f at = player.motion.body.position;
                float x = at.x - boulder.x(), z = at.z - boulder.z();
                if (Math.hypot(x, z) < BOULDER_RADIUS + player.motion.body.width / 2) hit(id, player, lane.dirX() + x, lane.dirZ() + z);
            });
        }
    }

    private void newBoulder() {
        untilBoulder = 3.4f - 1.7f * late();
        int lane = random.nextInt(Arena.LANES.size());
        // Two in the same line would go through each other.
        if (boulders.values().stream().anyMatch(other -> other.lane / 2 == lane / 2)) return;
        Boulder boulder = new Boulder(lane, 8 + 4 * late());
        int id = FIRST_BOULDER + nextBoulder++ % (FIRST_GEM - FIRST_BOULDER);
        boulders.put(id, boulder);
        event("boulder", id, new Vector3f(boulder.x(), 0, boulder.z()), 0);
    }

    private void dashes() {
        players.forEach((id, player) -> {
            if (player.motion.dash == 0) return;
            Vector3f at = player.motion.body.position;
            players.forEach((otherId, other) -> {
                Vector3f to = other.motion.body.position;
                if (other == player || at.distance(to) > DASH_REACH) return;
                hit(otherId, other, (float) Math.sin(player.motion.yaw), (float) Math.cos(player.motion.yaw));
            });
        });
    }

    private void hit(int id, Player player, float x, float z) {
        if (player.safe > 0) return;
        event("hit", id, player.motion.body.position, player.motion.load);
        drop(player);
        player.motion.knock(x, z);
        player.safe = SAFE_SECONDS;
    }

    private void drop(Player player) {
        for (; player.motion.load > 0; player.motion.load--) {
            Gem gem = add(player.motion.body.position.x, 0.6f, player.motion.body.position.z);
            double way = random.nextDouble() * Math.PI * 2;
            float speed = 3 + random.nextFloat() * 3;
            gem.body.velocity.set((float) Math.sin(way) * speed, 5 + random.nextFloat() * 2, (float) Math.cos(way) * speed);
            gem.wait = 0.6f;
        }
    }

    private Gem add(float x, float y, float z) {
        Gem gem = new Gem();
        gem.body.solid = false;
        gem.body.position.set(x, y, z);
        world.add(gem.body);
        gems.put(nextGem++, gem);
        return gem;
    }

    /** Falls from above on a free place, away from the base. */
    private void newGem() {
        for (int i = 0; i < 20; i++) {
            float x = (random.nextFloat() * 2 - 1) * (Arena.HALF_X - 0.8f), z = (random.nextFloat() * 2 - 1) * (Arena.HALF_Z - 0.8f);
            Box room = Box.centered(x, 0, z, 1, 1, 1);
            if (Math.hypot(x, z) < Arena.ARM_FROM + 0.8f || Arena.OBSTACLES.stream().anyMatch(room::overlaps)) continue;
            add(x, 5, z);
            return;
        }
    }

    private void gems(float seconds) {
        if ((untilGem -= seconds) <= 0) {
            untilGem = GEM_EVERY;
            if (gems.size() < 8 + 2 * players.size()) newGem();
        }
        gems.values().removeIf(gem -> {
            gem.wait -= seconds;
            if (gem.body.onGround) gem.body.velocity.mul(0.8f, 1, 0.8f);
            return gem.wait <= 0 && gem.body.position.y < 1 && taken(gem);
        });
        players.forEach((id, player) -> {
            Vector3f at = player.motion.body.position;
            if (player.motion.load == 0 || Math.hypot(at.x, at.z) > Arena.BASE) return;
            int points = points(player.motion.load);
            player.score += points;
            player.motion.load = 0;
            event("scored", id, at, points);
        });
    }

    /** The closest one who can takes it. */
    private boolean taken(Gem gem) {
        int who = 0;
        float closest = GEM_REACH;
        for (Map.Entry<Integer, Player> entry : players.entrySet()) {
            Motion motion = entry.getValue().motion;
            float away = (float) Math.hypot(motion.body.position.x - gem.body.position.x, motion.body.position.z - gem.body.position.z);
            if (motion.stun > 0 || motion.load >= Motion.MAX_LOAD || away >= closest) continue;
            who = entry.getKey();
            closest = away;
        }
        if (who == 0) return false;
        Motion motion = players.get(who).motion;
        motion.load++;
        world.remove(gem.body);
        event("pickup", who, gem.body.position, motion.load);
        return true;
    }

    private void event(String name, int entity, Vector3f at, float amount) {
        events.add(new GameEvent(name, entity, at.x, at.y, at.z, amount));
    }

    /**
     * The speed of a hazard goes in {@code verticalSpeed}: turns of the sweeper in radians and metres of a boulder, so that
     * the view can draw it where it is now. The gems that a player carries go in {@code health}.
     */
    @Override
    public List<EntityState> entities() {
        List<EntityState> all = new ArrayList<>();
        all.add(new EntityState(SWEEPER, "sweeper", 0, 0, 0, angle, turning, "", 0, 0));
        boulders.forEach((id, b) -> {
            Arena.Lane lane = Arena.LANES.get(b.lane);
            all.add(new EntityState(id, "boulder", b.x(), 0, b.z(), (float) Math.atan2(lane.dirX(), lane.dirZ()), b.wait > 0 ? 0 : b.speed, b.wait > 0 ? "warning" : "rolling", 0, 0));
        });
        gems.forEach((id, gem) -> all.add(new EntityState(id, "gem", gem.body.position.x, gem.body.position.y, gem.body.position.z, 0, 0, "", 0, 0)));
        players.forEach((id, player) -> {
            Motion m = player.motion;
            String doing = m.stun > 0 ? "stunned" : m.dash > 0 ? "dashing" : player.safe > 0 ? "safe" : "";
            // The name is not a number, so it travels in the type, which is sent once.
            all.add(new EntityState(id, "player:" + player.slot + ":" + player.name, m.body.position.x, m.body.position.y, m.body.position.z, m.yaw, 0, doing, 0, m.load));
        });
        return all;
    }

    @Override
    public Map<String, Float> stats(int id) {
        Map<String, Float> stats = new HashMap<>();
        stats.put("phase", (float) phase);
        stats.put("time", left);
        stats.put("best", (float) best);
        players.forEach((other, player) -> stats.put("score:" + other, (float) player.score));
        Player player = players.get(id);
        if (player != null) player.motion.write(stats);
        return stats;
    }

    @Override
    public List<GameEvent> drainEvents() {
        List<GameEvent> all = List.copyOf(events);
        events.clear();
        return all;
    }
}
