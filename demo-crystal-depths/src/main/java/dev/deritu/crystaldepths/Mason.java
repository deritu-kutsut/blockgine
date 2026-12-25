package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.Liquid;
import dev.deritu.blockgine.logic.Message;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.ParticleEmitter;
import dev.deritu.blockgine.logic.Push;
import dev.deritu.blockgine.logic.Pushable;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.minecraft.MobFiles;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.PointLight;
import dev.deritu.blockgine.scene.Scene;
import java.util.Arrays;
import java.util.List;

/**
 * Builds a level by hand out of floors, water, holes and stairs seen from above, and raises the walls around them by itself, with rock behind.
 * As in {@link DungeonBlocks} nothing has a roof, and no wall hides the floor behind it from the camera, which looks from the south. Everything
 * it leaves in the level is something that the editor has.
 */
final class Mason {
    /** What a room is made of. The pillars go from the foot to the head. */
    record Look(Theme.Mix floor, Theme.Mix border, Theme.Mix wall, Theme.Mix band, Theme.Mix crown, Theme.Mix rock, Theme.Mix bed, List<String> pillar, String stairs, boolean rough) {
        static Look of(Theme theme, String bed) {
            return new Look(theme.floor, theme.border, theme.wall, theme.band, theme.crown, theme.rock, Theme.mix(bed), theme.pillar, theme.stairs, theme.cave);
        }
    }

    private static final int SIZE = 320, HALF = SIZE / 2, ROCK = 3, HIDDEN = 12;
    private static final byte NONE = 0, FLOOR = 1, WATER = 2, OPEN = 3, HOLE = 4, STAIRS = 5;
    private static final int[][] AROUND = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

    final Scene scene = new Scene();
    final BlockGrid grid;
    private final Theme theme;
    private final int salt;
    private final byte[] kind = new byte[SIZE * SIZE];
    private final short[] level = new short[SIZE * SIZE], bottom = new short[SIZE * SIZE], tops = new short[SIZE * SIZE], heights = new short[SIZE * SIZE];
    private final char[] climb = new char[SIZE * SIZE];
    private final Look[] looks = new Look[SIZE * SIZE];
    /** The first and the last cells of the plan, because most of it is empty and a level is made in one frame. */
    private int west = HALF, north = HALF, east = -HALF, south = -HALF;
    /** What the next floors are like, and how high the walls around them go. */
    private Look look;
    private int high = 5;
    /** How strong the lights are, next to those of the theme. Snow needs less. */
    float dim = 1;
    /** Whether the walls go up as far as their look says, also where they hide a floor from above: for another camera, or for players that jump. */
    boolean walled;

    Mason(Theme theme, int salt) {
        this.theme = theme;
        this.salt = salt;
        Entity blocks = scene.create("Blocks");
        grid = blocks.add(new BlockGrid());
        grid.swimAndClimb = true;
        blocks.add(new Scenery()).theme = theme.id;
        Arrays.fill(tops, Short.MIN_VALUE);
    }

    private static int at(int x, int z) {
        if (Math.max(Math.abs(x), Math.abs(z)) >= HALF) throw new IllegalArgumentException("Too far: " + x + " " + z);
        return (z + HALF) * SIZE + x + HALF;
    }

    // ---- The plan, before build(). Every place goes from its first cell to the one before its last. ----

    Mason look(Look look, int high) {
        this.look = look;
        this.high = high;
        return this;
    }

    private void cell(int x, int z, byte what, int y, int under) {
        int i = at(x, z);
        kind[i] = what;
        level[i] = (short) y;
        bottom[i] = (short) under;
        looks[i] = look;
        heights[i] = (short) high;
        west = Math.min(west, x);
        north = Math.min(north, z);
        east = Math.max(east, x);
        south = Math.max(south, z);
    }

    private void fill(int x0, int z0, int x1, int z1, byte what, int y, int under) {
        for (int z = z0; z < z1; z++) for (int x = x0; x < x1; x++) cell(x, z, what, y, under);
    }

    void floor(int x0, int z0, int x1, int z1, int y) {
        fill(x0, z0, x1, z1, FLOOR, y, y);
    }

    /** The same without its corners. */
    void round(int x0, int z0, int x1, int z1, int y) {
        float cx = (x0 + x1) / 2f, cz = (z0 + z1) / 2f, rx = (x1 - x0) / 2f, rz = (z1 - z0) / 2f;
        for (int z = z0; z < z1; z++) for (int x = x0; x < x1; x++) {
            double far = Math.pow(Math.abs(x + 0.5f - cx) / rx, 3) + Math.pow(Math.abs(z + 0.5f - cz) / rz, 3);
            if (far < 1.05f + (look.rough ? luck(x / 2, 1, z / 2) * 0.25f : 0.1f)) cell(x, z, FLOOR, y, y);
        }
    }

    /** Still water, up to a hand under the floor {@code y}, so many blocks deep. */
    void water(int x0, int z0, int x1, int z1, int y, int deep) {
        fill(x0, z0, x1, z1, WATER, y, y - deep);
    }

    /** The bed of a water that is an object of its own, such as one with a current. */
    void bed(int x0, int z0, int x1, int z1, int y, int deep) {
        fill(x0, z0, x1, z1, OPEN, y, y - deep);
    }

    void hole(int x0, int z0, int x1, int z1, int y) {
        fill(x0, z0, x1, z1, HOLE, y, y);
    }

    /** One block up for each cell towards {@code to}, which is n, s, e or w. The lowest one stands on {@code y}. */
    void stairs(int x0, int z0, int x1, int z1, int y, char to) {
        for (int z = z0; z < z1; z++) for (int x = x0; x < x1; x++) {
            int step = switch (to) {
                case 'n' -> z1 - 1 - z;
                case 's' -> z - z0;
                case 'e' -> x - x0;
                default -> x1 - 1 - x;
            };
            cell(x, z, STAIRS, y + step, y + step);
            climb[at(x, z)] = to;
        }
    }

    void rock(int x0, int z0, int x1, int z1) {
        fill(x0, z0, x1, z1, NONE, 0, 0);
    }

    // ---- Blocks ----

    void put(int x, int y, int z, String block) {
        grid.set(x, y, z, block == null ? null : "minecraft:" + block);
    }

    void fill(int x0, int y0, int z0, int x1, int y1, int z1, String mix) {
        Theme.Mix blocks = mix == null ? null : Theme.mix(mix);
        for (int y = y0; y < y1; y++) for (int z = z0; z < z1; z++) for (int x = x0; x < x1; x++) put(x, y, z, blocks == null ? null : pick(blocks, x, y, z));
    }

    /** Something small on the floor here and there, where there is nothing yet. */
    void scatter(int x0, int z0, int x1, int z1, int y, String block, float often) {
        for (int z = z0; z < z1; z++) for (int x = x0; x < x1; x++) if (luck(x, y + 40, z) * 0.6f + luck(x / 3, y + 41, z / 3) * 0.4f < often + 0.15f && grid.get(x, y, z) == null) put(x, y, z, block);
    }

    /** From 0 to 1, always the same for a place. */
    float luck(int x, int y, int z) {
        int h = x * 0x1f1f1f1f ^ y * 0x5bd1e995 ^ z * 0x27d4eb2d ^ salt * 0x165667b1;
        h = (h ^ h >>> 15) * 0x2c1b3c6d;
        h = (h ^ h >>> 12) * 0x297a2d39;
        return ((h ^ h >>> 15) & 0xffffff) / (float) 0x1000000;
    }

    /** Patches some blocks wide with ragged edges. */
    private String pick(Theme.Mix mix, int x, int y, int z) {
        float wide = 4, px = x / wide, py = y / wide, pz = z / wide, sum = 0;
        int x0 = (int) Math.floor(px), y0 = (int) Math.floor(py), z0 = (int) Math.floor(pz);
        for (int i = 0; i < 8; i++) {
            int ix = x0 + (i & 1), iy = y0 + (i >> 1 & 1), iz = z0 + (i >> 2);
            sum += luck(ix, iy, iz) * (1 - Math.abs(px - ix)) * (1 - Math.abs(py - iy)) * (1 - Math.abs(pz - iz));
        }
        float even = Math.clamp((sum - 0.5f) * 1.7f + 0.5f, 0, 1);
        return mix.pick(Math.clamp(even * 0.7f + luck(x, y, z) * 0.3f, 0, 0.999f));
    }

    private static boolean solid(byte kind) {
        return kind == FLOOR || kind == STAIRS;
    }

    /** Floors and walls. What comes after it goes on top. */
    void build() {
        for (int z = Math.max(north, -HALF + 1); z < Math.min(south + 1, HALF - 1); z++) for (int x = Math.max(west, -HALF + 1); x < Math.min(east + 1, HALF - 1); x++) ground(x, z);
        for (int z = Math.max(north - ROCK, -HALF + HIDDEN); z < Math.min(south + ROCK + 1, HALF - HIDDEN); z++) for (int x = Math.max(west - ROCK, -HALF + HIDDEN); x < Math.min(east + ROCK + 1, HALF - HIDDEN); x++) wall(x, z);
    }

    private void ground(int x, int z) {
        int i = at(x, z);
        if (kind[i] == NONE || kind[i] == HOLE) return;
        Look look = looks[i];
        int y = level[i], top = kind[i] == WATER || kind[i] == OPEN ? bottom[i] : y, low = top - 3;
        boolean bank = false;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            int j = at(x + dx, z + dz);
            // What is under the edge of something lower is seen too.
            if (kind[j] == HOLE) low = Math.min(low, y - 7 - (int) (luck(x, 0, z) * 4));
            else if (kind[j] != NONE) low = Math.min(low, bottom[j] - 2);
            bank |= !solid(kind[j]);
        }
        for (int h = low; h < top - 1; h++) put(x, h, z, pick(look.rock, x, h, z));
        if (kind[i] == WATER) for (int h = top; h < y; h++) put(x, h, z, "water");
        put(x, top - 1, z, pick(!solid(kind[i]) ? look.bed : bank ? look.border : look.floor, x, y, z));
        if (kind[i] == STAIRS) put(x, y, z, look.stairs + "[facing=" + switch (climb[i]) {
            case 'n' -> "north";
            case 's' -> "south";
            case 'e' -> "east";
            default -> "west";
        } + "]");
    }

    /** How high something may be without hiding the floor behind it. */
    private int seen(int x, int z) {
        int most = Integer.MAX_VALUE;
        for (int k = 1; k < HIDDEN; k++) if (kind[at(x, z - k)] != NONE) most = Math.min(most, level[at(x, z - k)] + (int) (1.33f * (k - 0.5f) + 0.35f));
        return most;
    }

    private void wall(int x, int z) {
        if (kind[at(x, z)] != NONE) return;
        int near = ROCK + 1, base = Integer.MIN_VALUE, lowest = Integer.MAX_VALUE, from = 0;
        for (int dz = -ROCK; dz <= ROCK; dz++) for (int dx = -ROCK; dx <= ROCK; dx++) {
            int j = at(x + dx, z + dz);
            if (kind[j] == NONE) continue;
            int far = Math.max(Math.abs(dx), Math.abs(dz));
            if (far < near) {
                near = far;
                base = Integer.MIN_VALUE;
            }
            if (far == near && level[j] > base) {
                base = level[j];
                from = j;
            }
            lowest = Math.min(lowest, kind[j] == HOLE ? level[j] - 6 : bottom[j]);
        }
        if (near > ROCK) return;
        Look look = looks[from];
        int tall = heights[from] + (look.rough ? Math.round((luck(x / 2, 7, z / 2) + luck(x, 8, z)) * 1.4f) - 1 : 0);
        if (near > 1) tall += Math.round(luck(x, 9, z) * 2.4f) - near;
        int top = Math.max(base + (near == 1 ? 1 : 0), Math.min(base + tall, walled ? Integer.MAX_VALUE : seen(x, z)));
        tops[at(x, z)] = (short) top;
        for (int y = lowest - 2 - (int) (luck(x, 11, z) * 3); y < top; y++) {
            Theme.Mix mix = near > 1 ? y == top - 1 ? look.crown : look.rock : y == top - 1 ? look.crown : y < base ? look.rock : y == base && !look.rough ? look.border : look.band != null && y == base + 3 && top > base + 4 ? look.band : look.wall;
            put(x, y, z, pick(mix, x, y, z));
        }
    }

    /** Four blocks tall, with a head that is wider than it. */
    void pillar(int x, int z, Look look) {
        int y = level[at(x, z)];
        for (int i = 0; i < 4; i++) put(x, y + i, z, look.pillar.get(i == 0 ? 0 : i == 3 ? 2 : 1));
        String half = look.stairs + "[half=top,facing=";
        put(x, y + 3, z + 1, half + "north]");
        put(x + 1, y + 3, z, half + "west]");
        put(x - 1, y + 3, z, half + "east]");
        put(x, y + 3, z - 1, half + "south]");
    }

    /** Fire on the wall that closes a cell to the north, or a lantern set in it where the look of the level has no torches. */
    void torch(int x, int z) {
        int y = level[at(x, z)] + 2;
        if (theme.torch == null) {
            put(x, y, z - 1, theme.lantern);
            put(x, y - 1, z - 1, theme.lantern);
        } else put(x, y, z, theme.torch + "[facing=south]");
        light(x + 0.5f, y + 0.6f, z + 0.4f, 11);
    }

    /** A light as those of the theme, with its fire. */
    void light(float x, float y, float z, float radius) {
        Entity light = place("Light", x, y, z);
        light.add(new PointLight(theme.lampColor.x * dim, theme.lampColor.y * dim, theme.lampColor.z * dim, radius, 0.3f, theme.flame.isEmpty() ? 0.05f : 0.2f));
        if (!theme.flame.isEmpty()) light.add(Level.embers(2)).sprite = theme.flame;
    }

    /** What floats in the air of a room. */
    void air(float x, float y, float z, float wide) {
        ParticleEmitter air = place("Air", x, y, z).add(new ParticleEmitter());
        air.sprite = theme.particle;
        air.red = theme.particleColor.x;
        air.green = theme.particleColor.y;
        air.blue = theme.particleColor.z;
        air.rate = theme.particles;
        air.size = theme.particleSize;
        air.speed = 0.3f;
        air.spread = wide;
        air.offsetY = 1.5f;
    }

    // ---- What the editor has ----

    Entity place(String name, float x, float y, float z) {
        Entity entity = scene.create(name);
        entity.transform.position.set(x, y, z);
        return entity;
    }

    Entity spawn(String kind, float x, float y, float z) {
        Entity entity = place(kind, x, y, z);
        entity.add(new Spawner(kind));
        return entity;
    }

    static ModelRenderer model(String model) {
        return new ModelRenderer(DepthsAssets.id("models/" + model + ".blocks").toString());
    }

    void area(int order, float x0, float z0, float x1, float z1, float y, float height) {
        Area area = place("room " + order, (x0 + x1) / 2, y, (z0 + z1) / 2).add(new Area());
        area.order = order;
        area.width = x1 - x0;
        area.depth = z1 - z0;
        area.height = height;
    }

    /** In the middle of a way of four blocks. {@code across} is for one that goes along x. */
    void door(float x, float y, float z, boolean across) {
        Entity door = spawn("door", x, y, z);
        if (across) door.transform.yaw((float) Math.PI / 2);
        door.add(new BoxCollider(across ? 1 : 2, 4, across ? 2 : 1));
        for (float side : new float[] {-1.5f, 1.5f}) place("Post", x + (across ? 0 : side), y, z + (across ? side : 0)).add(new BoxCollider(1, 4, 1));
    }

    /** The same with bars that go down. */
    Mover gate(String name, float x, float y, float z, boolean across, String on, String off) {
        Entity gate = place(name, x, y, z);
        gate.add(model("wall_gated"));
        BoxCollider bars = gate.add(new BoxCollider(4, 4, 1));
        bars.followTurn = true;
        if (across) gate.transform.yaw((float) Math.PI / 2);
        Mover down = gate.add(new Mover());
        down.on = on;
        down.off = off;
        down.moveY = -4.2f;
        down.seconds = 1.6f;
        return down;
    }

    Trigger zone(String name, float x, float y, float z, float width, float depth, String signal) {
        Trigger zone = place(name, x, y, z).add(new Trigger());
        zone.width = width;
        zone.depth = depth;
        zone.height = 3;
        zone.signal = signal;
        return zone;
    }

    /** A plate that goes down under somebody or a box. {@code leave} may be empty. */
    Trigger plate(String name, float x, float y, float z, String signal, String leave) {
        Entity button = place(name, x, y, z);
        button.add(model("button"));
        Trigger trigger = button.add(new Trigger());
        trigger.width = trigger.depth = 1.2f;
        trigger.height = 0.5f;
        trigger.signal = signal;
        trigger.leave = leave;
        trigger.repeat = !leave.isEmpty();
        Mover press = button.add(new Mover());
        press.on = signal;
        press.off = leave;
        press.moveY = -0.1f;
        press.seconds = 0.2f;
        return trigger;
    }

    /** A lever to pull with the key, that shows which way it is. */
    Trigger lever(String name, float x, float y, float z, String signal, boolean repeat) {
        Entity lever = place(name, x, y, z);
        lever.add(new ModelRenderer("project:models/lever.blocks"));
        lever.add(new BoxCollider(0.8f, 1, 0.8f));
        Trigger trigger = lever.add(new Trigger());
        trigger.width = trigger.depth = 3.4f;
        trigger.height = 2;
        trigger.use = true;
        trigger.repeat = repeat;
        trigger.signal = signal;
        return trigger;
    }

    Pushable box(String name, float x, float y, float z, String reset) {
        Entity box = place(name, x, y, z);
        box.add(model("box"));
        Pushable pushable = box.add(new Pushable());
        pushable.reset = reset;
        return pushable;
    }

    /** A box of water with its middle there. */
    Liquid liquid(String name, float x0, float z0, float x1, float z1, float low, float high) {
        Liquid liquid = place(name, (x0 + x1) / 2, low, (z0 + z1) / 2).add(new Liquid());
        liquid.width = x1 - x0;
        liquid.depth = z1 - z0;
        liquid.height = high - low;
        return liquid;
    }

    Push wind(String name, float x0, float z0, float x1, float z1, float low, float high, float pushX, float pushY, float pushZ) {
        Push wind = place(name, (x0 + x1) / 2, low, (z0 + z1) / 2).add(new Push());
        wind.width = x1 - x0;
        wind.depth = z1 - z0;
        wind.height = high - low;
        wind.pushX = pushX;
        wind.pushY = pushY;
        wind.pushZ = pushZ;
        return wind;
    }

    Push pad(float x, float y, float z, float pushX, float pushY, float pushZ) {
        Entity entity = place("jump pad", x, y, z);
        entity.add(model("jump_pad"));
        Push pad = entity.add(new Push());
        pad.pad = true;
        pad.width = pad.depth = 1.2f;
        pad.height = 0.4f;
        pad.pushX = pushX;
        pad.pushY = pushY;
        pad.pushZ = pushZ;
        return pad;
    }

    void message(String text, String on, float seconds) {
        Message message = place("message", 0, 0, 0).add(new Message());
        message.text = text;
        message.on = on;
        message.seconds = seconds;
    }

    Foe foe(String mob, float x, float y, float z) {
        Entity entity = place(mob, x, y, z);
        MobFoes.fill(entity, mob);
        return entity.get(Foe.class);
    }

    Pickup item(String name, float x, float y, float z, String item, int count) {
        Pickup pickup = place(name, x, y + 0.6f, z).add(new Pickup());
        pickup.item = item;
        pickup.count = count;
        return pickup;
    }

    void barrel(float x, float y, float z) {
        spawn("barrel", x, y, z).add(new BoxCollider(1.5f, 2, 1.5f));
    }

    Talker person(String object, String name, String mob, float x, float y, float z, float yaw) {
        Entity entity = place(object, x, y, z);
        entity.transform.yaw(yaw);
        entity.transform.scale.set(MobFoes.SIZE);
        ModelRenderer look = entity.add(new ModelRenderer(MobFiles.model(mob)));
        look.animation = "idle";
        entity.add(new BoxCollider(0.8f, 1.8f, 0.8f));
        Talker talker = entity.add(new Talker());
        talker.name = name;
        return talker;
    }
}
