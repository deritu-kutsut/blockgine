package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.minecraft.MobFiles;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.GameServer;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.LocalConnection;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The enemies that a game makes: what a file may say, what they are in a level, and how they fight. */
class OwnFoesTest {
    private static final float STEP = 1 / 30f;
    private static final SceneSerializer SERIALIZER = Level.serializer();
    private static final Gson GSON = new GsonBuilder().registerTypeAdapterFactory(new Moment.Reader()).create();
    @TempDir
    Path folder;
    private CrystalDepthsGame game;
    private Progress saved;
    private final List<GameEvent> events = new ArrayList<>();
    private int sequence;

    private static GameFoe.Attack attack(Move move, float damage, float windup, float rest) {
        GameFoe.Attack attack = new GameFoe.Attack();
        attack.kind = move.animation;
        attack.damage = damage;
        attack.windup = windup;
        attack.rest = rest;
        attack.range = move.close() ? 3 : 10;
        return attack;
    }

    private static GameFoe kind(String name, Consumer<GameFoe> fill, GameFoe.Attack... attacks) {
        GameFoe foe = new Scene().create(name).add(new GameFoe());
        foe.name = name;
        foe.moves.addAll(Arrays.asList(attacks));
        fill.accept(foe);
        return foe;
    }

    private static GameFoe.Phase phase(float below, String signal, String text) {
        GameFoe.Phase phase = new GameFoe.Phase();
        phase.below = below;
        phase.signal = signal;
        phase.text = text;
        return phase;
    }

    private static <T extends Component> T put(Scene level, String name, float x, float z, T component) {
        Entity entity = level.create(name);
        entity.transform.position.set(x, 0, z);
        return entity.add(component);
    }

    private static Foe place(Scene level, String kind, float x, float z) {
        Foe foe = put(level, "placed", x, z, new Foe());
        foe.kind = kind;
        return foe;
    }

    /** The level as it is played, through its text as in a match. */
    private static Scene played(Scene level, GameFoe... foes) {
        return SERIALIZER.read(OwnFoes.play(SERIALIZER, SERIALIZER.write(level), List.of(foes), model -> { throw new IllegalArgumentException("no models here"); }));
    }

    private void start(Scene level, GameFoe... foes) {
        start(played(level, foes), new Progress());
    }

    private void start(Scene played, Progress progress) {
        events.clear();
        game = new CrystalDepthsGame(played, "file", progress, p -> saved = read(write(p)));
        game.join(1, "Ana");
    }

    private static String write(Progress progress) {
        return GSON.toJson(progress);
    }

    private static Progress read(String text) {
        return GSON.fromJson(text, Progress.class);
    }

    private void tick(float x, float z, float aim, int buttons) {
        game.input(1, new InputCommand(++sequence, x, z, aim, buttons), STEP);
        game.tick(STEP);
        events.addAll(game.drainEvents());
    }

    private void rest(float seconds) {
        for (int i = 0; i < seconds / STEP; i++) tick(0, 0, 0, 0);
    }

    private EntityState me() {
        return game.entities().stream().filter(e -> e.id() == 1).findFirst().orElseThrow();
    }

    private List<EntityState> foes() {
        return game.entities().stream().filter(DepthsBot::enemy).toList();
    }

    private boolean happened(String name) {
        return events.stream().anyMatch(e -> e.name().equals(name));
    }

    private static Script script(String text) {
        Script script = new Script();
        script.text = text;
        return script;
    }

    // ---- What a file may say ----

    @Test
    void whatAStrangerWritesIsBroughtToWhatAMatchCanStand() {
        GameFoe foe = new GameFoe();
        foe.name = "a\nb" + "x".repeat(100);
        foe.size = Float.NaN;
        foe.health = 1e30f;
        foe.speed = -5;
        foe.armor = 1000;
        foe.chance = Float.POSITIVE_INFINITY;
        foe.holds = null;
        foe.drops = null;
        for (int i = 0; i < 50; i++) {
            GameFoe.Attack attack = new GameFoe.Attack();
            attack.kind = i % 2 == 0 ? null : "ring";
            attack.windup = 0;
            attack.rest = -1;
            attack.damage = 1e20f;
            attack.howMany = 1_000_000;
            attack.range = 1e9f;
            attack.sincePhase = -7;
            foe.moves.add(attack);
            foe.phases.add(new GameFoe.Phase());
            foe.weaknesses.add(new GameFoe.Weakness());
        }
        foe.moves.add(0, null);
        GameFoe made = foe.checked();
        assertEquals(List.of(32, 1f, 10_000f, 0f, 30, 1f), List.of(made.name.length(), made.size, made.health, made.speed, made.armor, made.chance));
        assertEquals(List.of(GameFoe.MOST_MOVES, GameFoe.MOST_PHASES, 1), List.of(made.moves.size(), made.phases.size(), made.weaknesses.size()));
        for (GameFoe.Attack attack : made.moves) {
            assertTrue(attack.windup >= 0.3f && attack.rest >= 0.3f && attack.damage <= 1000 && attack.howMany <= 24 && attack.range <= 20 && attack.sincePhase == 0, attack.kind);
        }
        assertFalse(foe.impossible().isEmpty());
        assertFalse(foe.moves.get(2).impossible().isEmpty());
        assertTrue(kind("fine", f -> { }, attack(Move.SLAM, 10, 1, 1)).impossible().isEmpty());
        assertEquals(1, new GameFoe().checked().moves.size(), "one without attacks gives a blow");
    }

    @Test
    void theFileKeepsAllAndRefusesWhatIsNotANumber() {
        GameFoe boss = kind("Queen", foe -> foe.phases.add(phase(0.4f, "angry", "Enough!")), attack(Move.SUMMON, 0, 1, 2));
        boss.moves.getFirst().calls = "minion";
        String text = SERIALIZER.write(boss.entity().scene());
        GameFoe read = DepthsAssets.readFoes(SERIALIZER, text).getFirst();
        assertEquals(List.of("minion", "Enough!", 0.4f), List.of(read.moves.getFirst().calls, read.phases.getFirst().text, read.phases.getFirst().below));
        assertEquals(text, SERIALIZER.write(read.entity().scene()));
        assertTrue(text.contains("\"below\": 0.4") && text.contains("\"calls\": \"minion\""), text);
        assertThrows(IllegalArgumentException.class, () -> DepthsAssets.readFoes(SERIALIZER, text.replace("\"below\": 0.4", "\"below\": 1e99")));
        assertEquals("", DepthsAssets.readFoes(SERIALIZER, text.replace("\"calls\": \"minion\"", "\"calls\": null")).getFirst().moves.getFirst().calls);
        String attack = "{\"kind\":\"blow\"}", many = attack + ("," + attack).repeat(GameFoe.MOST_MOVES);
        String file = "{\"format\":1,\"entities\":[{\"id\":1,\"name\":\"x\",\"position\":[0,0,0],\"rotation\":[0,0,0,1],\"scale\":[1,1,1],\"components\":[{\"type\":\"game enemy\",\"data\":{\"moves\":[%s],\"phases\":null}}]}]}";
        assertThrows(IllegalArgumentException.class, () -> DepthsAssets.readFoes(SERIALIZER, file.formatted(many)));
        GameFoe odd = DepthsAssets.readFoes(SERIALIZER, file.formatted("null," + attack)).getFirst();
        assertEquals(1, odd.moves.size(), "nothing in a list is as if it was not there");
        assertEquals(List.of(), odd.phases);
    }

    // ---- In a level ----

    @Test
    void aLevelGetsThemAndAGameWithoutThemIsTheSame() throws Exception {
        Scene level = Level.blank(1);
        Foe placed = place(level, "crypt GUARD", 8, 6);
        placed.on = "come";
        placed.signal = "gone";
        placed.damage = 777;
        placed.angry = "help";
        placed.entity().transform.scale.set(2);
        String text = SERIALIZER.write(level);
        Files.createDirectories(folder.resolve("scenes"));
        Files.writeString(folder.resolve("scenes/dungeon.scene.json"), text);
        AssetDatabase files = DepthsAssets.open(folder);
        assertArrayEquals(text.getBytes(StandardCharsets.UTF_8), files.read(DepthsAssets.id("scenes/dungeon.scene.json")), "without the file nothing changes");

        GameFoe guard = kind("Crypt Guard", foe -> {
            foe.look = MobFiles.model("skeleton");
            foe.size = 1.5f;
            foe.health = 321;
            foe.holds = "minecraft:bow";
        }, attack(Move.SLAM, 12, 1, 2));
        Files.createDirectories(folder.resolve("enemies"));
        Files.writeString(DepthsAssets.foes(folder), SERIALIZER.write(guard.entity().scene()));
        Scene played = DepthsAssets.level(files);
        Foe foe = played.entity(placed.entity().id()).get(Foe.class);
        assertEquals(List.of(321f, 12f, "minecraft:bow", "come", "gone", ""), List.of(foe.health, foe.damage, foe.holds, foe.on, foe.signal, foe.angry));
        assertEquals(MobFiles.model("skeleton"), foe.entity().get(ModelRenderer.class).model);
        assertEquals(2 * 1.5f * MobFoes.size("skeleton"), foe.entity().transform.scale.x, 1e-4f);
        assertTrue(foe.height > 5 && foe.height < 8, "" + foe.height);
        OwnFoes known = OwnFoes.of(played);
        assertEquals("Crypt Guard", known.seen(Foe.TYPE + placed.entity().id()).name);
        assertEquals(Move.SLAM, known.doing(Foe.TYPE + placed.entity().id(), "slam 0").move());
        for (String other : List.of("slam 1", "slam", "blow 0", "slam -1", " 0", "")) assertNull(known.doing(Foe.TYPE + placed.entity().id(), other), other);
        // Those that only say how it is are nowhere.
        start(played, new Progress());
        assertEquals(0, foes().size());
    }

    @Test
    void anOldFoeIsWrittenAsBefore() {
        Scene level = Level.blank(1);
        put(level, "old", 5, 5, new Foe());
        assertFalse(SERIALIZER.write(level).contains("\"kind\": \"\""), "a new field would change the hash of every level with enemies");
        assertEquals(List.of(Move.SLAM), Move.list("slam, blow, leap, summon"), "and what an old list of moves means");
    }

    // ---- Attacks ----

    /** Whoever stays gets hurt, never before the end of the warning, and the warning is seen in what the server says. */
    @ParameterizedTest
    @EnumSource(value = Move.class, mode = EnumSource.Mode.EXCLUDE, names = {"DARKNESS", "SUMMON", "HEAL", "SHIELD"})
    void eachAttackWarnsAndHits(Move move) {
        Scene level = Level.blank(1);
        GameFoe.Attack attack = attack(move, 7, 1, 30);
        attack.effect = "slowness";
        Foe foe = place(level, "Tester", 7, 6);
        start(level, kind("Tester", f -> f.speed = move.close() ? 3 : 0, attack));
        String type = Foe.TYPE + foe.entity().id(), shown = move.animation + " 0";
        int began = -1, hurt = -1;
        for (int i = 0; i < 300 && hurt < 0; i++) {
            events.clear();
            tick(0, 0, 0, 0);
            if (began < 0 && foes().stream().anyMatch(e -> e.type().equals(type) && e.animation().equals(shown))) began = i;
            if (happened("hurt")) hurt = i;
        }
        assertTrue(began > 0, "it was never seen to begin " + foes());
        assertTrue(hurt >= began + 29, "hurt " + (hurt - began) + " ticks after it began");
        assertEquals(0.93f, me().health(), 0.001f);
        assertTrue(game.stats(1).getOrDefault(Status.SLOWNESS.stat, 0f) > 0, "and leaves its effect");
    }

    /** Whoever walks away from where it is seen is not hurt. */
    @ParameterizedTest
    @EnumSource(value = Move.class, names = {"BLOW", "SLAM", "SONIC", "BEAM", "CHARGE", "LEAP", "CIRCLES", "SHOT"})
    void eachAttackCanBeDodged(Move move) {
        Scene level = Level.blank(1);
        GameFoe.Attack attack = attack(move, 7, 1, 30);
        attack.howMany = 1;
        attack.radius = 1.5f;
        Foe foe = place(level, "Tester", 7, 6);
        start(level, kind("Tester", f -> f.speed = move.close() ? 3 : 0, attack));
        int began = 0;
        for (int i = 0; i < 400; i++) {
            if (began > 0 || foes().stream().anyMatch(e -> e.animation().equals(move.animation + " 0"))) began++;
            EntityState me = me();
            // The close ones are left behind. From the others it goes to one side: at once, when a line does not follow it any more, or when a shot comes.
            boolean go = move.close() ? began > 0 && me.x() > 1 : me.z() < 10 && (move == Move.SHOT ? game.entities().stream().anyMatch(e -> e.type().equals("bolt")) : began > (move.follows(0.6f) ? 16 : 0));
            tick(go && move.close() ? -1 : 0, go && !move.close() ? 1 : 0, 0, 0);
        }
        assertTrue(began > 0);
        assertEquals(1, me().health(), 0.001f, move + " " + foe.entity().name);
    }

    @Test
    void aStunStopsWhatItWarnedOf() {
        Scene level = Level.blank(1);
        place(level, "Jumper", 7, 6);
        start(level, kind("Jumper", f -> f.speed = 0, attack(Move.LEAP, 50, 1.5f, 30)));
        for (int i = 0; i < 200 && game.entities().stream().noneMatch(e -> e.type().startsWith(Warnings.MARK)); i++) tick(0, 0, 0, 0);
        EntityState circle = game.entities().stream().filter(e -> e.type().startsWith(Warnings.MARK)).findFirst().orElseThrow();
        assertArrayEquals(new float[] {2, 2.1f}, Warnings.circle(circle.type()), 1e-4f);
        assertEquals(me().x(), circle.x(), 0.1f, "where the hero was");
        // It falls before it jumps, and nothing falls on anybody.
        float before = me().health();
        hurtAll(1e6f);
        rest(3);
        assertEquals(before, me().health(), 0.01f);
        assertTrue(game.entities().stream().noneMatch(e -> e.type().startsWith(Warnings.MARK)));
    }

    /** Takes that much health from all of them, whatever stops their wounds. */
    private void hurtAll(float amount) {
        try {
            var enemies = CrystalDepthsGame.class.getDeclaredField("enemies");
            enemies.setAccessible(true);
            for (Object enemy : List.copyOf((List<?>) enemies.get(game))) {
                var damage = CrystalDepthsGame.class.getDeclaredMethod("damage", enemy.getClass(), float.class);
                damage.setAccessible(true);
                var dead = enemy.getClass().getDeclaredField("dead");
                dead.setAccessible(true);
                if (dead.getFloat(enemy) < 0) damage.invoke(game, enemy, amount);
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        events.addAll(game.drainEvents());
    }

    // ---- Those that come to help ----

    @Test
    void whoCallsOthersHasALimitAndTheyLeaveNothing() {
        Scene level = Level.blank(1);
        place(level, "Mother", 12, 6);
        GameFoe.Attack call = attack(Move.SUMMON, 0, 0.5f, 0.3f);
        call.calls = "child";
        call.howMany = 4;
        call.limit = 3;
        GameFoe.Attack nested = attack(Move.SUMMON, 0, 0.5f, 0.3f);
        nested.calls = "child";
        GameFoe mother = kind("Mother", f -> {
            f.boss = true;
            f.speed = 0;
        }, call), child = kind("Child", f -> {
            f.coins = 500;
            f.drops = "minecraft:diamond";
            f.health = 5;
            f.speed = 0;
        }, nested);
        start(level, mother, child);
        rest(12);
        assertEquals(4, foes().size(), "three of them, and those call nobody");
        assertEquals(1, events.stream().filter(e -> e.name().equals("fangs_call")).count(), "with all of them there it does not call");
        int kinds = new HashSet<>(foes().stream().map(EntityState::type).toList()).size();
        assertEquals(2, kinds);
        // The helpers fall with the boss, and only the boss leaves something.
        hurtAll(1e6f);
        rest(0.2f);
        assertEquals(0, foes().size());
        assertTrue(game.entities().stream().noneMatch(e -> e.type().contains("diamond")));
        assertTrue(game.entities().stream().filter(e -> e.type().equals("coin")).count() <= 1);
    }

    @Test
    void manyCallersDoNotFloodAMatch() {
        Scene level = Level.blank(1);
        for (int i = 0; i < 30; i++) place(level, "Mother", 6 + i % 10, 3 + i / 10 * 3);
        GameFoe.Attack call = attack(Move.SUMMON, 0, 0.5f, 0.3f);
        call.calls = "minion";
        call.howMany = 100;
        call.limit = 100;
        start(level, kind("Mother", f -> f.speed = 0, call));
        rest(20);
        assertTrue(foes().size() > 40 && foes().size() <= 70, "" + foes().size());
    }

    @Test
    void oneHealsAndShieldsTheOthersOnlySoManyTimes() {
        Scene level = Level.blank(1);
        place(level, "Healer", 14, 6);
        Foe hurt = place(level, "Wall", 12, 6);
        GameFoe.Attack heal = attack(Move.HEAL, 0, 0.5f, 0.3f), shield = attack(Move.SHIELD, 0, 0.5f, 0.3f);
        heal.health = 30;
        heal.limit = 2;
        shield.limit = 1;
        shield.seconds = 1;
        start(level, kind("Healer", f -> f.speed = 0, heal, shield), kind("Wall", f -> {
            f.speed = 0;
            f.health = 100;
        }, attack(Move.BLOW, 1, 1, 1)));
        rest(2);
        hurtAll(50);
        rest(10);
        EntityState wall = foes().stream().filter(e -> e.type().equals(Foe.TYPE + hurt.entity().id())).findFirst().orElseThrow();
        assertEquals(events.stream().filter(e -> e.name().equals("taken") && e.entity() == wall.id()).mapToDouble(GameEvent::amount).sum(), wall.health() * 100 - 50, 0.1);
        assertTrue(wall.health() > 0.5f, "" + wall);
        assertTrue(events.stream().filter(e -> e.name().equals("taken")).count() <= 4);
        assertEquals(1, events.stream().filter(e -> e.name().equals("stand") && e.entity() == wall.id()).count());
    }

    // ---- Phases ----

    @Test
    void phasesComeInTheirOrderAndNoneIsLost() {
        Scene level = Level.blank(1);
        place(level, "Queen", 9, 6);
        GameFoe.Attack first = attack(Move.SHOT, 1, 0.5f, 0.3f), later = attack(Move.SLAM, 1, 0.5f, 0.3f);
        first.untilPhase = 1;
        later.sincePhase = 1;
        later.range = 9;
        GameFoe queen = kind("Queen", f -> {
            f.boss = true;
            f.speed = 0;
            f.health = 100;
            f.phases.add(phase(0.7f, "one", "Now I am angry"));
            f.phases.add(phase(0.3f, "two", ""));
        }, first, later);
        put(level, "rules", 0, 0, script("on signal \"one\"\n  show(\"heard one\")\nend\non signal \"two\"\n  show(\"heard two\")\nend"));
        start(level, queen);
        List<String> seen = new ArrayList<>();
        for (int i = 0; i < 120; i++) {
            tick(0, 0, 0, 0);
            seen.add(foes().getFirst().animation());
        }
        assertTrue(seen.contains("shot 0") && !seen.contains("slam 1"), "" + new HashSet<>(seen));
        assertEquals(List.of(), said());
        hurtAll(40);
        seen.clear();
        for (int i = 0; i < 150; i++) {
            tick(0, 0, 0, 0);
            if (i > 40) seen.add(foes().getFirst().animation());
        }
        assertTrue(seen.contains("slam 1") && !seen.contains("shot 0"), "" + new HashSet<>(seen));
        assertEquals(List.of("Queen: Now I am angry", "heard one"), said());
        // One blow that takes the rest: what waits for the second one goes on.
        hurtAll(1000);
        rest(0.3f);
        assertEquals(List.of("Queen: Now I am angry", "heard one", "heard two"), said());
    }

    private List<String> said() {
        return events.stream().map(e -> ScriptNews.of(ScriptNews.SHOW, e)).filter(java.util.Objects::nonNull).toList();
    }

    // ---- Weaknesses ----

    private float wound(GameFoe foe) {
        Scene level = Level.blank(1);
        place(level, foe.name, 6, 6);
        start(level, foe);
        // It wakes up, and does what it does first.
        rest(3);
        float full = 0;
        for (int i = 0; i < 300; i++) {
            if (!foes().isEmpty()) {
                EntityState it = foes().getFirst();
                full = Math.max(full, it.health());
                if (it.health() < full) return (full - it.health()) * foe.health;
                float dx = it.x() - me().x(), dz = it.z() - me().z(), far = (float) Math.hypot(dx, dz);
                tick(far > 1.6f ? dx / far : 0, far > 1.6f ? dz / far : 0, (float) Math.atan2(dx, dz), CrystalDepthsGame.ATTACK);
            } else tick(0, 0, 0, 0);
        }
        return fail("no blow reached it");
    }

    @Test
    void armourAndWeaknessesChangeEachWound() {
        GameFoe.Attack nothing = attack(Move.BLOW, 0, 1, 5);
        float plain = wound(kind("Plain", f -> f.speed = 0, nothing));
        assertEquals(plain * 0.6f, wound(kind("Plate", f -> {
            f.speed = 0;
            f.armor = 20;
        }, nothing)), 0.01f);
        GameFoe.Weakness weak = new GameFoe.Weakness();
        weak.against = "blows";
        weak.takes = 3;
        assertEquals(plain * 3, wound(kind("Glass", f -> {
            f.speed = 0;
            f.health = 500;
            f.weaknesses.add(weak);
        }, nothing)), 0.01f);
        weak.takes = 0;
        assertEquals(plain * 0.1f, wound(kind("Stone", f -> {
            f.speed = 0;
            f.weaknesses.add(weak);
        }, nothing)), 0.01f, "nobody is safe from a blow, or a match could not be won");
    }

    @Test
    void aShieldLetsLessThrough() {
        GameFoe.Attack nothing = attack(Move.BLOW, 0, 1, 5), shield = attack(Move.SHIELD, 0, 0.5f, 0.3f);
        shield.seconds = 30;
        assertEquals(wound(kind("Plain", f -> f.speed = 0, nothing)) * 0.4f, wound(kind("Turtle", f -> f.speed = 0, shield)), 0.01f);
    }

    @Test
    void aPhaseChangesItsSpeed() {
        Scene level = Level.blank(1);
        place(level, "Runner", 13, 6);
        GameFoe.Phase tired = phase(0.9f, "", "");
        tired.speed = 0;
        start(level, kind("Runner", f -> {
            f.speed = 2;
            f.phases.add(tired);
        }, attack(Move.BLOW, 0, 1, 1)));
        rest(2.5f);
        float before = foes().getFirst().x();
        assertTrue(before < 12.5f, "it comes: " + before);
        hurtAll(20);
        rest(0.5f);
        before = foes().getFirst().x();
        rest(1);
        assertEquals(before, foes().getFirst().x(), 0.01f);
    }

    // ---- Scripts and saves ----

    @Test
    void aScriptCallsThemByTheirName() {
        Scene level = Level.blank(1);
        put(level, "rules", 0, 0, script("on start\n  let one = spawn(\"crypt guard\", [10, 0, 6])\n  show(health(one))\nend"));
        GameFoe guard = kind("Crypt Guard", f -> f.health = 77, attack(Move.BLOW, 1, 1, 1));
        start(level, guard);
        rest(0.5f);
        assertEquals(List.of("77"), said());
        assertTrue(CrystalDepthsGame.spawns("CRYPT guard", null, OwnFoes.of(List.of(guard))));
        assertFalse(CrystalDepthsGame.spawns("crypt", null, OwnFoes.of(List.of(guard))));
    }

    @Test
    void aSavedFightGoesOnWhereItWas() {
        Scene level = Level.blank(1);
        place(level, "Queen", 12, 6);
        GameFoe.Attack call = attack(Move.SUMMON, 0, 0.5f, 0.3f), heal = attack(Move.HEAL, 0, 0.5f, 0.3f);
        call.calls = "Child";
        call.limit = call.howMany = 2;
        call.sincePhase = 1;
        heal.health = 1;
        heal.limit = 3;
        GameFoe queen = kind("Queen", f -> {
            f.boss = true;
            f.speed = 0;
            f.health = 1000;
            f.phases.add(phase(0.7f, "one", "Again"));
        }, call, heal), child = kind("Child", f -> f.speed = 0, attack(Move.BLOW, 1, 1, 1));
        Scene played = played(level, queen, child);
        start(played, new Progress());
        rest(2);
        hurtAll(400);
        rest(9);
        assertEquals(3, foes().size());
        game.keep();
        Moment.Enemy was = saved.moment.enemies().stream().filter(e -> e.own() != null && e.own().caller() == null).findFirst().orElseThrow();
        assertEquals(1, was.own().phase());
        assertEquals(3, was.own().used().get(1), "it healed all it could");
        Progress again = read(write(saved));
        start(played, again);
        rest(6);
        assertEquals(3, foes().size(), "it knows who it called: " + foes());
        assertFalse(happened("taken"), "and that it cannot heal any more");
        assertEquals(List.of(), said(), "and nobody says it twice");
        hurtAll(1e6f);
        rest(0.2f);
        assertEquals(0, foes().size());
    }

    @Test
    void aSaveThatSomebodyWroteDoesNotBreakIt() {
        Scene level = Level.blank(1);
        place(level, "Queen", 12, 6);
        Scene played = played(level, kind("Queen", f -> f.phases.add(phase(0.5f, "one", "")), attack(Move.HEAL, 0, 0.5f, 0.3f)));
        start(played, new Progress());
        rest(1);
        game.keep();
        String text = write(saved);
        assertTrue(text.contains("\"used\""), text);
        for (String own : List.of("{\"phase\":99,\"caller\":\"x\\ny\",\"used\":[-5,null,7,8,9,10],\"shield\":1e30}", "{\"phase\":-4}", "{}", "null")) {
            Progress edited = read(text.replaceAll("\"own\":\\s*\\{[^}]*}", java.util.regex.Matcher.quoteReplacement("\"own\":" + own)));
            start(played, edited);
            rest(3);
            assertEquals(1, foes().size(), own);
        }
    }

    // ---- A whole match ----

    static GameFoe queen() {
        GameFoe.Attack blow = attack(Move.BLOW, 8, 0.6f, 1), slam = attack(Move.SLAM, 14, 1, 1.4f), leap = attack(Move.LEAP, 12, 0.9f, 1.4f), marks = attack(Move.CIRCLES, 10, 1.1f, 1.2f), ring = attack(Move.RING, 8, 1, 1.4f), call = attack(Move.SUMMON, 0, 1.2f, 1);
        slam.range = 4;
        marks.sincePhase = 1;
        call.sincePhase = 1;
        call.calls = "Broodling";
        call.howMany = call.limit = 2;
        ring.sincePhase = 2;
        ring.howMany = 12;
        return kind("Brood Queen", f -> {
            f.boss = true;
            f.look = MobFiles.model("spider");
            f.size = 1.6f;
            f.health = 500;
            f.speed = 2.6f;
            f.phases.add(phase(0.6f, "angry", "You woke my children!"));
            f.phases.add(phase(0.25f, "last", "No more games"));
        }, blow, slam, leap, marks, ring, call);
    }

    static GameFoe broodling() {
        return kind("Broodling", f -> {
            f.look = MobFiles.model("cave_spider");
            f.health = 25;
            f.speed = 3.5f;
        }, attack(Move.BLOW, 4, 0.5f, 1.2f));
    }

    /** The bot against a boss with three phases, alone and with another one. */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {1, 2})
    void theBotBeatsABossOfItsOwn(int players) {
        Scene level = Level.free();
        Foe boss = place(level, "Brood Queen", 10, -10);
        boss.signal = "queen dead";
        put(level, "end", 0, 0, new Goal()).win = "queen dead";
        String file = SERIALIZER.write(played(level, queen(), broodling()));
        long[] now = {0};
        GameServer server = new GameServer(new CrystalDepthsGame(SERIALIZER.read(file), new Progress(), p -> { }), 30, DepthsAssets.open(), List.of());
        List<GameClient> clients = new ArrayList<>();
        List<DepthsBot> bots = new ArrayList<>();
        List<String> said = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (int i = 0; i < players; i++) {
            LocalConnection[] pair = LocalConnection.pair(() -> now[0], 30, 8);
            server.accept(pair[0]);
            GameClient client = new GameClient(pair[1], CrystalDepthsGame.VERSION, "Bot " + i, "", new HeroPredictor(() -> SERIALIZER.read(file)), null);
            if (i == players - 1) client.onEvent(e -> {
                if (ScriptNews.of(ScriptNews.SHOW, e) != null) said.add(ScriptNews.of(ScriptNews.SHOW, e));
            });
            clients.add(client);
            Scene known = SERIALIZER.read(file);
            bots.add(new DepthsBot(client, () -> known));
        }
        GameClient last = clients.getLast();
        int tick = 0;
        for (; tick < 240 * 30 && last.stats().getOrDefault("won", 0f) == 0; tick++) {
            now[0] += 33;
            server.tick();
            for (int i = 0; i < clients.size(); i++) {
                clients.get(i).poll();
                clients.get(i).advance(STEP);
                bots.get(i).tick();
            }
            for (EntityState e : last.entities().values()) if (e.type().equals(Foe.TYPE + boss.entity().id()) && e.animation().contains(" ")) used.add(e.animation());
        }
        assertTrue(last.stats().getOrDefault("won", 0f) > 0, "not won in " + tick / 30 + " s: " + last.stats() + " " + last.entities().values());
        assertEquals(List.of("Brood Queen: You woke my children!", "Brood Queen: No more games"), said);
        assertTrue(used.size() >= 4, "it used " + used);
    }

    // ---- Where two parts meet ----

    /** Whoever is stopped in the middle of a run does not go on with the blow of another of its attacks. */
    @Test
    void aStunEndsACharge() throws ReflectiveOperationException {
        Scene level = Level.blank(1);
        place(level, "Bull", 9, 6);
        GameFoe.Attack blow = attack(Move.BLOW, 90, 0.5f, 1), charge = attack(Move.CHARGE, 1, 0.5f, 30);
        blow.untilPhase = 0;
        blow.range = 0.8f;
        start(level, kind("Bull", f -> f.speed = 0, blow, charge));
        for (int i = 0; i < 200 && !happened("charge"); i++) tick(0, 0, 0, 0);
        assertTrue(happened("charge"));
        float before = me().health();
        var enemies = CrystalDepthsGame.class.getDeclaredField("enemies");
        enemies.setAccessible(true);
        Object bull = ((List<?>) enemies.get(game)).getFirst();
        var stun = CrystalDepthsGame.class.getDeclaredMethod("stun", bull.getClass(), float.class);
        stun.setAccessible(true);
        stun.invoke(game, bull, 1f);
        rest(0.9f);
        assertEquals(before, me().health(), 1e-4f);
    }

    /** With nothing else to do in this phase it leaps from close too, or standing next to it would be the safest place. */
    @Test
    void oneThatOnlyLeapsNowIsNotHarmlessFromClose() {
        Scene level = Level.blank(1);
        place(level, "Frog", 9, 6);
        GameFoe.Attack leap = attack(Move.LEAP, 5, 0.5f, 0.5f), later = attack(Move.SLAM, 5, 0.5f, 0.5f);
        later.sincePhase = 1;
        start(level, kind("Frog", f -> f.phases.add(phase(0.1f, "", "")), leap, later));
        rest(8);
        events.clear();
        rest(8);
        assertTrue(happened("leap"), "it stands next to the hero and does nothing: " + foes() + me());
    }

    /** One of the level that somebody called would never send its signal, and the gate that waits for it would stay closed. */
    @Test
    void aSaveCannotSayThatOneOfTheLevelWasCalled() {
        Scene level = Level.blank(1);
        place(level, "Guard", 12, 6).signal = "fallen";
        put(level, "rules", 0, 0, script("on signal \"fallen\"\n  show(\"open\")\nend"));
        Scene played = played(level, kind("Guard", f -> f.speed = 0, attack(Move.BLOW, 1, 1, 1)));
        start(played, new Progress());
        rest(1);
        game.keep();
        Progress edited = read(write(saved).replaceAll("\"own\":\\s*\\{", java.util.regex.Matcher.quoteReplacement("\"own\":{\"caller\":\"7\",")));
        assertEquals("7", edited.moment.enemies().getFirst().own().caller());
        start(played, edited);
        rest(0.2f);
        hurtAll(1e6f);
        rest(0.3f);
        assertEquals(List.of("open"), said());
    }
}
