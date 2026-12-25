package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.deritu.crystaldepths.GameAbility.Does;
import dev.deritu.crystaldepths.GameAbility.Effect;
import dev.deritu.crystaldepths.GameAbility.Shape;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Scene;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** The abilities that a game makes, with the server alone and behind a slow line. */
class OwnAbilitiesTest {
    private static final float STEP = 1 / 30f, EAST = (float) Math.PI / 2;
    private static final int FIRST = CrystalDepthsGame.SPIN, DODGE = CrystalDepthsGame.DODGE;
    private static final Gson GSON = new GsonBuilder().serializeSpecialFloatingPointValues().create();

    private static final class Play {
        final Scene level;
        final CrystalDepthsGame game;
        final List<GameEvent> events = new ArrayList<>();
        final Map<Integer, Integer> sent = new HashMap<>();
        Progress saved;

        Play(Scene level, Progress from, String... names) {
            this.level = level;
            game = new CrystalDepthsGame(Level.serializer().read(Level.serializer().write(level)), "old", from, p -> saved = GSON.fromJson(GSON.toJson(p), Progress.class));
            for (int i = 0; i < names.length; i++) game.join(i + 1, names[i]);
            tick();
        }

        InputCommand press(int id, float x, float z, float aim, int buttons) {
            InputCommand command = new InputCommand(sent.merge(id, 1, Integer::sum), x, z, aim, buttons);
            game.input(id, command, STEP);
            return command;
        }

        void tick() {
            game.tick(STEP);
            events.addAll(game.drainEvents());
        }

        void cast(int buttons) {
            press(1, 0, 0, EAST, 0);
            press(1, 0, 0, EAST, buttons);
            tick();
        }

        void rest(float seconds) {
            for (int i = 0; i < Math.round(seconds / STEP); i++) {
                press(1, 0, 0, EAST, 0);
                tick();
            }
        }

        EntityState of(int id) {
            return game.entities().stream().filter(e -> e.id() == id).findFirst().orElseThrow();
        }

        List<EntityState> all(String type) {
            return game.entities().stream().filter(e -> e.type().startsWith(type) && (type.startsWith(Foe.TYPE) ? e.health() > 0 : true)).toList();
        }

        EntityState enemy() {
            return all(Foe.TYPE).getFirst();
        }

        float stat(int id, String name) {
            return game.stats(id).getOrDefault(name, 0f);
        }

        long happened(String name) {
            return events.stream().filter(e -> e.name().startsWith(name)).count();
        }
    }

    static Effect effect(Does kind, Consumer<Effect> fill) {
        Effect effect = new Effect();
        effect.kind = GameAbility.DOES.get(kind.ordinal());
        fill.accept(effect);
        return effect;
    }

    static GameAbility ability(String name, Shape shape, Consumer<GameAbility> fill, Effect... does) {
        GameAbility made = new GameAbility();
        made.name = name;
        made.shape = GameAbility.SHAPES.get(shape.ordinal());
        made.does.addAll(List.of(does));
        fill.accept(made);
        return made;
    }

    private static <T extends Component> T add(Scene level, float x, float z, T component) {
        var entity = level.create("thing");
        entity.transform.position.set(x, 0, z);
        return entity.add(component);
    }

    static HeroKind hero(String first, String second) {
        HeroKind kind = HeroKind.made("Tester", "", "stick", 100, 1.1f, 60, 4, 1, 1, null, null, "stone_sword");
        kind.first = first;
        kind.second = second;
        return kind;
    }

    private static Scene level(GameAbility... abilities) {
        Scene level = Level.blank(2);
        // A copy, because a component belongs to one level.
        for (GameAbility ability : abilities) level.create("ability").add((GameAbility) Level.serializer().copy(ability));
        add(level, 0, 0, hero(abilities[0].name, abilities.length > 1 ? abilities[1].name : ""));
        return level;
    }

    private static Foe foe(Scene level, float x, float z, float health) {
        Foe foe = add(level, x, z, new Foe());
        foe.health = health;
        foe.damage = 0;
        foe.speed = 0;
        return foe;
    }

    /** An enemy that far in front of the only hero, who has just this ability. */
    private static Play facing(GameAbility ability, float far, String... names) {
        Scene level = level(ability);
        EntityState start = new Play(level, new Progress(), "Ana").of(1);
        foe(level, start.x() + far, start.z(), 1000);
        Play play = new Play(level, new Progress(), names.length == 0 ? new String[] {"Ana"} : names);
        play.rest(0.2f);
        return play;
    }

    private static List<GameAbility> moving() {
        return List.of(ability("Dash", Shape.DASH, a -> a.range = 6), ability("Long dash", Shape.DASH, a -> {
            a.range = 10;
            a.back = true;
            a.rest = 0.3f;
            a.cost = 5;
        }), ability("Hop", Shape.LEAP, a -> {
            a.range = 5;
            a.height = 2.5f;
            a.rest = 1;
        }), ability("Straight up", Shape.LEAP, a -> {
            a.range = 1;
            a.height = 4;
        }), ability("Step", Shape.BLINK, a -> a.range = 4), ability("Late blink", Shape.BLINK, a -> {
            a.range = 9;
            a.prepare = 0.7f;
            a.rest = 2;
        }), ability("Late dash", Shape.DASH, a -> {
            a.prepare = 1;
            a.safe = true;
            a.rest = 1;
        }), ability("Slow word", Shape.AROUND, a -> a.prepare = 1.5f));
    }

    /** The client is told only once where it is. From there it guesses each step, with the costs, the rests and the time to prepare, as the server does it. */
    @Test
    void eachMoveIsPredictedAsTheServerDoesIt() {
        for (GameAbility ability : moving()) for (int slot = 0; slot < 2; slot++) {
            Scene level = Level.blank(2);
            level.create("ability").add((GameAbility) Level.serializer().copy(ability));
            add(level, 0, 0, slot == 0 ? hero(ability.name, "") : hero("", ability.name));
            Play play = new Play(level, new Progress(), "Ana");
            HeroPredictor predictor = new HeroPredictor(() -> level);
            predictor.world(play.game.entities());
            predictor.reset(play.of(1), play.game.stats(1));
            Random random = new Random(slot);
            float x = 0, z = 0, aim = 0, went = 0, up = 0;
            for (int i = 0; i < 700; i++) {
                if (i % 20 == 0) {
                    x = random.nextInt(3) - 1;
                    z = random.nextInt(3) - 1;
                    aim = random.nextFloat() * 6 - 3;
                }
                EntityState before = play.of(1);
                InputCommand command = play.press(1, x, z, aim, (random.nextInt(4) == 0 ? slot == 0 ? FIRST : CrystalDepthsGame.SECOND : 0) | (random.nextInt(40) == 0 ? DODGE : 0));
                predictor.world(play.game.entities());
                predictor.apply(command, STEP);
                play.tick();
                EntityState real = play.of(1), guess = predictor.state(real);
                went = Math.max(went, (float) Math.hypot(real.x() - before.x(), real.z() - before.z()));
                up = Math.max(up, real.y());
                String when = ability.name + " in slot " + slot + ", step " + i;
                assertEquals(real.x(), guess.x(), 0.02f, when);
                assertEquals(real.y(), guess.y(), 0.02f, when);
                assertEquals(real.z(), guess.z(), 0.02f, when);
                assertEquals(real.yaw(), guess.yaw(), 0.02f, when);
            }
            assertTrue(play.happened(Look.CASTS) >= 2, ability.name + " happened " + play.happened(Look.CASTS));
            if (ability.moves() && ability.height < 4) assertTrue(went > 0.25f, ability.name + " went " + went);
            if (ability.height > 0) assertEquals(ability.height, up, 0.35f, ability.name + " went up " + up);
        }
    }

    /** What the hero of a guest looks like at 0, 100 and 200 ms: as far in each frame as the ability says, and never back again, with mana for all of them and when it always ends. */
    @Test
    void aGuestSeesTheirOwnMovesWithoutLeaps() {
        List<Skill> all = new ArrayList<>(moving());
        all.addAll(List.of(Ability.LEAP, Ability.BASH, Ability.BLINK));
        for (Skill skill : all) for (int mana : new int[] {1000, 40}) for (int late : new int[] {0, 100, 200}) {
            if (skill.back() || skill instanceof GameAbility far && far.back) continue;
            Scene level = new Scene();
            FreeLevels.wall(level, -4, -1, -6, 4, 0, 90);
            Level.area(level, 0, 0, 0, 42, 8, 96).height = 6;
            FreeLevels.put(level, "start", 0, 0, 0, 0);
            FreeLevels.put(level, "altar", 0, 0, 88, 0);
            if (skill instanceof GameAbility own) level.create("ability").add((GameAbility) Level.serializer().copy(own));
            HeroKind hero = add(level, 0, 0, hero(skill.id(), ""));
            hero.mana = mana;
            hero.recovery = 12;
            Lagged match = new Lagged(level);
            GameClient client = match.join(new Lagged.Net(late, late / 8, 0));
            float speed = Math.max(skill.speed(), PlayerMotion.SPEED), blink = skill.blink();
            float[] seen = {Float.NaN, 0, 0, 0};
            Lagged.Guest guest = new Lagged.Guest() {
                @Override
                public float[] input(GameClient own, EntityState me) {
                    return new float[] {0, 0, (mana < 1000 || match.frame / 40 % 2 == 0) ? FIRST : 0};
                }

                @Override
                public void frame(GameClient own) {
                    float z = own.entities().get(own.player()).z(), step = z - seen[0];
                    if (match.frame > 60 && !Float.isNaN(seen[0])) {
                        if (blink > 0 && step > blink - 1) seen[2]++;
                        else seen[1] = Math.max(seen[1], step);
                        seen[3] = Math.min(seen[3], step);
                    }
                    seen[0] = z;
                }
            };
            match.run(12, guest);
            String who = skill.id() + " with " + mana + " at " + late + " ms: at most " + seen[1] + " and " + seen[3] + " in a frame, " + seen[2] + " times at once";
            assertTrue(seen[3] > -0.03f, who);
            assertTrue(seen[1] < speed / 30 * 1.1f + 0.03f, who);
            if (blink > 0) assertTrue(seen[2] >= 2, who);
            else if (skill.moves()) assertTrue(match.real(client.player()).z() > 0.9f, who);
            match.run(2, (own, me) -> new float[] {0, 0});
            assertTrue(Lagged.apart(match.real(client.player()), client.entities().get(client.player())) < 0.02f, who);
        }
    }

    /** With mana for only one of both, one that leaves the hero in place and then one that takes it somewhere: the guest never guesses a way that the match does not go. */
    @Test
    void theLastManaIsNotSpentTwice() {
        int cases = 0;
        for (Ability still : List.of(Ability.CRY, Ability.STAND, Ability.FIREBALL, Ability.VOLLEY, Ability.SPIN)) for (Ability goes : List.of(Ability.BLINK, Ability.LEAP, Ability.BASH)) for (int late : new int[] {30, 100, 200}) for (boolean blow : new boolean[] {false, true}) {
            Scene level = new Scene();
            FreeLevels.wall(level, -4, -1, -6, 4, 0, 90);
            Level.area(level, 0, 0, 0, 42, 8, 96).height = 6;
            FreeLevels.put(level, "start", 0, 0, 0, 0);
            FreeLevels.put(level, "altar", 0, 0, 88, 0);
            HeroKind hero = add(level, 0, 0, hero(still.id(), goes.id()));
            hero.mana = Math.max(still.cost, goes.cost) + 2;
            hero.recovery = 1;
            Lagged match = new Lagged(level);
            match.join(new Lagged.Net(late, 0, 0));
            int[] at = {0};
            match.run(4, (own, me) -> {
                at[0]++;
                // A blow just before leaves no time for the first one, and then the second one is paid for.
                int buttons = blow && at[0] == 59 ? CrystalDepthsGame.ATTACK : at[0] == 60 || at[0] == 61 ? FIRST : at[0] >= 62 && at[0] < 66 ? CrystalDepthsGame.SECOND : 0;
                return new float[] {0, 0, buttons};
            });
            HeroPredictor.Corrections wrong = match.predictors.getFirst().corrections();
            String who = still + " and " + goes + " at " + late + " ms" + (blow ? " after a blow" : "") + ": " + wrong;
            assertEquals(0, wrong.leaps(), who);
            assertTrue(wrong.most() < 0.05f, who);
            assertTrue(Lagged.apart(match.real(match.clients.getFirst().player()), match.clients.getFirst().entities().get(match.clients.getFirst().player())) < 0.02f, who);
            cases++;
        }
        assertEquals(90, cases);
    }

    /** With enough for both, or when the first one is over, nothing is held back. */
    @Test
    void whoeverCanPayBothDoesBothAtOnce() {
        Scene level = new Scene();
        FreeLevels.wall(level, -4, -1, -6, 4, 0, 90);
        Level.area(level, 0, 0, 0, 42, 8, 96).height = 6;
        FreeLevels.put(level, "start", 0, 0, 0, 0);
        FreeLevels.put(level, "altar", 0, 0, 88, 0);
        for (float mana : new float[] {Ability.CRY.cost + Ability.BLINK.cost + 1, 1000}) {
            HeroKind hero = level.all(HeroKind.class).isEmpty() ? add(level, 0, 0, hero(Ability.CRY.id(), Ability.BLINK.id())) : level.all(HeroKind.class).getFirst();
            hero.mana = mana;
            Lagged match = new Lagged(level);
            match.join(new Lagged.Net(200, 0, 0));
            int[] at = {0};
            float[] went = {0};
            match.run(4, new Lagged.Guest() {
                @Override
                public float[] input(GameClient own, EntityState me) {
                    at[0]++;
                    return new float[] {0, 0, at[0] == 60 ? FIRST : at[0] == 62 ? CrystalDepthsGame.SECOND : 0};
                }

                @Override
                public void frame(GameClient own) {
                    if (at[0] == 63) went[0] = own.entities().get(own.player()).z();
                }
            });
            assertTrue(went[0] > 2, "seen at once with " + mana + ": " + went[0]);
            assertEquals(0, match.predictors.getFirst().corrections().leaps());
        }
    }

    @Test
    void eachShapeReachesWhomItSays() {
        Effect hurt = effect(Does.HURT, e -> e.amount = 30);
        record Case(Shape shape, float inside, float outside) {}
        for (Case each : List.of(new Case(Shape.AROUND, 2.5f, 4.5f), new Case(Shape.AHEAD, 3, 6), new Case(Shape.LINE, 5, 8), new Case(Shape.THROWN, 4, 11), new Case(Shape.POINTER, 5, 1), new Case(Shape.DASH, 3, 8), new Case(Shape.LEAP, 5, 9), new Case(Shape.BLINK, 5, 9))) {
            for (float far : new float[] {each.inside, each.outside}) {
                GameAbility made = ability("Test", each.shape, a -> {
                    a.range = each.shape == Shape.AHEAD ? 4 : 5;
                    a.radius = each.shape == Shape.POINTER ? 2 : 3;
                }, (Effect) GSON.fromJson(GSON.toJson(hurt), Effect.class));
                Play play = facing(made, far);
                play.cast(FIRST | (each.shape == Shape.POINTER ? Orders.pointer(5) : 0));
                play.rest(1.2f);
                float health = play.enemy().health();
                assertEquals(far == each.inside ? 0.97f : 1, health, 0.001f, each.shape + " at " + far);
                assertEquals(1, play.happened(Look.CASTS));
            }
        }
        // Behind the hero, only what is all around reaches.
        for (Shape shape : new Shape[] {Shape.AHEAD, Shape.LINE, Shape.THROWN, Shape.DASH}) {
            Play play = facing(ability("Test", shape, a -> a.range = 3, effect(Does.HURT, e -> { })), -2);
            play.cast(FIRST);
            play.rest(1);
            assertEquals(1, play.enemy().health(), shape + " behind");
        }
    }

    @Test
    void eachEffectDoesWhatItSays() {
        for (Does does : Does.values()) {
            GameAbility made = ability("Test", Shape.AROUND, a -> {
                a.radius = 5;
                a.rest = 60;
            }, effect(does, e -> {
                e.signal = "sesame";
                e.metres = 2;
            }));
            Play play = facing(made, 3, "Ana", "Leo");
            float x = play.enemy().x(), me = play.of(1).x();
            if (does == Does.HEAL || does == Does.SHIELD) {
                // Somebody hurt.
                made = ability("Test", Shape.AROUND, a -> a.radius = 5, effect(does, e -> e.seconds = 4));
                Scene level = level(made);
                Foe strong = foe(level, me + 1.2f, play.of(1).z(), 1000);
                strong.damage = 12;
                strong.cooldown = 0.5f;
                play = new Play(level, new Progress(), "Ana");
                if (does == Does.HEAL) {
                    for (int i = 0; i < 300 && play.of(1).health() > 0.6f; i++) play.rest(STEP);
                    float before = play.of(1).health();
                    play.cast(FIRST);
                    assertEquals(before + 0.2f, play.of(1).health(), 0.02f);
                } else {
                    play.cast(FIRST);
                    assertEquals(20, play.stat(1, "guard"), 0.01f);
                    float before = play.of(1).health();
                    for (int i = 0; i < 100 && play.stat(1, "guard") == 20; i++) play.rest(STEP);
                    float guard = play.stat(1, "guard");
                    assertTrue(guard < 20 && guard > 0, "it takes the blow: " + guard);
                    assertEquals(before, play.of(1).health(), 0.001f);
                    play.rest(5);
                    assertEquals(0, play.stat(1, "guard"), "it is over");
                }
                continue;
            }
            play.cast(FIRST);
            assertEquals(60 - 25, play.stat(1, "mana"), 1);
            if (does == Does.CALL) {
                EntityState wolf = play.all(Look.ALLY).getFirst();
                assertEquals(Look.ALLY + "wolf", wolf.type());
                play.rest(3);
                assertTrue(play.enemy().health() < 1, "it bites");
                play.rest(2);
                assertEquals(0, play.all(Look.ALLY).size(), "and goes after its time");
                continue;
            }
            play.rest(0.4f);
            float moved = play.enemy().x() - x;
            switch (does) {
                case HURT -> assertTrue(play.enemy().health() < 0.99f);
                case PUSH -> assertEquals(2, moved, 0.45f);
                // Not inside of the hero.
                case PULL -> assertTrue(moved < -0.8f && moved > -2.6f, "" + moved);
                case STUN -> assertEquals("hit", play.enemy().animation());
                default -> { }
            }
        }
    }

    @Test
    void aGoodStatusIsForTheSideAndABadOneForTheEnemies() {
        for (boolean alone : new boolean[] {false, true}) {
            GameAbility made = ability("Test", Shape.AROUND, a -> a.radius = 8, effect(Does.STATUS, e -> {
                e.status = "strength";
                e.onlyMe = alone;
            }), effect(Does.STATUS, e -> e.status = "poison"));
            Play play = facing(made, 3, "Ana", "Leo");
            play.cast(FIRST);
            play.rest(2);
            assertTrue(play.stat(1, Status.STRENGTH.stat) > 0);
            assertEquals(!alone, play.stat(2, Status.STRENGTH.stat) > 0);
            assertEquals(0, play.stat(1, Status.POISON.stat) + play.stat(2, Status.POISON.stat));
            assertTrue(play.enemy().health() < 1, "poison hurts it");
        }
    }

    @Test
    void theLevelHearsItsSignalOnce() {
        GameAbility made = ability("Test", Shape.THROWN, a -> {
            a.howMany = 5;
            a.radius = 2;
            a.range = 4;
        }, effect(Does.SIGNAL, e -> e.signal = "sesame"));
        Scene level = level(made);
        var counter = add(level, 0, 0, new dev.deritu.blockgine.logic.Counter());
        counter.on = "sesame";
        counter.count = 2;
        counter.signal = "open";
        Goal goal = add(level, 0, 0, new Goal());
        goal.win = "open";
        Play play = new Play(level, new Progress(), "Ana");
        play.cast(FIRST);
        play.rest(6);
        assertEquals(0, play.stat(1, "won"), "five at once are one time");
        play.cast(FIRST);
        play.rest(2);
        assertEquals(1, play.stat(1, "won"));
    }

    /** What stays there goes on each second, and stays the same number of seconds. */
    @Test
    void aCircleStaysWhereItIs() {
        Play play = facing(ability("Test", Shape.POINTER, a -> {
            a.stays = 3;
            a.radius = 2;
            a.rest = 0.3f;
            a.cost = 0;
        }, effect(Does.HURT, e -> e.amount = 10)), 5);
        play.cast(FIRST | Orders.pointer(5));
        assertEquals(1, play.all(Look.ZONE).size());
        assertEquals(play.enemy().x(), play.all(Look.ZONE).getFirst().x(), 0.8f);
        play.rest(4);
        assertEquals(0, play.all(Look.ZONE).size());
        assertEquals(0.97f, play.enemy().health(), 0.001f, "at once, and after one and two seconds");
        for (int i = 0; i < 60; i++) {
            play.cast(FIRST | Orders.pointer(5));
            play.rest(0.35f);
            assertTrue(play.all(Look.ZONE).size() <= GameAbility.MOST_HELPERS);
        }
    }

    @Test
    void itIsPaidAtOnceAndADodgeBreaksItOff() {
        GameAbility made = ability("Test", Shape.AROUND, a -> {
            a.prepare = 1;
            a.radius = 5;
        }, effect(Does.HURT, e -> { }));
        Play play = facing(made, 3);
        play.cast(FIRST);
        assertEquals(35, play.stat(1, "mana"), 1);
        assertTrue(play.stat(1, "prepLeft") > 0.9f);
        assertEquals(List.of(1L, 0L), List.of(play.happened(Look.PREPARES), play.happened(Look.CASTS)));
        play.rest(0.8f);
        assertEquals(1, play.enemy().health());
        play.rest(0.3f);
        assertEquals(0.98f, play.enemy().health(), 0.001f);
        play.rest(6);
        play.cast(FIRST);
        play.press(1, 0, 1, EAST, DODGE);
        play.tick();
        play.rest(2);
        assertEquals(0.98f, play.enemy().health(), 0.001f, "it was broken off");
        assertEquals(0, play.stat(1, "preparing"));
    }

    /** A save in the middle keeps the rests, the shield, the helpers and what stays, and gives back what was about to happen. */
    @Test
    void theMiddleOfAMatchIsKept() {
        GameAbility helps = ability("Pack", Shape.POINTER, a -> {
            a.stays = 9;
            a.cost = 10;
            a.rest = 30;
        }, effect(Does.CALL, e -> e.seconds = 20), effect(Does.SHIELD, e -> e.seconds = 20)), late = ability("Late", Shape.AROUND, a -> {
            a.prepare = 2;
            a.cost = 20;
        });
        Scene level = level(helps, late);
        Play play = new Play(level, new Progress(), "Ana");
        play.cast(FIRST | Orders.pointer(1));
        play.rest(1);
        play.cast(CrystalDepthsGame.SECOND);
        play.rest(0.5f);
        assertTrue(play.stat(1, "preparing") > 0);
        play.game.keep();
        Play next = new Play(level, play.saved, "Ana");
        assertEquals(List.of(1, 1), List.of(next.all(Look.ZONE).size(), next.all(Look.ALLY).size()));
        assertEquals(play.stat(1, "guard"), next.stat(1, "guard"));
        assertEquals(play.stat(1, "rest1"), next.stat(1, "rest1"), 0.1f);
        assertEquals(0, next.stat(1, "preparing") + next.stat(1, "rest2"));
        assertEquals(play.stat(1, "mana") + 20, next.stat(1, "mana"), 0.5f);
        next.rest(9);
        assertEquals(List.of(0, 1), List.of(next.all(Look.ZONE).size(), next.all(Look.ALLY).size()), "each one only the time that it had left");
        // The game may have changed meanwhile, and the file too.
        Play without = new Play(level(late), play.saved, "Ana");
        assertEquals(0, without.all(Look.ZONE).size() + without.all(Look.ALLY).size());
        for (String wild : List.of("1e30", "NaN", "-5", "\"Infinity\"")) {
            Progress edited = GSON.fromJson(GSON.toJson(play.saved).replaceAll("\"(guard|guardLeft|seconds|x|y|z)\":[-0-9.E]+", "\"$1\":" + wild), Progress.class);
            new Play(level, edited, "Ana").rest(1);
        }
    }

    /** The file comes from anybody. */
    @Test
    void aWildFileIsHeldBack() {
        for (float wild : new float[] {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 1e6f, -1e6f, 0}) for (Shape shape : Shape.values()) {
            GameAbility made = ability("Test", shape, a -> {
                a.cost = a.rest = a.prepare = a.range = a.radius = a.width = a.speed = a.height = a.stays = wild;
                a.howMany = Integer.MAX_VALUE;
                a.item = a.throwsItem = "minecraft:nothing";
                a.particles = a.sound = "../../x";
                a.text = "x".repeat(9000);
            });
            for (int i = 0; i < 2000; i++) {
                Effect effect = effect(Does.values()[i % Does.values().length], e -> {
                    e.amount = e.metres = e.seconds = wild;
                    e.level = e.howMany = Integer.MAX_VALUE;
                    e.status = e.calls = "ender_dragon";
                    e.signal = "sesame";
                });
                made.does.add(effect);
            }
            GameAbility held = made.checked();
            assertEquals(GameAbility.MOST_EFFECTS, held.does.size());
            assertTrue(held.text.length() <= GameAbility.MAX_TEXT);
            for (float value : new float[] {held.cost, held.rest, held.prepare, held.range, held.radius, held.width, held.speed(), held.seconds(), held.height, held.stays}) assertTrue(Float.isFinite(value) && value >= 0 && value <= 1000, value + "");
            assertTrue(held.howMany <= 9 && held.rest >= 0.3f && held.range >= 1);
            // No file can say these.
            if (!Float.isFinite(wild)) continue;
            assertThrows(IllegalArgumentException.class, () -> facing(made, 2), "nobody writes so many");
            made.does.subList(GameAbility.MOST_EFFECTS, made.does.size()).clear();
            Play play = facing(made, 2);
            for (int i = 0; i < 40; i++) {
                play.cast(FIRST | Orders.pointer(4));
                play.rest(0.1f);
            }
            assertTrue(play.game.entities().size() < 80, "" + play.game.entities().size());
            assertTrue(Float.isFinite(play.of(1).x() + play.of(1).y() + play.of(1).z()));
        }
        GameAbility nothing = new GameAbility();
        nothing.does = null;
        nothing.name = nothing.text = nothing.item = nothing.shape = nothing.throwsItem = nothing.particles = nothing.sound = null;
        assertEquals(0, nothing.checked().does.size());
    }

    /** Helpers are few, nobody attacks them, and none of them calls others. */
    @Test
    void helpersAreFew() {
        GameAbility made = ability("Test", Shape.AROUND, a -> {
            a.cost = 0;
            a.rest = 0.3f;
        }, effect(Does.CALL, e -> {
            e.howMany = 3;
            e.seconds = 30;
        }), effect(Does.CALL, e -> {
            e.howMany = 3;
            e.seconds = 30;
            e.calls = "cat";
        }));
        Scene level = level(made);
        String[] names = {"Ana", "Leo", "Eva", "Tom"};
        Play play = new Play(level, new Progress(), names);
        for (int round = 0; round < 60; round++) {
            for (int id = 1; id <= names.length; id++) play.press(id, 0, 0, EAST, round % 2 == 0 ? FIRST : 0);
            play.tick();
            for (int i = 0; i < 6; i++) play.tick();
        }
        int many = play.all(Look.ALLY).size();
        assertTrue(many > 3 && many <= 12, "" + many);
        for (String mob : GameAbility.HELPERS) assertNotNull(dev.deritu.blockgine.minecraft.Mobs.size(mob), mob);
    }

    @Test
    void onlyFriendlyFireHurtsACompanion() {
        for (boolean friendly : new boolean[] {false, true}) {
            Scene level = level(ability("Test", Shape.AROUND, a -> a.radius = 8, effect(Does.HURT, e -> { }), effect(Does.STATUS, e -> e.status = "slowness")));
            add(level, 0, 0, new Goal()).friendlyFire = friendly;
            Play play = new Play(level, new Progress(), "Ana", "Leo");
            play.rest(4);
            play.cast(FIRST);
            assertEquals(friendly ? 0.9f : 1, play.of(2).health(), 0.001f);
            assertEquals(friendly, play.stat(2, Status.SLOWNESS.stat) > 0);
            assertEquals(1, play.of(1).health());
        }
    }

    /** Where nobody fights, only what hurts nobody happens. */
    @Test
    void wherePeopleDoNotFightItOnlyHelps() {
        Scene level = level(ability("Test", Shape.DASH, a -> { }, effect(Does.HURT, e -> { }), effect(Does.STATUS, e -> e.status = "speed")));
        add(level, 0, 0, new Goal()).noFighting = true;
        Play play = new Play(level, new Progress(), "Ana");
        float x = play.of(1).x();
        play.cast(FIRST);
        play.rest(1);
        assertTrue(play.of(1).x() > x + 2);
        assertTrue(play.stat(1, Status.SPEED.stat) > 0);
    }

    /** One that is gone, or that the check complains about, is no ability, and one of always wins. */
    @Test
    void namesAreFoundOrNothingHappens() {
        Scene level = level(ability("Boom", Shape.AROUND, a -> { }), ability("boom ", Shape.DASH, a -> { }), ability("leap", Shape.BLINK, a -> { }), ability("  ", Shape.BLINK, a -> { }));
        OwnAbilities all = OwnAbilities.of(level);
        assertEquals(1, all.own().size());
        assertSame(all.find(" BOOM"), all.at(OwnAbilities.FIRST));
        assertSame(Ability.LEAP, all.find("leap"));
        assertNull(all.find("gone"));
        for (int number : new int[] {-1, 0, 10, 99, 101, Integer.MAX_VALUE}) assertNull(all.own(number));
        Scene without = Level.blank(1);
        add(without, 0, 0, hero("Gone", "leap"));
        Play play = new Play(without, new Progress(), "Ana");
        for (int i = 0; i < 10; i++) play.cast(FIRST);
        assertEquals(List.of(0f, (float) Ability.LEAP.number()), List.of(play.stat(1, "ability1"), play.stat(1, "ability2")));
        assertEquals("", HeroKind.of(without, false).getFirst().first);
        Scene many = Level.blank(1);
        for (int i = 0; i < 200; i++) many.create("ability").add(ability("Number " + i, Shape.AROUND, a -> { }));
        assertEquals(OwnAbilities.MOST, OwnAbilities.of(many).own().size());
    }

    /** Those that stand in the editor to start from do about the same as the ones of always. */
    @Test
    void theOnesToStartFromAreLikeTheirOriginals() {
        for (var item : AbilityShelf.items(from -> (GameAbility) Level.serializer().copy(from), text -> text)) {
            Scene scene = new Scene();
            scene.create("other").add(ability("Whirlpool", Shape.AROUND, a -> { }));
            var entity = scene.create("made");
            item.fill().accept(entity);
            GameAbility made = entity.get(GameAbility.class);
            assertEquals(List.of(), made.impossible(), made.name);
            for (Effect effect : made.does) assertEquals(List.of(), effect.impossible(), made.name);
            assertSame(made.checked().name, OwnAbilities.of(List.of(made)).own().getFirst().name.equals(made.name) ? made.checked().name : null, made.name);
            for (Ability usual : Ability.values()) if (usual.title.equals(item.name())) {
                assertEquals(List.of(usual.cost, usual.rest), List.of(made.cost, made.rest), made.name);
                assertEquals(usual.speed, made.checked().speed(), 1, made.name);
                assertEquals(usual.moves(), made.moves(), made.name);
            }
            Play play = facing(made, 3);
            play.cast(FIRST | Orders.pointer(3));
            play.rest(1.5f);
            assertTrue(play.happened(Look.CASTS) == 1, made.name);
        }
    }
}
