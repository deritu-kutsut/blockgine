package dev.deritu.crystaldepths;

import dev.deritu.crystaldepths.Mason.Look;
import dev.deritu.blockgine.logic.Hazard;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.Sky;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.PointLight;
import dev.deritu.blockgine.scene.Scene;
import java.util.List;
import java.util.function.Supplier;

/** Small levels to start from, one for each other way to play that a {@link Goal} knows and one with enemies that get everywhere. All that is in them is in the editor too. */
public enum Samples {
    LAST_STAND("Last stand", Samples::stand),
    LONG_RUN("The long run", Samples::run),
    UP_THE_CLIFF("Up the cliff", Samples::cliff),
    TWO_BANNERS("Two banners", Samples::banners),
    NOWHERE_TO_HIDE("Nowhere to hide", Samples::island),
    STARS("Stars above the clouds", Samples::stars, Samples::light);

    private static final float NORTH = (float) Math.PI, EAST = (float) Math.PI / 2;

    public final String title;
    private final Supplier<Scene> maker;
    private final Supplier<GameRules> ruler;

    Samples(String title, Supplier<Scene> maker) {
        this(title, maker, () -> null);
    }

    Samples(String title, Supplier<Scene> maker, Supplier<GameRules> ruler) {
        this.title = title;
        this.maker = maker;
        this.ruler = ruler;
    }

    /** The rules of the game that it is made for, or null when it is played with any. */
    GameRules rules() {
        return ruler.get();
    }

    /** Whether it is another kind of game, with rules that take the place of those that there are. */
    public boolean ruled() {
        return ruler.get() != null;
    }

    /** The level as it is played, with its rules in it. */
    Scene played() {
        Scene level = make();
        if (rules() != null) rules().play(level);
        return level;
    }

    Scene make() {
        return maker.get();
    }

    private static Goal goal(Mason m, String kind, Angle view) {
        Goal goal = m.place("goal", 0, 0, 0).add(new Goal());
        goal.kind = kind;
        goal.view = Angle.NAMES.get(view.ordinal());
        return goal;
    }

    private static void wave(Goal goal, int number, String enemy, int howMany) {
        Goal.Wave wave = new Goal.Wave();
        wave.wave = number;
        wave.enemy = enemy;
        wave.howMany = howMany;
        goal.waves.add(wave);
    }

    private static void carry(Goal goal, String item, int howMany) {
        Goal.Thing thing = new Goal.Thing();
        thing.item = item;
        thing.howMany = howMany;
        goal.carries.add(thing);
    }

    /** {@code turned} is for one that is crossed from west to east. */
    private static void checkpoint(Mason m, int order, float seconds, float x, float y, float z, float width, boolean turned) {
        Entity entity = m.place("checkpoint " + order, x, y, z);
        if (turned) entity.transform.yaw(EAST);
        Checkpoint checkpoint = entity.add(new Checkpoint());
        checkpoint.order = order;
        checkpoint.seconds = seconds;
        checkpoint.width = width;
    }

    /** The hour stays, or a level that is played for long would end in the dark. */
    private static void sky(Mason m, float hour) {
        m.place("sky", 0, 0, 0).add(new Sky()).hour = hour;
    }

    private static void start(Mason m, float x, float y, float z, float yaw) {
        m.spawn("start", x, y, z).transform.yaw(yaw);
    }

    /** Four waves in a court with three gates, seen from above. */
    private static Scene stand() {
        Mason m = new Mason(Theme.NETHER_FORTRESS, 11);
        // Dark mobs are hard to see over the dark bricks of the theme, so those are only around.
        Look nether = Look.of(Theme.NETHER_FORTRESS, "netherrack");
        Look look = new Look(Theme.mix("polished_andesite*5,andesite*2,smooth_stone"), nether.border(), nether.wall(), nether.band(), nether.crown(), nether.rock(), nether.bed(), nether.pillar(), nether.stairs(), nether.rough());
        m.look(look, 5);
        m.round(-12, -9, 12, 9, 0);
        // Where they come from.
        m.floor(-16, -2, -11, 2, 0);
        m.floor(11, -2, 16, 2, 0);
        m.floor(-2, -13, 2, -8, 0);
        m.build();
        for (int x : new int[] {-6, 5}) for (int z : new int[] {-5, 4}) m.pillar(x, z, look);
        for (int x : new int[] {-7, 6}) m.torch(x, -9);
        for (int x : new int[] {-14, 13}) m.torch(x, -2);
        m.torch(0, -13);
        m.light(0, 3, 3, 14);
        for (int x : new int[] {-9, 9}) for (int z : new int[] {-6, 6}) m.light(x, 3, z, 9);
        sky(m, 17.2f);
        m.air(0, 0, 0, 10);
        m.area(0, -16, -13, 16, 9, 0, 6);
        start(m, 0, 0, 4, NORTH);
        // The first two are there from the beginning, and the waves call others like them by their name.
        m.foe("zombie", -4, 0, -5);
        m.foe("skeleton", 4, 0, -5);
        for (float[] at : new float[][] {{-14, 0}, {14, 0}, {0, -11}}) m.place("place for waves", at[0], 0, at[1]).add(new WavePlace());
        m.item("golden apple", 0, 0, 0, "golden_apple", 1);
        Goal goal = goal(m, Goal.WAVES, Angle.TOP);
        goal.lives = 5;
        goal.rest = 6;
        goal.experience = true;
        carry(goal, "bow", 1);
        carry(goal, "arrow", 32);
        carry(goal, "bread", 3);
        wave(goal, 1, "zombie", 2);
        wave(goal, 2, "zombie", 2);
        wave(goal, 2, "skeleton", 1);
        wave(goal, 3, "zombie", 2);
        wave(goal, 3, "skeleton", 2);
        wave(goal, 4, "warrior", 1);
        return m.scene;
    }

    /** Once around a ruin against the clock, with the camera behind. Nobody fights. */
    private static Scene run() {
        Mason m = new Mason(Theme.DESERT_TEMPLE, 23);
        m.walled = true;
        m.look(Look.of(Theme.DESERT_TEMPLE, "sand"), 5);
        m.floor(0, 0, 9, 8, 0);
        m.floor(9, 2, 26, 6, 0);
        m.hole(15, 2, 17, 6, 0);
        m.hole(21, 2, 23, 6, 0);
        m.floor(26, 0, 36, 10, 0);
        // Up to the north, and west over the wall.
        m.stairs(29, -4, 33, 0, 0, 'n');
        m.floor(29, -20, 33, -4, 4);
        m.hole(29, -12, 33, -10, 4);
        m.floor(26, -30, 36, -20, 4);
        m.floor(16, -27, 26, -23, 4);
        m.hole(20, -27, 23, -23, 4);
        m.stairs(12, -27, 16, -23, 0, 'e');
        m.floor(2, -30, 12, -20, 0);
        m.floor(5, -20, 9, -16, 0);
        m.floor(2, -16, 12, -7, 0);
        m.build();
        for (int[] at : new int[][] {{2, 0}, {6, 0}, {11, 2}, {18, 2}, {24, 2}, {27, 0}, {34, 0}, {28, -30}, {33, -30}, {18, -27}, {24, -27}, {4, -30}, {9, -30}, {3, -16}, {10, -16}}) m.torch(at[0], at[1]);
        m.air(18, 0, -10, 16);
        sky(m, 9);
        m.area(0, -1, -31, 37, 11, 0, 12);
        start(m, 3, 0, 4, EAST);
        // They only stand in the way.
        m.foe("husk", 31, 4, -25);
        m.foe("husk", 7, 0, -25);
        checkpoint(m, 1, 6, 27, 0, 4, 4, true);
        checkpoint(m, 2, 6, 31, 4, -19, 4, false);
        checkpoint(m, 3, 6, 11, 0, -25, 4, true);
        checkpoint(m, 4, 0, 7, 0, -11, 6, false);
        m.item("sugar", 34, 0, 8, "sugar", 1);
        Goal goal = goal(m, Goal.RACE, Angle.BEHIND);
        goal.jump = 1.5f;
        goal.seconds = 20;
        goal.noFighting = true;
        return m.scene;
    }

    /** From ledge to ledge up a cliff, seen from the side. Its blocks are put one by one: rock around it would hide it from the south. */
    private static Scene cliff() {
        Mason m = new Mason(Theme.LUSH_CAVES, 37);
        // From, to and how high each ledge is. Between two of them there is nothing.
        int[][] ledges = {{0, 9, 0}, {11, 17, 1}, {19, 24, 2}, {27, 37, 2}, {39, 43, 3}, {52, 60, 3}, {62, 65, 4}, {67, 70, 5}, {72, 84, 6}};
        for (int[] at : ledges) {
            m.fill(at[0], at[2] - 5, 0, at[1], at[2] - 1, 5, "stone*4,mossy_cobblestone,andesite");
            m.fill(at[0], at[2] - 1, 0, at[1], at[2], 5, "moss_block*4,grass_block*2");
            m.scatter(at[0], 0, at[1], 1, at[2], "fern", 0.35f);
        }
        // The cliff itself, which is only behind.
        m.fill(-3, -9, -4, 87, 13, -1, "stone*6,andesite*2,mossy_cobblestone,moss_block");
        m.fill(-3, 13, -4, 87, 14, -1, "moss_block*3,grass_block");
        for (int x = 3; x < 84; x += 9) m.light(x, 7, 1, 11);
        // Nobody walks out of it to either side, nor to the south.
        side(m, 42, -0.5f, 90, 1);
        side(m, 42, 5.5f, 90, 1);
        side(m, -0.5f, 2.5f, 1, 7);
        side(m, 84.5f, 2.5f, 1, 7);
        sky(m, 11);
        m.air(20, 1, 2, 12);
        m.air(62, 4, 2, 12);
        m.area(0, -1, -1, 85, 6, -4, 24);
        start(m, 2, 0, 2.5f, EAST);
        Entity raft = m.place("platform", 45, 2.7f, 2.5f);
        raft.add(Mason.model("platform"));
        raft.add(new BoxCollider(3, 0.3f, 3));
        Mover mover = raft.add(new Mover());
        mover.moveX = 5;
        mover.seconds = 3;
        mover.loop = true;
        m.foe("slime", 32, 2, 2.5f);
        m.foe("slime", 56, 3, 2.5f);
        for (float[] at : new float[][] {{10, 2}, {14, 1}, {18, 3}, {25.5f, 4}, {30, 2}, {38, 4}, {48, 4.5f}, {61, 5}, {66, 6}, {71, 7}}) coins(m, at[0], at[1]);
        checkpoint(m, 1, 0, 28, 2, 2.5f, 5, true);
        checkpoint(m, 2, 0, 53, 3, 2.5f, 5, true);
        checkpoint(m, 3, 0, 80, 6, 2.5f, 5, true);
        m.place("light of the end", 80, 8, 2.5f).add(new PointLight(1.6f, 1.4f, 0.6f, 10, 0, 0.1f));
        Goal goal = goal(m, Goal.RACE, Angle.SIDE);
        goal.jump = 1.6f;
        goal.text = "Get to the top of the cliff";
        return m.scene;
    }

    private static void coins(Mason m, float x, float y) {
        Entity pile = m.place("pile of coins", x, y, 2.5f);
        pile.add(new Pickup()).coins = 5;
        pile.add(Mason.model("coin_stack_medium"));
    }

    private static void side(Mason m, float x, float z, float width, float depth) {
        m.place("solid box", x, -10, z).add(new BoxCollider(width, 40, depth));
    }

    /** Nobody fights and nobody carries anything: three hearts, long jumps and stars. */
    private static GameRules light() {
        GameRules rules = GameRules.start(1);
        rules.weight = 0.45f;
        rules.jump = 2.4f;
        rules.speed = 1.1f;
        rules.coinName = "Stars";
        rules.coinItem = "nether_star";
        rules.comesBack = GameRules.THERE;
        return rules;
    }

    /** Islands around nothing, to jump over and to gather what is on them. */
    private static Scene stars() {
        Mason m = new Mason(Theme.THE_END, 53);
        // From, to and how high each one is. Between two of them there is nothing.
        int[][] islands = {{0, 0, 8, 8, 0}, {11, 1, 17, 7, 1}, {20, 0, 27, 7, 2}, {20, -10, 27, -3, 3}, {11, -10, 17, -4, 4}, {0, -12, 8, -3, 5}};
        for (int[] at : islands) {
            m.fill(at[0], at[4] - 1, at[1], at[2], at[4], at[3], "end_stone*5,end_stone_bricks");
            // Smaller and smaller below, as if something had torn them out.
            for (int down = 1; down < 4; down++) if (at[2] - at[0] > 2 * down) m.fill(at[0] + down, at[4] - 1 - down, at[1] + down, at[2] - down, at[4] - down, at[3] - down, "end_stone");
            for (int[] corner : new int[][] {{at[0], at[1]}, {at[2] - 1, at[1]}}) m.fill(corner[0], at[4], corner[1], corner[0] + 1, at[4] + 1, corner[1] + 1, "end_rod");
            m.light((at[0] + at[2]) / 2f, at[4] + 3, (at[1] + at[3]) / 2f, 12);
        }
        sky(m, 22);
        m.air(13, 3, -2, 20);
        m.area(0, -4, -16, 31, 12, -4, 24);
        start(m, 2, 0, 4, EAST);
        for (float[] at : new float[][] {{5, 0, 2}, {5, 0, 6}, {14, 1, 4}, {22, 2, 2}, {25, 2, 5}, {23.5f, 3, -5}, {22, 3, -8}, {14, 4, -7}, {6, 5, -5}, {2, 5, -9}}) m.place("star", at[0], at[1], at[2]).add(new Pickup()).coins = 1;
        // Between the last ones something burns.
        Entity fire = m.place("magma", 23.5f, 3, -6.5f);
        Hazard burns = fire.add(new Hazard());
        burns.width = 2;
        burns.depth = 1;
        burns.height = 0.6f;
        burns.damage = 1;
        fire.add(Level.embers(2)).sprite = "flame";
        m.fill(22, 2, -7, 25, 3, -6, "magma_block");
        Goal goal = goal(m, Goal.COLLECT, Angle.BEHIND);
        goal.item = "coins";
        goal.count = 10;
        goal.text = "Gather all the stars";
        return m.scene;
    }

    /** {@code side} is -1 for the west and 1 for the east: what one team has, the other has too, turned half around. */
    private static void camp(Mason m, int side, int team, String color) {
        int x = side * 15;
        m.fill(x - 2, -1, -2, x + 2, 0, 2, color + "_concrete");
        TeamFlag flag = m.place("flag of " + color, x, 0, 0).add(new TeamFlag());
        flag.team = team;
        for (int z : new int[] {-6, 6}) {
            Entity place = m.place("place of " + color, side * 16.5f, 0, z);
            place.transform.yaw(-side * EAST);
            place.add(new TeamPlace()).team = team;
        }
        // Something to hide behind in front of the flag, and in the lanes.
        m.fill(side == 1 ? 10 : -11, 0, -2, side == 1 ? 11 : -10, 2, 2, "stone_bricks*3,cracked_stone_bricks,mossy_stone_bricks");
        m.fill(side == 1 ? 5 : -8, 0, side == 1 ? 4 : -5, side == 1 ? 8 : -5, 2, side == 1 ? 5 : -4, "stone_bricks*3,cracked_stone_bricks,mossy_stone_bricks");
        m.fill(side == 1 ? 3 : -4, 0, side == 1 ? -8 : 5, side == 1 ? 4 : -3, 2, side == 1 ? -5 : 8, "stone_bricks*3,cracked_stone_bricks,mossy_stone_bricks");
        m.light(x, 3, 0, 11);
        for (int z : new int[] {-9, 8}) m.torch(side == 1 ? 13 : -14, z);
    }

    /** One team against another for the flags, with two ways around the middle. */
    private static Scene banners() {
        Mason m = new Mason(Theme.LUSH_CAVES, 71);
        m.look(Look.of(Theme.LUSH_CAVES, "stone"), 4);
        m.floor(-18, -9, 18, 9, 0);
        m.build();
        for (int z : new int[] {-3, 2}) m.pillar(-1, z, Look.of(Theme.LUSH_CAVES, "stone"));
        camp(m, -1, 1, "red");
        camp(m, 1, 2, "blue");
        m.light(0, 3, 0, 14);
        sky(m, 12);
        m.air(0, 0, 0, 12);
        m.area(0, -19, -10, 19, 10, 0, 6);
        start(m, 0, 0, 0, NORTH);
        m.item("golden apple", 0, 0, 0, "golden_apple", 1);
        Goal goal = goal(m, Goal.FLAGS, Angle.TOP);
        for (String color : List.of("red", "blue")) {
            Goal.Team team = new Goal.Team();
            team.color = color;
            goal.teams.add(team);
        }
        goal.points = 3;
        goal.seconds = 300;
        carry(goal, "bow", 1);
        carry(goal, "arrow", 16);
        carry(goal, "bread", 2);
        return m.scene;
    }

    /** A yard with a gap, a pool and a pit around it, and somebody in each who gets over it in their own way. */
    private static Scene island() {
        Mason m = new Mason(Theme.LUSH_CAVES, 71);
        String stone = "stone_bricks*5,mossy_stone_bricks*2,cracked_stone_bricks", rock = "stone*4,mossy_cobblestone,andesite";
        // The yard, and the ledge at the other side of the gap.
        m.fill(-8, -5, -7, 8, -1, 6, rock);
        m.fill(-8, -1, -7, 8, 0, 6, stone);
        m.fill(-17, -5, -7, -10, -1, 6, rock);
        m.fill(-17, -1, -7, -10, 0, 6, stone);
        // The pool, as deep as the pit.
        m.fill(8, -5, -7, 17, -4, 6, "gravel*3,sand,clay");
        m.fill(16, -4, -7, 17, 0, 6, stone);
        m.fill(8, -4, -7, 16, 0, -6, stone);
        m.fill(8, -4, 5, 16, 0, 6, stone);
        m.fill(8, -4, -6, 16, 0, 5, "water");
        for (int[] at : new int[][] {{9, -4}, {12, 1}, {14, -5}, {11, 3}}) m.fill(at[0], -4, at[1], at[0] + 1, -2, at[1] + 1, "sea_lantern");
        // The pit to the south, with a ladder for whoever falls in.
        m.fill(-8, -5, 6, 8, -4, 14, stone);
        m.fill(-9, -5, 6, -8, 0, 15, stone);
        m.fill(8, -5, 6, 9, 0, 15, stone);
        m.fill(-9, -5, 14, 9, -2, 15, stone);
        for (int y = -4; y < 0; y++) for (int x = -1; x < 1; x++) m.put(x, y, 6, "ladder[facing=south]");
        for (int[] at : new int[][] {{-8, -7}, {7, -7}, {-17, -7}, {16, -7}, {-17, 5}, {16, 5}}) m.fill(at[0], 0, at[1], at[0] + 1, 1, at[1] + 1, "lantern");
        // Nobody walks out of it, and nothing falls between the yard and the ledge.
        side(m, 0, -7.5f, 40, 1);
        side(m, -17.5f, 4, 1, 24);
        side(m, 17.5f, 4, 1, 24);
        side(m, -13.5f, 6.5f, 9, 1);
        side(m, 13.5f, 6.5f, 9, 1);
        side(m, 0, 15.5f, 40, 1);
        for (int[] at : new int[][] {{0, 0}, {-13, 0}, {12, 0}, {-4, 10}, {4, 10}}) m.light(at[0], at[1] == 10 ? -1 : 3, at[1], 12);
        sky(m, 17.5f);
        m.air(0, 0, 0, 14);
        m.area(0, -18, -8, 18, 16, -6, 14);
        start(m, 0, 0, -3, 0);
        foe(m, "husk", -14, 0, -3);
        foe(m, "husk", -14, 0, 2);
        foe(m, "drowned", 14, -4, -2);
        foe(m, "drowned", 14, -4, 2.5f);
        foe(m, "spider", -4, -4, 11);
        foe(m, "spider", 4, -4, 11);
        Goal goal = goal(m, Goal.SURVIVE, Angle.TOP);
        goal.seconds = 40;
        goal.lives = 5;
        goal.text = "Hold out: they jump, climb and swim";
        return m.scene;
    }

    /** One that does what its mob can do to get to the players. */
    private static void foe(Mason m, String mob, float x, float y, float z) {
        MobFoes.agile(m.foe(mob, x, y, z), mob);
    }

    static List<String> titles() {
        return List.of(values()).stream().map(sample -> sample.title).toList();
    }
}
