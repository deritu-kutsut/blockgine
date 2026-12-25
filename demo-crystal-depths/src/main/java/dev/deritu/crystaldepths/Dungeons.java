package dev.deritu.crystaldepths;

import static dev.deritu.crystaldepths.DungeonPlan.at;

import dev.deritu.crystaldepths.DungeonPlan.Door;
import dev.deritu.crystaldepths.DungeonPlan.Room;
import dev.deritu.crystaldepths.DungeonPlan.Side;
import dev.deritu.crystaldepths.DungeonPlan.Strip;
import dev.deritu.crystaldepths.DungeonPlan.Use;
import dev.deritu.crystaldepths.DungeonPlan.Vault;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.core.ResourceId;
import dev.deritu.blockgine.logic.Hazard;
import dev.deritu.blockgine.logic.Message;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.ParticleEmitter;
import dev.deritu.blockgine.logic.Relay;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.scene.BlockGrid;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.PointLight;
import dev.deritu.blockgine.scene.Scene;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Random;

/** The depths under the first one, which nobody made: the same seed and the same depth always give the same level, whatever computer makes it. */
final class Dungeons {
    static final int MAX_ROOMS = 8;
    /** How many of the dungeons have a market. */
    private static final float MARKETS = 0.6f;
    /** What a pool takes from the height of who wades in it. */
    private static final float WADE = 0.3f;
    /** Far from what the other numbers of a dungeon are mixed with. */
    private static final long PEOPLE = 1000;

    private final Scene scene = new Scene();
    private final Random random, trade;
    private final Theme theme;
    private final int depth;
    private final DungeonPlan plan;
    private final byte[] edges;
    private Entity boss;
    private Room lair;

    /**
     * The resources of a match, with the dungeon of its depth as its level: the players get it as a file, like any other, so nobody else
     * has to make the same one. {@code progress} is made ready for it, and has to begin the match.
     */
    static AssetDatabase open(AssetDatabase assets, Progress progress) {
        if (progress.depth == 0) return assets;
        byte[] level = Level.serializer().write(make(progress.seed, progress.depth)).getBytes(StandardCharsets.UTF_8);
        AssetDatabase match = new AssetDatabase(assets.extensions());
        match.mount(DepthsAssets.NAMESPACE, path -> DepthsAssets.id(path).toString().equals(Level.SCENE) ? level : assets.read(DepthsAssets.id(path)));
        match.mount(DepthsAssets.PROJECT, path -> assets.read(new ResourceId(DepthsAssets.PROJECT, path)));
        return match;
    }

    /** Where a saved game goes on, or a new one begins when it is null. */
    static Progress ready(Progress saved) {
        Progress progress = saved == null ? new Progress() : saved.begun();
        // Whoever comes to a new one says what they are. An old one goes on with the hero that there was.
        if (saved == null) progress.heroes = true;
        if (progress.seed == null) {
            progress.seed = new Random().nextLong();
            // From when all the depths were the first one: what it says of the rooms is not about these.
            if (progress.depth > 0) progress = progress.fromTheStart();
        }
        return progress.checked();
    }

    /** What the player wrote, as Minecraft understands it: a number or any text. Nothing is a random one. */
    static long seed(String text) {
        String clean = text.strip();
        if (clean.isEmpty()) return new Random().nextLong();
        try {
            return Long.parseLong(clean);
        } catch (NumberFormatException e) {
            return clean.hashCode();
        }
    }

    /** The one of today, the same for everybody. */
    static long today() {
        return Long.parseLong(LocalDate.now(ZoneOffset.UTC).format(DateTimeFormatter.BASIC_ISO_DATE));
    }

    /** {@code depth} is 1 for the second level. */
    static Scene make(long seed, int depth) {
        return make(seed, depth, Theme.of(seed, depth));
    }

    static Scene make(long seed, int depth, Theme theme) {
        return new Dungeons(new Random(seed * 1_000_003 + depth * 7919L + theme.ordinal()), new Random(Enchanting.mix(Enchanting.mix(seed, depth), theme.ordinal())),
                new Random(Enchanting.mix(Enchanting.mix(seed, depth), PEOPLE + theme.ordinal())), depth, theme).scene;
    }

    /** {@code trade} only says whether there is a market and what it has, and {@code talk} who is there to talk to, so that the rest of each dungeon is as if there was none. */
    private Dungeons(Random random, Random trade, Random talk, int depth, Theme theme) {
        this.trade = trade;
        this.random = random;
        this.depth = depth;
        this.theme = theme;
        int main = Math.min(MAX_ROOMS, 5 + depth / 3), market = trade.nextFloat() < MARKETS ? 1 + trade.nextInt(main - 3) : 0;
        plan = DungeonPlan.make(random, main, Math.min(3, 1 + depth / 3), market, theme.cave);
        Entity blocks = scene.create("Blocks");
        BlockGrid grid = blocks.add(new BlockGrid());
        blocks.add(new Scenery()).theme = theme.id;
        // What is solid takes its place before the small things do.
        DungeonBlocks built = new DungeonBlocks(plan, theme, grid, new Random(random.nextLong()));
        edges = built.edges;
        areas();
        for (DungeonBlocks.Lamp lamp : built.lamps) lamp(lamp);
        Room start = plan.rooms.getFirst();
        Entity entrance = spawn("start", start.inside.midX(), start.y, start.inside.midZ());
        entrance.transform.yaw(start.out.getFirst().way().yaw());
        for (Room room : plan.rooms) {
            if (room.in != null) door(room.in);
            air(room);
            fill(room);
        }
        for (int i = 0; i < plan.vaults.size(); i++) vault(plan.vaults.get(i), i);
        pools();
        // At the end, so that the numbers of the rest never change.
        introduce();
        Travellers.add(scene, plan, edges, talk, depth);
    }

    /** The scene of the boss, when its room is entered. */
    private void introduce() {
        Strip s = lair.inside;
        Side way = lair.in.way();
        float width = s.x1() - s.x0() + 1, deep = s.z1() - s.z0() + 1, along = (way.dx != 0 ? width : deep) / 2, across = (way.dx != 0 ? deep : width) / 2;
        BossScenes.add(scene, theme.boss.mob(), boss.transform.position, way.back().yaw(), boss.get(Foe.class).height, along - 1.5f, across - 1.5f, boss.transform.position, width - 2, deep - 2);
    }

    // ---- Tools ----

    private Entity place(String name, float x, float y, float z) {
        Entity entity = scene.create(name);
        entity.transform.position.set(x - DungeonPlan.SIZE / 2f, y, z - DungeonPlan.SIZE / 2f);
        return entity;
    }

    private Entity spawn(String kind, float x, float y, float z) {
        Entity entity = place(kind, x, y, z);
        entity.add(new Spawner(kind));
        return entity;
    }

    private Entity model(String model, float x, float y, float z) {
        Entity entity = place(model, x, y, z);
        entity.add(new ModelRenderer(DepthsAssets.id("models/" + model + ".blocks").toString()));
        return entity;
    }

    private static <T> T one(List<T> list, Random random) {
        return list.get(random.nextInt(list.size()));
    }

    // ---- What every room has ----

    private void areas() {
        for (Room room : plan.rooms) area(room.inside, room.index, room.y, 9);
        for (Strip hall : plan.halls) {
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            for (int z = hall.z0(); z <= hall.z1(); z++) for (int x = hall.x0(); x <= hall.x1(); x++) {
                low = Math.min(low, plan.level[at(x, z)]);
                high = Math.max(high, plan.level[at(x, z)]);
            }
            area(hall, hall.room(), low, high - low + 6);
        }
        for (Vault vault : plan.vaults) area(vault.inside(), vault.room(), plan.rooms.get(vault.room()).y, 6);
    }

    private void area(Strip strip, int room, int y, int height) {
        float width = strip.x1() - strip.x0() + 1, depth = strip.z1() - strip.z0() + 1;
        Area area = place("Room " + room, strip.x0() + width / 2, y, strip.z0() + depth / 2).add(new Area());
        area.order = room;
        area.width = width;
        area.height = height;
        area.depth = depth;
    }

    private void lamp(DungeonBlocks.Lamp lamp) {
        Entity light = place("Light", lamp.x(), lamp.y(), lamp.z());
        light.add(new PointLight(theme.lampColor.x, theme.lampColor.y, theme.lampColor.z, 11, 0.3f, theme.flame.isEmpty() ? 0.05f : 0.2f));
        if (theme.flame.isEmpty()) return;
        ParticleEmitter fire = light.add(Level.embers(2.5f));
        fire.sprite = theme.flame;
    }

    /** What floats in the air of a room. */
    private void air(Room room) {
        ParticleEmitter air = place("Air", room.inside.midX(), room.y, room.inside.midZ()).add(new ParticleEmitter());
        air.sprite = theme.particle;
        air.red = theme.particleColor.x;
        air.green = theme.particleColor.y;
        air.blue = theme.particleColor.z;
        air.rate = theme.particles;
        air.size = theme.particleSize;
        air.speed = 0.3f;
        air.spread = Math.min(room.inside.x1() - room.inside.x0(), room.inside.z1() - room.inside.z0()) / 2f;
        air.offsetY = 1.5f;
    }

    private void door(Door door) {
        boolean along = door.way().dx != 0;
        Entity entity = spawn("door", door.x(), door.y(), door.z());
        entity.transform.yaw(door.way().yaw());
        entity.add(new BoxCollider(along ? 1 : 2, 4, along ? 2 : 1));
        for (float side : new float[] {-1.5f, 1.5f}) {
            place("Post", door.x() + (along ? 0 : side), door.y(), door.z() + (along ? side : 0)).add(new BoxCollider(1, 4, 1));
        }
    }

    /** Blocks of fluid stop nobody, so under them there is something to wade on. */
    private void pools() {
        boolean burns = "lava".equals(theme.fluid);
        for (int z = 1; z < DungeonPlan.SIZE - 1; z++) for (int x = 1; x < DungeonPlan.SIZE - 1; x++) {
            if (plan.kind[at(x, z)] != DungeonPlan.POOL || plan.kind[at(x - 1, z)] == DungeonPlan.POOL) continue;
            int end = x;
            while (plan.kind[at(end, z)] == DungeonPlan.POOL) end++;
            Entity bed = place(burns ? "Lava" : "Water", (x + end) / 2f, plan.level[at(x, z)] - 1, z + 0.5f);
            bed.add(new BoxCollider(end - x, 1 - WADE, 1));
            if (!burns) continue;
            Hazard hazard = bed.add(new Hazard());
            hazard.width = end - x;
            hazard.depth = 1;
            hazard.height = 1.1f;
            hazard.damage = 12;
            hazard.burns = true;
        }
    }

    // ---- What happens in them ----

    private void fill(Room room) {
        float[] in = room.in == null ? null : new float[] {room.in.x(), room.in.z()};
        switch (room.use) {
            case START -> barrels(room, 3);
            case FIGHT, CAPTAIN -> {
                if (room.use == Use.CAPTAIN) {
                    chest(room);
                    foe(room, theme.captain, in, 7, 3).tough(2.2f);
                }
                int many = 3 + Math.min(3, depth / 2) + random.nextInt(2) - (room.use == Use.CAPTAIN ? 1 : 0);
                for (int i = 0; i < many; i++) foe(room, one(random.nextInt(100) < 22 + depth * 3 ? theme.strong : theme.weak, random), in, 6, 2);
                // Some rooms are not as empty as they look.
                if (room.index > 1 && random.nextInt(3) == 0) ambush(room);
                traps(room);
                barrels(room, 1 + random.nextInt(3));
            }
            case SIDE -> {
                for (int i = 0; i < 2; i++) foe(room, one(theme.strong, random), in, 4, 2);
                reward(room.inside.midX(), room.y, room.inside.midZ(), "");
                barrels(room, 2);
            }
            case MARKET -> {
                int level = Math.clamp(1 + depth / 2 + trade.nextInt(2), 1, Merchant.MASTER);
                float x = room.inside.midX(), z = room.inside.midZ();
                Entity villager = place("Villager", x - 2, room.y, z - 2);
                villager.add(new BoxCollider(0.8f, 2, 0.8f));
                Merchant merchant = villager.add(new Merchant());
                merchant.profession = one(Trades.PROFESSIONS, trade);
                merchant.level = level;
                merchant.seed = trade.nextInt(1_000_000);
                Entity table = place("Enchanting table", x + 2, room.y, z - 2);
                table.add(new BoxCollider(1, 1, 1));
                Enchanter enchanter = table.add(new Enchanter());
                enchanter.power = level;
                enchanter.seed = trade.nextInt(1_000_000);
                item(Enchanting.LAPIS.id, x, room.y, z + 2).count = 3;
            }
            case REST -> {
                for (int i = 0; i < 3; i++) {
                    float x = room.inside.midX() + (i - 1) * 2.4f;
                    spawn(CrystalDepthsGame.SHRINES.get(i), x, room.y, room.inside.midZ() - 2.5f).add(new BoxCollider(1, 1, 1));
                }
                item("potion", room.inside.midX(), room.y, room.inside.midZ() + 2.5f).potions = 1;
                barrels(room, 4);
            }
            case BOSS -> boss(room);
        }
    }

    /** An enemy that is ready to be made tougher. */
    private record Made(Foe foe) {
        void tough(float times) {
            if (foe != null) foe.health *= times;
        }
    }

    private Made foe(Room room, String mob, float[] away, float far, int edge) {
        int[] spot = plan.spot(room, edges, edge, false, away, far);
        if (spot == null) return new Made(null);
        Entity entity = place(mob, spot[0] + 0.5f, room.y, spot[1] + 0.5f);
        entity.transform.yaw(random.nextInt(8) * (float) Math.PI / 4);
        MobFoes.fill(entity, mob);
        Foe foe = entity.get(Foe.class);
        foe.ammo = switch (mob) {
            case "skeleton", "stray", "bogged", "parched", "pillager" -> "arrow";
            case "blaze", "shulker" -> "fire_charge";
            case "snow_golem" -> "snowball";
            case "witch" -> "splash_potion";
            default -> "";
        };
        return new Made(foe);
    }

    private void ambush(Room room) {
        String signal = "ambush " + room.index;
        boolean any = false;
        for (int i = 0; i < 2; i++) {
            Foe foe = foe(room, one(theme.weak, random), null, 0, 2).foe;
            if (foe == null) continue;
            foe.on = signal;
            any = true;
        }
        // The room may be too full for them.
        if (!any) return;
        Trigger trigger = place("Ambush", room.inside.midX(), room.y, room.inside.midZ()).add(new Trigger());
        trigger.width = (room.inside.x1() - room.inside.x0()) * 0.5f;
        trigger.depth = (room.inside.z1() - room.inside.z0()) * 0.5f;
        trigger.signal = signal;
    }

    private void traps(Room room) {
        for (int i = random.nextInt(3); i > 0; i--) {
            int[] spot = plan.spot(room, edges, 3, true, null, 0);
            if (spot == null) return;
            Entity spikes = model("spikes", spot[0] + 0.5f, room.y, spot[1] + 0.5f);
            Hazard hazard = spikes.add(new Hazard());
            hazard.height = 0.8f;
            hazard.damage = 10;
            Mover mover = spikes.add(new Mover());
            mover.moveY = -0.9f;
            mover.seconds = 1.2f;
            mover.loop = true;
        }
    }

    private void barrels(Room room, int many) {
        for (int i = 0; i < many; i++) {
            int[] spot = plan.spot(room, edges, 2, true, null, 0);
            if (spot != null) spawn("barrel", spot[0] + 0.5f, room.y, spot[1] + 0.5f).add(new BoxCollider(1.5f, 2, 1.5f));
        }
    }

    private void chest(Room room) {
        int[] spot = plan.spot(room, edges, 2, true, null, 0);
        float x = spot == null ? room.inside.midX() : spot[0] + 0.5f, z = spot == null ? room.inside.midZ() : spot[1] + 0.5f;
        spawn("chest", x, room.y, z).add(new BoxCollider(1.6f, 1.1f, 1.3f));
    }

    private Pickup item(String item, float x, int y, float z) {
        Pickup pickup = place(item, x, y, z).add(new Pickup());
        pickup.item = item;
        return pickup;
    }

    /** Gold and something that fits the place. */
    private void reward(float x, int y, float z, String on) {
        spawn("treasure", x - 1, y, z).get(Spawner.class).on = on;
        String name = one(theme.loot, random);
        Pickup pickup = item(name, x + 1, y, z);
        pickup.on = on;
        Goods goods = Goods.of(name);
        if (goods != null && goods.stack > 1) pickup.count = Math.min(goods.stack, name.endsWith("apple") ? 1 : 2 + random.nextInt(4));
    }

    private void boss(Room room) {
        Side way = room.in.way();
        Strip s = room.inside;
        spawn("altar", plan.altarX, room.y, plan.altarZ).add(new BoxCollider(2, 1.2f, 2));
        Entity entity = place(theme.boss.mob(), s.midX(), room.y, s.midZ());
        entity.transform.yaw(way.back().yaw());
        MobFoes.fill(entity, theme.boss.mob());
        boss = entity;
        lair = room;
        Foe foe = entity.get(Foe.class);
        foe.health = Math.round(foe.health * theme.boss.tougher());
        foe.boss = true;
        foe.moves = theme.boss.moves();
        foe.ammo = switch (theme.boss.mob()) {
            case "wither" -> "wither_skeleton_skull";
            case "ender_dragon" -> "dragon_breath";
            default -> "";
        };
        foe.coins = 60;
        if (theme.boss.helpers().isEmpty()) return;
        foe.angry = "boss angry";
        for (int i = 0; i < 3; i++) {
            Foe helper = foe(room, theme.boss.helpers(), new float[] {s.midX(), s.midZ()}, 5, 3).foe;
            if (helper != null) helper.on = foe.angry;
        }
    }

    // ---- Vaults ----

    /** Behind bars that open with a key, with two buttons or when the room is empty, or on the other side of a hole. */
    private void vault(Vault vault, int number) {
        Room room = plan.rooms.get(vault.room());
        boolean along = vault.way().dx != 0;
        Strip s = vault.inside();
        reward(s.midX(), room.y, s.midZ(), "");
        if (vault.bridge()) {
            // It is two cells long, and goes from one side of the hole to the other.
            Entity raft = model("raft", vault.x() + vault.way().dx * 0.5f, room.y, vault.z() + vault.way().dz * 0.5f);
            raft.add(new BoxCollider(2, 0.5f, 2)).offsetY = -0.5f;
            Mover mover = raft.add(new Mover());
            mover.moveX = vault.way().dx * (DungeonPlan.BRIDGE - 2);
            mover.moveZ = vault.way().dz * (DungeonPlan.BRIDGE - 2);
            mover.seconds = 2.5f;
            mover.loop = true;
            return;
        }
        String signal = "vault " + number;
        Entity bars = model("bars", vault.x(), room.y, vault.z());
        bars.name = signal;
        bars.transform.yaw(along ? (float) Math.PI / 2 : 0);
        bars.add(new BoxCollider(along ? 0.4f : 2, 3, along ? 2 : 0.4f));
        Mover down = bars.add(new Mover());
        down.moveY = -3.1f;
        down.seconds = 1.5f;
        down.on = signal;
        switch (number == 0 ? 0 : 1 + random.nextInt(2)) {
            case 0 -> {
                // Not in the room of the bars, or there would be nothing to look for.
                Room other = plan.rooms.get(1 + random.nextInt(room.index));
                int[] spot = plan.spot(other, edges, 2, false, null, 0);
                Pickup key = item("trial_key", spot == null ? other.inside.midX() : spot[0] + 0.5f, other.y, spot == null ? other.inside.midZ() : spot[1] + 0.5f);
                key.signal = signal;
                message(vault, room, signal, "The key opened some bars");
            }
            case 1 -> {
                String[] names = {signal + " a", signal + " b"};
                for (String name : names) button(room, name);
                Relay relay = place("Lock", vault.x(), room.y, vault.z()).add(new Relay());
                relay.on = String.join(", ", names);
                relay.signal = signal;
                message(vault, room, signal, "Both buttons are pressed");
            }
            default -> down.on = CrystalDepthsGame.clearedSignal(room.index);
        }
    }

    private void message(Vault vault, Room room, String on, String text) {
        Message message = place("Message", vault.x(), room.y, vault.z()).add(new Message());
        message.on = on;
        message.text = text;
    }

    private void button(Room room, String name) {
        int[] spot = plan.spot(room, edges, 2, false, null, 0);
        Entity button = model("button", spot == null ? room.inside.midX() : spot[0] + 0.5f, room.y, spot == null ? room.inside.midZ() : spot[1] + 0.5f);
        button.name = name;
        Trigger trigger = button.add(new Trigger());
        trigger.signal = name;
        trigger.width = trigger.depth = 1.4f;
        Mover press = button.add(new Mover());
        press.on = name;
        press.moveY = -0.1f;
        press.seconds = 0.2f;
    }
}
