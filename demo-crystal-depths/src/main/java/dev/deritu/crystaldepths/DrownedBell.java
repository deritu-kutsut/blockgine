package dev.deritu.crystaldepths;

import dev.deritu.crystaldepths.Mason.Look;
import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.Cutscene.Ease;
import dev.deritu.blockgine.logic.Hazard;
import dev.deritu.blockgine.logic.LevelLogic;
import dev.deritu.blockgine.logic.Liquid;
import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.ParticleEmitter;
import dev.deritu.blockgine.logic.Push;
import dev.deritu.blockgine.logic.Relay;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.Sky;
import dev.deritu.blockgine.logic.SkyChange;
import dev.deritu.blockgine.logic.SoundEmitter;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Talker.Answer;
import dev.deritu.blockgine.logic.Talker.Deed;
import dev.deritu.blockgine.logic.Talker.Line;
import dev.deritu.blockgine.logic.Talker.When;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.logic.Trigger;
import dev.deritu.blockgine.logic.Weather;
import dev.deritu.blockgine.minecraft.MobFiles;
import dev.deritu.blockgine.project.Projects;
import dev.deritu.blockgine.scene.Blueprint;
import dev.deritu.blockgine.scene.Blueprints;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.PointLight;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Drowned Bell, the story that comes with the engine: four levels, made only of what the editor has, so that anybody can open a copy
 * and learn from it. {@link #main} writes its files, as {@link Level} writes the dungeon. Its models and its translations are written by hand,
 * in the same folder.
 */
final class DrownedBell {
    static final List<String> LEVELS = List.of("1 Hollow Lake", "2 The Sunken Chapel", "3 The Tower of Winds", "4 Where the Bell Sleeps");
    static final String NAME = "The Drowned Bell";
    private static final String LAMP = "lamp post", ECHO = "echo bell";
    private static final float EAST = (float) Math.PI / 2, NORTH = (float) Math.PI, WEST = -EAST, SOUTH = 0;

    private final SceneSerializer serializer = Level.serializer();
    private final Map<String, String> drawn = new LinkedHashMap<>();
    private final Blueprints blueprints = DepthsAssets.blueprints(serializer, drawn::get);

    private DrownedBell() {}

    public static void main(String[] args) throws IOException {
        for (var file : files().entrySet()) {
            Path to = Path.of(args[0]).resolve(file.getKey());
            Files.createDirectories(to.getParent());
            Files.writeString(to, file.getValue());
        }
    }

    /** All that this class makes, by its place in the folder of the game. */
    static Map<String, String> files() {
        return new DrownedBell().make();
    }

    private Map<String, String> make() {
        Map<String, String> files = new LinkedHashMap<>();
        drawn.put(LAMP, lamp());
        drawn.put(ECHO, echo());
        drawn.forEach((name, text) -> files.put("blueprints/" + name + DepthsAssets.BLUEPRINT, text));
        // Its name, for whoever joins a match of it.
        files.put("game.json", "{\n  \"format\": 1,\n  \"name\": \"" + NAME + "\"\n}\n");
        files.put(Projects.ITEMS, items());
        files.put(Projects.FOES, foes());
        files.put(DepthsAssets.TASKS, tasks());
        List<Mason> levels = List.of(lake(), chapel(), tower(), deep());
        for (int i = 0; i < levels.size(); i++) files.put("scenes/" + LEVELS.get(i) + ".scene.json", blueprints.collapse(serializer.write(levels.get(i).scene)));
        return files;
    }

    // ---- Short names for what is said a hundred times ----

    private static Line line(int id, String text, Object... with) {
        Line line = new Line(id, text);
        for (Object each : with) {
            if (each instanceof When when) line.when.add(when);
            else if (each instanceof Deed deed) line.does.add(deed);
            else line.answers.add((Answer) each);
        }
        return line;
    }

    /** One that a conversation may begin with. */
    private static Line hello(int id, String text, Object... with) {
        Line line = line(id, text, with);
        line.begins = true;
        return line;
    }

    /** It gives what it gives each time that it is said. */
    private static Line again(Line line) {
        line.again = true;
        return line;
    }

    private static When when(When.Kind kind, String text) {
        return new When(kind, text, 1);
    }

    private static When heard(int line) {
        return new When(When.Kind.HEARD, "", line);
    }

    private static When not(When when) {
        when.not = true;
        return when;
    }

    private static Deed does(Deed.Kind kind, String text) {
        return new Deed(kind, text, 1);
    }

    private static Tasks.Step step(Tasks.Kind kind, String text, String what) {
        return new Tasks.Step(kind, text, what, 1);
    }

    private static Tasks.Task task(String name, String title, String text, String on, String signal, int coins, Tasks.Step... steps) {
        Tasks.Task task = new Tasks.Task(name, title, steps);
        task.text = text;
        task.on = on;
        task.signal = signal;
        task.coins = coins;
        return task;
    }

    /** A scene around a place. The steps of the camera are from there. */
    private static Cutscene scene(Mason m, String name, float x, float y, float z, String on, String atEnd) {
        Cutscene scene = m.place(name, x, y, z).add(new Cutscene());
        scene.on = on;
        scene.atEnd = atEnd;
        return scene;
    }

    private static void camera(Cutscene scene, float time, Ease ease, float x, float y, float z, float lookX, float lookY, float lookZ) {
        Cutscene.Step step = new Cutscene.Step(Cutscene.Kind.CAMERA, time);
        step.ease = ease;
        step.x = x;
        step.y = y;
        step.z = z;
        step.lookX = lookX;
        step.lookY = lookY;
        step.lookZ = lookZ;
        scene.steps.add(step);
    }

    private static void says(Cutscene scene, float time, float seconds, String who, String picture, String text) {
        Cutscene.Step step = new Cutscene.Step(Cutscene.Kind.TEXT, time);
        step.seconds = seconds;
        step.who = who;
        step.picture = picture;
        step.text = text;
        scene.steps.add(step);
    }

    private static void sound(Cutscene scene, float time, String sound) {
        Cutscene.Step step = new Cutscene.Step(Cutscene.Kind.SOUND, time);
        step.text = sound;
        scene.steps.add(step);
    }

    private static void signal(Cutscene scene, float time, String signal) {
        Cutscene.Step step = new Cutscene.Step(Cutscene.Kind.SIGNAL, time);
        step.text = signal;
        scene.steps.add(step);
    }

    private static void fade(Cutscene scene, float time, float seconds, boolean dark) {
        Cutscene.Step step = new Cutscene.Step(Cutscene.Kind.FADE, time);
        step.seconds = seconds;
        step.dark = dark;
        scene.steps.add(step);
    }

    private static SoundEmitter noise(Entity entity, String sound, String on, float every, float radius) {
        SoundEmitter noise = entity.add(new SoundEmitter());
        noise.sound = "minecraft:" + sound;
        noise.on = on;
        noise.every = every;
        noise.radius = radius;
        return noise;
    }

    private static ParticleEmitter particles(Entity entity, String sprite, String on, float rate, float spread, float rise, float size) {
        ParticleEmitter made = entity.add(new ParticleEmitter());
        made.sprite = sprite;
        made.red = made.green = made.blue = 1;
        made.on = on;
        made.rate = rate;
        made.spread = spread;
        made.rise = rise;
        made.size = size;
        return made;
    }

    private static ModelRenderer own(String model) {
        return new ModelRenderer("project:models/" + model + ".blocks");
    }

    private static Goal goal(Mason m, String win, String text) {
        Goal goal = m.place("goal", 0, 0, 0).add(new Goal());
        goal.win = win;
        goal.text = text;
        goal.experience = true;
        // Whoever begins with a later one has a sword and some coins, as if they came from the one before.
        goal.sword = !win.equals("way down");
        goal.coins = goal.sword ? 40 : 0;
        return goal;
    }

    private static void advancement(Mason m, String title, String text, String item, String frame, String on) {
        Advancement made = m.place("advancement", 0, 0, 0).add(new Advancement());
        made.title = title;
        made.text = text;
        made.item = item;
        made.frame = frame;
        made.on = on;
        if (!title.equals("Hollow Lake")) made.after = "Hollow Lake";
    }

    /** One of the three of Marta, and the sound that all of them make. */
    private static void shell(Mason m, float x, float y, float z, String signal) {
        Pickup shell = m.item("moon shell", x, y, z, "moon shell", 1);
        shell.signal = signal;
        shell.entity().add(new PointLight(0.5f, 0.8f, 1.1f, 6, 0.4f, 0.1f));
        particles(shell.entity(), "end_rod", "", 2, 0.4f, 0.4f, 0.08f);
    }

    private static void song(Mason m) {
        noise(m.place("song of the shells", 0, 0, 0), "block.amethyst_block.resonate", "shell song", 0, 400);
    }

    private void lamp(Mason m, float x, float y, float z) {
        Entity at = m.place(LAMP, x, y, z);
        blueprints.place(at, LAMP);
    }

    // ---- What the whole game has ----

    private static Sky sky(Mason m, float hour, float dayMinutes, Weather weather, float wind) {
        Sky sky = m.place("sky", 0, 0, 0).add(new Sky());
        sky.hour = hour;
        sky.dayMinutes = dayMinutes;
        sky.weather = weather.word();
        sky.wind = wind;
        return sky;
    }

    /** The root of a blueprint. What hangs from it is private to each one that is placed. */
    private static Entity root(Scene scene, String name) {
        Entity root = scene.create(name);
        root.add(new Blueprint());
        return root;
    }

    private String lamp() {
        Scene scene = new Scene();
        Entity post = root(scene, LAMP);
        post.add(own("lamp_post"));
        post.add(new BoxCollider(0.4f, 3, 0.4f));
        Entity light = scene.create("light");
        light.parent(post);
        light.transform.position.set(0, 2.4f, 0.4f);
        // Under a sky somebody lights them when it gets dark. Below the lake they always burn.
        light.add(new PointLight(1.7f, 1.15f, 0.6f, 10, 0, 0.15f)).atNight = true;
        return serializer.write(scene);
    }

    /** The signal that gives all the echo bells of a level their voice back. */
    private static final String AWAKE = "bells wake";

    /** It rings for somebody who has the hammer, and hurts all that listens near it, whatever they hide behind. Then it is silent until the bells wake again. */
    private String echo() {
        Scene scene = new Scene();
        Entity bell = root(scene, ECHO);
        bell.get(Blueprint.class).shared = AWAKE;
        bell.add(own("echo_bell"));
        bell.add(new BoxCollider(3, 2.8f, 1));
        Entity rope = scene.create("rope");
        rope.parent(bell);
        Trigger pull = rope.add(new Trigger());
        pull.width = pull.depth = 4;
        pull.height = 3;
        pull.use = pull.repeat = true;
        pull.signal = "pulled";
        Entity light = scene.create("glow");
        light.parent(bell);
        light.transform.position.set(0, 1.4f, 0);
        light.add(new PointLight(0.3f, 1.1f, 1.3f, 9, 0, 0.1f));
        ParticleEmitter notes = particles(light, "sonic_boom", "rung", 0, 0.2f, 0, 1);
        notes.burst = 2;
        notes.speed = 0;
        // Who sees notes over a bell knows that it can ring.
        Entity voice = scene.create("voice");
        voice.parent(bell);
        voice.transform.position.set(0, 2.9f, 0);
        particles(voice, "note", "ready", 3, 0.7f, 0.5f, 0.25f).off = "rung";
        Entity mind = scene.create("rules");
        mind.parent(bell);
        mind.add(new Script()).text = """
                # An echo bell rings once, and again when all of them wake.
                let silent = false

                on start
                  send "ready"
                end

                on signal "bells wake"
                  silent = false
                  send "ready"
                end

                on signal "pulled"
                  if silent
                    show("This bell has to find its voice again", 2)
                    return
                  end
                  let ringer = nothing
                  for player in players("rope")
                    if has(player, "bell hammer")
                      ringer = player
                    end
                  end
                  if ringer == nothing
                    show("Only the bell hammer can ring this")
                    return
                  end
                  silent = true
                  send "rung"
                  sound("block.bell.use")
                  for foe in enemies()
                    if distance(foe, "rope") < 34
                      particles("sonic_boom", foe, 1)
                      hurt(foe, 100)
                    end
                  end
                end
                """;
        return serializer.write(scene);
    }

    // ---- The enemies that only this game has ----

    private static GameFoe foe(Scene scene, String name, String mob, float health, float speed) {
        GameFoe foe = scene.create(name).add(new GameFoe());
        foe.name = name;
        foe.look = MobFiles.model(mob);
        foe.health = health;
        foe.speed = speed;
        return foe;
    }

    /** From when to when it has it: 0 and 0 is always. */
    private static GameFoe.Attack attack(GameFoe foe, String kind, float damage, float windup, float rest, float range, int since, int until) {
        GameFoe.Attack attack = new GameFoe.Attack();
        attack.kind = kind;
        attack.damage = damage;
        attack.windup = windup;
        attack.rest = rest;
        attack.range = range;
        attack.sincePhase = since;
        attack.untilPhase = until;
        foe.moves.add(attack);
        return attack;
    }

    private static void phase(GameFoe foe, float below, float speed, String text, String signal) {
        GameFoe.Phase phase = new GameFoe.Phase();
        phase.below = below;
        phase.speed = speed;
        phase.text = text;
        phase.signal = signal;
        foe.phases.add(phase);
    }

    /** The two that end a level. Each phase has one new thing to learn, and all that they do is seen for a second before it hits. */
    private String foes() {
        Scene scene = new Scene();
        GameFoe gale = foe(scene, "The Gale", "breeze", 2700, 4);
        gale.size = 2.1f;
        gale.boss = true;
        gale.width = 1.4f;
        gale.height = 3.2f;
        gale.coins = 50;
        attack(gale, "Blow", 11, 0.6f, 1.6f, 1.8f, 0, 0);
        GameFoe.Attack gusts = attack(gale, "Volley", 8, 0.9f, 2.2f, 14, 0, 0);
        gusts.howMany = 3;
        gusts.ammo = "wind_charge";
        attack(gale, "Leap", 15, 0.9f, 2, 11, 0, 0).radius = 2.4f;
        // Then it sends birds, and the bells are what clears the air.
        GameFoe.Attack birds = attack(gale, "Summon", 0, 1, 5, 20, 1, 0);
        birds.calls = "Gull of the Gale";
        birds.howMany = 2;
        birds.limit = 3;
        GameFoe.Attack storm = attack(gale, "Ring", 8, 1.1f, 2.2f, 14, 1, 0);
        storm.howMany = 10;
        storm.ammo = "wind_charge";
        // Its wind stops blows, so that whoever only strikes takes long, and learns here what the bells are for before the Listener asks for it.
        GameFoe.Attack wind = attack(gale, "Shield", 0, 1, 1.5f, 3, 1, 0);
        wind.seconds = 8;
        wind.limit = 6;
        phase(gale, 0.6f, 1.15f, "Come, wings! Blow them off my roof!", "gale angry");
        GameFoe gull = foe(scene, "Gull of the Gale", "phantom", 40, 3.6f);
        gull.coins = 0;
        gull.size = 0.8f;
        attack(gull, "Blow", 7, 0.7f, 1.6f, 1.6f, 0, 0);

        GameFoe listener = foe(scene, "Listener", "warden", 1900, 2.7f);
        listener.boss = true;
        listener.coins = 100;
        attack(listener, "Blow", 18, 0.8f, 1.6f, 2.4f, 0, 0);
        attack(listener, "Slam", 24, 1.2f, 2.2f, 4.5f, 0, 0);
        attack(listener, "Sonic", 22, 1.3f, 2.4f, 16, 0, 2);
        // The second time, the lake comes to help it, and it is dark.
        attack(listener, "Darkness", 0, 1, 2, 18, 1, 2);
        GameFoe.Attack lake = attack(listener, "Summon", 0, 1.2f, 4, 20, 1, 2);
        lake.calls = "Sleepwalker";
        lake.howMany = 3;
        lake.limit = 4;
        // At last it holds its hands over its ears: blows do little, and the bells go through.
        GameFoe.Attack hands = attack(listener, "Shield", 0, 1, 1.5f, 3, 2, 0);
        hands.seconds = 9;
        hands.limit = 8;
        GameFoe.Attack echoes = attack(listener, "Circles", 18, 1.2f, 2, 16, 2, 0);
        echoes.howMany = 5;
        echoes.radius = 1.8f;
        attack(listener, "Charge", 22, 1.1f, 2.4f, 12, 2, 0);
        phase(listener, 0.68f, 1.1f, "Who... rings... Come to me. Come, all of you.", "listener angry");
        phase(listener, 0.34f, 1.2f, "Too loud. Too loud! Be quiet!", "listener desperate");
        GameFoe walker = foe(scene, "Sleepwalker", "drowned", 60, 2.4f);
        walker.coins = 0;
        attack(walker, "Blow", 8, 0.8f, 1.7f, 1.7f, 0, 0);
        return serializer.write(scene);
    }

    private static Foe placed(Mason m, String name, float x, float y, float z, float yaw, String signal) {
        Entity entity = m.place(name, x, y, z);
        entity.transform.yaw(yaw);
        Foe foe = entity.add(new Foe());
        foe.kind = name;
        foe.signal = signal;
        return foe;
    }

    private void echoBell(Mason m, float x, float y, float z) {
        blueprints.place(m.place(ECHO, x, y, z), ECHO);
    }

    private static GameItem item(Scene scene, String name, String kind, String look, String rarity, int price, String text) {
        GameItem item = scene.create(name).add(new GameItem());
        item.name = name;
        item.kind = kind;
        item.look = "minecraft:" + look;
        item.rarity = rarity;
        item.price = price;
        item.text = text;
        return item;
    }

    private String items() {
        Scene scene = new Scene();
        GameItem harpoon = item(scene, "Harpoon", GameItem.MELEE, "trident", "uncommon", 30, "It has caught more boots than fish.");
        harpoon.damage = 28;
        harpoon.speed = 1.7f;
        harpoon.reach = 3.2f;
        harpoon.arc = 60;
        harpoon.push = 3;
        GameItem hammer = item(scene, "Bell Hammer", GameItem.MELEE, "mace", "epic", 0, "The voice of the bell is in it. What it hits is slow to get up.");
        hammer.damage = 62;
        hammer.speed = 1.15f;
        hammer.reach = 2.8f;
        hammer.arc = 180;
        hammer.push = 9;
        hammer.effect = "slowness";
        hammer.level = 3;
        hammer.seconds = 2.5f;
        GameItem shell = item(scene, "Moon Shell", GameItem.KEY, "nautilus_shell", "rare", 0, "Hold it to your ear and it hums. Marta would know the tune.");
        shell.signal = "shell song";
        shell.spent = false;
        shell.stack = 3;
        GameItem pearl = item(scene, "Pearl Charm", GameItem.WORN, "heart_of_the_sea", "epic", 0, "It always brought her home.");
        pearl.slot = "offhand";
        pearl.armor = 2;
        pearl.health = 40;
        GameItem boots = item(scene, "Warm Boots", GameItem.WORN, "leather_boots", "uncommon", 25, "Somebody's feet are cold now.");
        boots.slot = "feet";
        boots.armor = 3;
        boots.pace = 1.1f;
        GameItem bread = item(scene, "Wind Bread", GameItem.FOOD, "bread", "common", 6, "Mostly air. You feel lighter.");
        bread.health = 35;
        bread.stack = 16;
        bread.effect = "speed";
        bread.seconds = 8;
        GameItem tonic = item(scene, "Storm Tonic", GameItem.DRINK, "honey_bottle", "uncommon", 18, "For the top of the tower, and for what waits under it.");
        tonic.health = 60;
        tonic.stack = 8;
        tonic.effect = "resistance";
        tonic.seconds = 20;
        return serializer.write(scene);
    }

    private String tasks() {
        Scene scene = new Scene();
        Tasks tasks = scene.create("Tasks").add(new Tasks());
        tasks.tasks.add(task("harbour", "The way down", "The bell of Hollow Lake fell into the water. The way to it begins at the old landing.", "harbour key", "harbour done", 15,
                step(Tasks.Kind.SIGNAL, "Dive for the key in Marta's pool", "harbour key"),
                step(Tasks.Kind.REACH, "Follow the shore to the old landing", "old landing"),
                step(Tasks.Kind.SIGNAL, "Drive the drowned off the landing", "landing clear")));
        tasks.tasks.add(task("clapper", "A voice for the bell", "The bell lost its clapper on the way down. Without it, it cannot ring.", "harbour done, chapel", "clapper done", 30,
                step(Tasks.Kind.TALK, "Go down to the chapel and look for Brother Anselm", "Brother Anselm"),
                step(Tasks.Kind.SIGNAL, "Close the sluice, north of the nave", "sluice"),
                step(Tasks.Kind.SIGNAL, "Take the clapper from the Choirmaster", "clapper"),
                step(Tasks.Kind.TALK, "Take the clapper to Hilda, at the Tower of Winds", "Hilda")));
        tasks.tasks.add(task("hammer", "The storm over the lake", "The Gale sits on top of the tower, and its storm keeps the lake shut.", "clapper done", "hammer done", 40,
                step(Tasks.Kind.SIGNAL, "Break the ice over the first wind, in the wood", "wind free"),
                step(Tasks.Kind.SIGNAL, "Turn the first wind vane", "vane one"),
                step(Tasks.Kind.SIGNAL, "Turn the second wind vane", "vane two"),
                step(Tasks.Kind.SIGNAL, "Calm the Gale, at the top of the tower", "gale calm"),
                step(Tasks.Kind.TALK, "Tobias waits for you at the bottom of the lake", "Tobias")));
        tasks.tasks.add(task("listener", "Good night", "Something under the lake has been awake since the bell fell.", "hammer done", "", 100,
                step(Tasks.Kind.REACH, "Find the hall where the bell lies", "bell hall"),
                step(Tasks.Kind.DEFEAT, "Bring the Listener to its knees", "Listener"),
                step(Tasks.Kind.SIGNAL, "Ring the bell of Hollow Lake", "bell rang")));
        Tasks.Step three = new Tasks.Step(Tasks.Kind.BRING, "Find the moon shells and take them to Marta, at the bottom of the lake", "moon shell", 3);
        three.who = "Marta";
        Tasks.Task shells = task("shells", "Three moon shells", "They were her mother's. They hide behind the water, where nobody goes.", "", "", 30, three);
        shells.item = "pearl charm";
        tasks.tasks.add(shells);
        return serializer.write(scene);
    }

    // ---- 1 Hollow Lake ----

    private static final Look VILLAGE = new Look(Theme.mix("podzol,grass_block*11,moss_block*2"), Theme.mix("cobblestone*2,mossy_cobblestone,stone_bricks"), Theme.mix("stone*3,mossy_cobblestone*2,andesite,cobblestone*2"), null,
            Theme.mix("grass_block*6,moss_block*2"), Theme.mix("stone*4,dirt,andesite"), Theme.mix("sand*3,gravel,clay"), List.of("spruce_log", "stripped_spruce_log", "spruce_log"), "cobblestone_stairs", true);
    private static final Look SHORE = new Look(Theme.mix("gravel,sand*11,coarse_dirt"), Theme.mix("gravel,sand*2,cobblestone"), VILLAGE.wall(), null, VILLAGE.crown(), VILLAGE.rock(), VILLAGE.bed(), VILLAGE.pillar(), VILLAGE.stairs(), true);
    private static final Look BOATHOUSE = new Look(Theme.mix("oak_planks,spruce_planks*12"), Theme.mix("stripped_spruce_log[axis=x]"), Theme.mix("spruce_planks*4,dark_oak_planks"), Theme.mix("stripped_spruce_log[axis=x]"),
            Theme.mix("dark_oak_log[axis=x]"), VILLAGE.rock(), VILLAGE.bed(), VILLAGE.pillar(), "spruce_stairs", false);

    /** The front of a house against the north wall, six wide, with its door at the third block. */
    private static void house(Mason m, int x, int z, String wall, String beam) {
        m.fill(x, 0, z - 1, x + 7, 5, z, wall);
        for (int side : new int[] {x, x + 6}) m.fill(side, 0, z - 1, side + 1, 5, z, beam);
        m.fill(x, 4, z - 1, x + 7, 5, z, beam + "[axis=x]");
        m.put(x + 3, 0, z - 1, "spruce_door[facing=south,half=lower]");
        m.put(x + 3, 1, z - 1, "spruce_door[facing=south,half=upper]");
        for (int window : new int[] {x + 1, x + 5}) {
            m.put(window, 1, z - 1, "yellow_stained_glass");
            m.put(window, 2, z - 1, "yellow_stained_glass");
            m.put(window, 1, z, "spruce_trapdoor[facing=south,half=bottom,open=true]");
        }
        for (int step = 0; step < 4; step++) for (int i = -1; i < 8; i++) {
            m.put(x + i, 4 + step, z - step, "dark_oak_stairs[facing=north]");
            if (step > 0) m.put(x + i, 4 + step - 1, z - step, "dark_oak_planks");
        }
        m.light(x + 3.5f, 2.6f, z + 0.4f, 8);
        m.put(x + 2, 2, z, "wall_torch[facing=south]");
    }

    private Mason lake() {
        Mason m = new Mason(Theme.LUSH_CAVES, 11);
        m.look(VILLAGE, 5);
        m.floor(0, 0, 26, 18, 0);
        m.water(16, 10, 23, 16, 0, 4);
        m.floor(26, 5, 30, 9, 0);
        m.look(SHORE, 4);
        m.floor(30, 1, 50, 17, 0);
        m.water(32, 1, 48, 5, 0, 3);
        m.water(30, 1, 32, 4, 0, 2);
        m.floor(50, 8, 54, 12, 0);
        m.look(BOATHOUSE, 5);
        m.floor(54, 2, 72, 17, 0);
        m.water(54, 13, 61, 17, 0, 3);
        m.floor(72, 6, 76, 10, 0);
        m.look(SHORE, 5);
        m.floor(76, 3, 82, 13, 0);
        m.bed(82, 6, 104, 10, 0, 4);
        // Behind the water: under the wall, to a cave that is only a little drier.
        m.bed(90, 2, 94, 6, 0, 4);
        m.look(VILLAGE, 5);
        m.round(86, -7, 98, 2, 0);
        m.look(SHORE, 5);
        m.floor(104, 2, 124, 18, 0);
        m.water(108, 2, 119, 4, 0, 3);
        m.floor(124, 8, 128, 12, 0);
        m.look(Look.of(Theme.OCEAN_MONUMENT, "sand"), 5);
        m.floor(128, 6, 132, 14, 0);
        m.stairs(132, 8, 136, 12, -4, 'w');
        m.floor(136, 8, 140, 12, -4);
        m.build();

        // The square: a path from the houses to the gate, and the tower of a bell that is not there.
        for (int x = 2; x < 26; x++) for (int z = 6; z < 9; z++) if (m.luck(x, 2, z) < 0.86f) m.put(x, -1, z, m.luck(x, 3, z) < 0.5f ? "cobblestone" : m.luck(x, 4, z) < 0.6f ? "gravel" : "mossy_cobblestone");
        for (int z = 1; z < 7; z++) for (int x = 4; x < 6; x++) m.put(x, -1, z, m.luck(x, 3, z) < 0.6f ? "gravel" : "cobblestone");
        house(m, 1, 0, "oak_planks*4,stripped_oak_log", "oak_log");
        house(m, 16, 0, "white_terracotta*3,calcite", "spruce_log");
        m.fill(9, 0, 0, 14, 1, 4, "cobblestone*2,mossy_cobblestone,stone_bricks");
        for (int x : new int[] {9, 13}) for (int z : new int[] {0, 3}) m.fill(x, 1, z, x + 1, 6, z + 1, "stripped_dark_oak_log");
        m.fill(9, 6, 0, 14, 7, 4, "dark_oak_planks");
        for (int x = 8; x < 15; x++) {
            m.put(x, 6, 4, "dark_oak_stairs[facing=north]");
            m.put(x, 7, 3, "dark_oak_stairs[facing=north]");
            m.put(x, 7, 2, "dark_oak_slab[type=bottom]");
        }
        // Only a piece of the rope is left.
        m.put(11, 5, 2, "iron_chain[axis=y]");
        m.put(11, 4, 2, "iron_chain[axis=y]");
        for (int x = 10; x < 13; x++) m.put(x, 1, 1, "candle[candles=3,lit=true]");
        m.light(11.5f, 1.6f, 1.6f, 7);
        // The jetty of Marta.
        for (int x = 13; x < 20; x++) m.put(x, 0, 12, "spruce_slab[type=bottom]");
        for (int z = 10; z < 16; z += 5) m.put(23, 0, z, "oak_fence");
        m.put(14, 0, 14, "barrel[facing=up]");
        m.put(14, 0, 15, "composter");
        m.put(13, 0, 15, "barrel[facing=up]");
        for (int[] at : new int[][] {{1, 4}, {7, 4}, {2, 15}, {8, 13}, {24, 2}, {24, 14}, {10, 16}, {5, 11}, {21, 4}}) m.put(at[0], 0, at[1], m.luck(at[0], 6, at[1]) < 0.4f ? "poppy" : m.luck(at[0], 6, at[1]) < 0.7f ? "oxeye_daisy" : "azure_bluet");
        for (int[] at : new int[][] {{0, 12}, {1, 13}, {0, 16}, {25, 12}, {12, 17}, {7, 17}, {25, 17}}) m.put(at[0], 0, at[1], "fern");
        for (int[] at : new int[][] {{0, 17}, {1, 17}, {0, 14}, {24, 17}}) m.put(at[0], 0, at[1], "oak_leaves[persistent=true]");
        lamp(m, 7.5f, 0, 10.5f);
        lamp(m, 24.5f, 0, 10.5f);
        m.air(12, 0, 9, 9);
        m.spawn("start", 3.5f, 0, 10).transform.yaw(EAST);
        m.area(0, 0, 0, 28, 18, 0, 9);

        Talker tobias = m.person("Tobias", "Tobias", "villager_cleric", 8.5f, 0, 5, SOUTH);
        tobias.lines = List.of(
                hello(1, "You came! I am Tobias. I rang that bell for forty years, and now I cannot sleep for the silence.", when(When.Kind.TASK_NEW, "harbour"), new Answer("What does the bell do?", 2), new Answer("How can I help?", 3)),
                line(2, "It sings something to sleep. My grandfather called it the Listener. Nobody has ever seen it, because nobody ever missed an evening.", new Answer("How can I help?", 3)),
                line(3, "The way down begins at the old landing, past the boathouse. Its key is in Marta's pool. Ask her, she saw it fall.", does(Deed.Kind.START, "harbour"), new Answer("I will find it", 0)),
                hello(4, "Past the boathouse, along the stream, and then down. Look after yourself first. The bell can wait one more evening."));
        Talker marta = m.person("Marta", "Marta", "villager_fisherman", 14.5f, 0, 10.6f, SOUTH);
        marta.lines = List.of(
                hello(1, "The key of the boathouse! It slipped right out of my fingers. Now it lies at the bottom of my pool and shines at me.", not(when(When.Kind.SIGNAL, "harbour key")), new Answer("I can dive for it", 2), new Answer("Is it deep?", 3)),
                line(2, "You have breath for fifteen seconds. Come up before you need to, not when you need to."),
                line(3, "Four metres. The water here is kind, so it is a good place to learn.", new Answer("I can dive for it", 2)),
                hello(4, "Moon shells hide behind the water, where nobody goes. But there is no hurry.", when(When.Kind.TASK_ON, "shells")),
                hello(5, "You have it! One more thing. I lost three moon shells down there. They were my mother's. If you ever see them...", does(Deed.Kind.START, "shells"), new Answer("What do they look like?", 6), new Answer("I will look for them", 0)),
                line(6, "They glow a little, and they hide where nobody goes. Behind the water, mostly.", new Answer("I will look for them", 0)));

        Pickup key = m.item("harbour key", 20.5f, -4, 13.5f, "", 1);
        key.signal = "harbour key";
        key.radius = 1.4f;
        key.entity().add(Mason.model("key_gold"));
        key.entity().add(new PointLight(1.6f, 1.2f, 0.4f, 6, 0.3f, 0.1f));
        particles(key.entity(), "bubble", "", 5, 0.3f, 1.2f, 0.09f);
        m.gate("boathouse gate", 28, 0, 7, true, "harbour key", "");
        m.message("Somewhere behind the houses, a gate opens", "harbour key", 4);

        Cutscene silence = scene(m, "the silent evening", 11.5f, 0, 6, LevelLogic.START, "");
        fade(silence, 0, 0, true);
        fade(silence, 0.2f, 1.6f, false);
        camera(silence, 0, Ease.CUT, 6, 4, 9, 0, 3, -4);
        camera(silence, 5.5f, Ease.SMOOTH, 1, 4, 5, 0, 4, -4);
        camera(silence, 6, Ease.CUT, 14, 6, 13, 8, -2, 7);
        camera(silence, 14, Ease.SMOOTH, 11, 5, 14, 8, -3, 7);
        says(silence, 0.8f, 5, "", "bell", "Every evening for two hundred years, the bell of Hollow Lake rang once.");
        says(silence, 6.2f, 4.6f, "", "iron_chain", "Eleven nights ago its rope broke. The bell rolled down the hill, and the lake took it.");
        says(silence, 11, 3.6f, "Tobias", "", "And since that night, something down there is awake.");
        sound(silence, 6, "minecraft:ambient.underwater.enter");
        sound(silence, 11.4f, "minecraft:entity.warden.heartbeat");

        // The shore. The first ones come out of the lake.
        m.area(1, 28, 1, 52, 17, 0, 7);
        for (int[] at : new int[][] {{33, 14}, {46, 15}, {31, 12}, {48, 7}}) m.put(at[0], 0, at[1], "dead_bush");
        m.fill(38, 0, 14, 42, 1, 16, "spruce_planks");
        m.fill(39, 0, 14, 41, 1, 15, null);
        for (int x = 34; x < 47; x += 4) m.put(x, 0, 4, "lily_pad");
        m.put(36, 0, 5, "short_dry_grass");
        lamp(m, 32.5f, 0, 10.5f);
        lamp(m, 48.5f, 0, 6.5f);
        m.foe("drowned", 40, 0, 8);
        m.foe("drowned", 44, 0, 12);
        m.foe("drowned", 45, 0, 7);
        m.barrel(46.5f, 0, 14.6f);
        m.barrel(31.4f, 0, 15.2f);
        m.door(52, 0, 10, true);

        // The boathouse. Nothing here can hurt anybody: the box, its plate and the lever that takes it back.
        m.area(2, 52, 2, 74, 17, 0, 7);
        for (int x = 57; x < 72; x += 7) m.torch(x, 2);
        m.fill(54, 0, 2, 56, 2, 3, "barrel[facing=south]");
        m.fill(66, 0, 2, 70, 3, 3, "bookshelf,barrel[facing=south]*3");
        for (int z = 13; z < 17; z++) m.put(61, 0, z, z == 16 ? "oak_fence" : null);
        m.fill(55, 0, 14, 59, 1, 16, "oak_planks");
        m.fill(56, 0, 14, 58, 1, 15, null);
        Entity chest = m.spawn("chest", 62.5f, 0, 3.6f);
        chest.add(new BoxCollider(1.6f, 1.1f, 1.3f));
        chest.get(Spawner.class).gives = "harpoon, bread 4";
        m.box("boat stone", 60.5f, 0, 8, "boat reset");
        m.plate("boat plate", 67.5f, 0, 8, "boat plate", "boat plate up");
        m.lever("boat lever", 58.5f, 0, 11, "boat reset", true);
        m.zone("boathouse", 57, 0, 9, 5, 8, "in the boathouse");
        m.message("The gate only stays open while something heavy holds the plate", "in the boathouse", 5);
        m.gate("water gate", 74, 0, 8, true, "boat plate", "boat plate up");
        lamp(m, 70.5f, 0, 14.5f);

        // The stream takes along whoever swims, and it only goes one way.
        m.area(3, 74, -7, 104, 13, 0, 7);
        Liquid stream = m.liquid("stream", 82, 6, 104, 10, -4, -0.125f);
        stream.currentX = 1.6f;
        m.liquid("still water", 90, 2, 94, 6, -4, -0.125f);
        m.fill(88, -1, 4, 96, 4, 6, "stone*3,mossy_cobblestone*2,andesite");
        for (int x = 83; x < 104; x += 5) m.put(x, 0, 5 + x % 2 * 5, "moss_carpet");
        m.torch(78, 3);
        lamp(m, 81.4f, 0, 12.4f);
        m.message("The stream goes where you go. Swim with it", "at the stream", 5);
        m.zone("at the stream", 79, 0, 8, 6, 10, "at the stream");
        particles(m.place("bubbles", 92, -3.5f, 5), "bubble", "", 8, 1, 1.4f, 0.1f);
        m.put(88, 0, -4, "red_mushroom");
        m.put(95, 0, -3, "brown_mushroom");
        m.put(94, 0, -6, "fern");
        m.light(89, 2, -5, 9);
        shell(m, 92, 0, -4, "shell one");
        m.spawn("treasure", 89.5f, 0, -2.5f);
        advancement(m, "Hollow Lake", "Go down to the lake where the bell fell", "bell", "task", "way down");
        advancement(m, "Behind the water", "Find a moon shell where nobody goes", "nautilus_shell", "goal", "shell one");

        // The old landing.
        m.area(4, 104, 2, 126, 18, 0, 7);
        m.zone("old landing", 106.5f, 0, 9, 5, 14, "old landing");
        m.message("The landing is not empty", "old landing", 3);
        m.foe("drowned", 113, 0, 7);
        m.foe("drowned", 112, 0, 13);
        m.foe("drowned", 117, 0, 14);
        Foe ferryman = m.foe("zombie_villager", 119, 0, 9);
        ferryman.entity().name = "the ferryman";
        ferryman.entity().transform.scale.set(1.55f);
        ferryman.health = 130;
        ferryman.damage = 14;
        ferryman.windup = 0.7f;
        ferryman.speed = 2.6f;
        ferryman.width = 1.1f;
        ferryman.height = 2.4f;
        ferryman.range = 2.2f;
        ferryman.coins = 20;
        ferryman.holds = "trident";
        ferryman.drops = "golden_apple";
        Relay clear = m.place("landing clear", 0, 0, 0).add(new Relay());
        clear.on = CrystalDepthsGame.clearedSignal(4);
        clear.signal = "landing clear";
        m.barrel(106, 0, 16.4f);
        m.barrel(122.4f, 0, 16.2f);
        lamp(m, 109.5f, 0, 16.5f);
        lamp(m, 121.5f, 0, 4.5f);
        Pickup flask = m.item("flask", 122.5f, 0, 13, "", 1);
        flask.potions = 1;
        flask.entity().add(Mason.model("potion"));
        m.door(126, 0, 10, true);
        m.area(5, 126, 6, 140, 14, -4, 11);
        m.torch(129, 6);
        m.torch(131, 6);
        m.zone("the steps", 138, -4, 10, 3, 4, "the steps");
        Cutscene down = scene(m, "the way down", 138, -4, 10, "the steps", "way down");
        camera(down, 0, Ease.CUT, -9, 9, 4, -1, 1, 0);
        camera(down, 4.4f, Ease.SMOOTH, -7, 7, 1.5f, 0, 0.5f, 0);
        says(down, 0.4f, 4, "", "prismarine_bricks", "Under the landing there are steps, and under the steps there is singing.");
        fade(down, 3.6f, 0.9f, true);
        song(m);
        // The sun goes down over the village while somebody looks around, and it is night at the steps.
        sky(m, 17.3f, 40, Weather.CLEAR, 0.35f);
        goal(m, "way down", "Find the way down to the bell");
        return m;
    }

    /** What sends a signal as soon as another one goes out. */
    private static void relay(Mason m, String on, String signal) {
        Relay relay = m.place(signal, 0, 0, 0).add(new Relay());
        relay.on = on;
        relay.signal = signal;
    }

    private static Foe waits(Foe foe, String on) {
        foe.on = on;
        return foe;
    }

    private static void script(Mason m, String name, String text) {
        m.place(name, 0, 0, 0).add(new Script()).text = text;
    }

    /** Water that takes along whoever is in it until a signal, and after it is still. */
    private static void current(Mason m, String name, float x0, float z0, float x1, float z1, float low, float high, float currentX, float currentZ, String off) {
        Liquid runs = m.liquid(name, x0, z0, x1, z1, low, high);
        runs.currentX = currentX;
        runs.currentZ = currentZ;
        runs.off = off;
        if (!off.isEmpty()) m.liquid(name + " at rest", x0, z0, x1, z1, low, high).on = off;
    }

    private static Mover platform(Mason m, float x, float y, float z, float moveX, float seconds) {
        Entity platform = m.place("platform", x, y - 0.1f, z);
        platform.add(Mason.model("platform"));
        platform.add(new BoxCollider(3, 0.3f, 3)).offsetY = -0.2f;
        Mover way = platform.add(new Mover());
        way.moveX = moveX;
        way.seconds = seconds;
        way.loop = true;
        return way;
    }

    private static Talker shopkeeper(Mason m, float x, float y, float z) {
        Entity stall = m.place("Bruno", x, y, z);
        Merchant shop = stall.add(new Merchant());
        shop.profession = "farmer";
        shop.level = 2;
        shop.seed = 4;
        shop.sells = "storm tonic, wind bread 3, warm boots, harpoon";
        stall.add(new BoxCollider(0.8f, 1.8f, 0.8f));
        return m.person("Ilo", "Ilo", "villager_cartographer", x + 2.6f, y, z, SOUTH);
    }

    // ---- 2 The Sunken Chapel ----

    private Mason chapel() {
        Mason m = new Mason(Theme.OCEAN_MONUMENT, 23);
        Look stone = Look.of(Theme.OCEAN_MONUMENT, "sand*2,gravel,prismarine");
        Look cave = new Look(Theme.mix("sand*3,gravel,clay"), Theme.mix("gravel"), Theme.mix("stone*2,prismarine,andesite"), null, Theme.mix("stone,prismarine"), stone.rock(), stone.bed(), stone.pillar(), stone.stairs(), true);
        m.look(stone, 6);
        m.floor(0, 2, 16, 14, 0);
        m.floor(16, 6, 20, 10, 0);
        m.look(stone, 7);
        m.floor(20, -2, 46, 18, 0);
        m.water(28, -2, 38, 3, 0, 5);
        m.bed(29, -10, 32, -2, 0, 5);
        m.water(35, -10, 37, -2, 0, 5);
        m.look(stone, 5);
        m.floor(22, -20, 32, -10, 0);
        m.look(cave, 4);
        m.floor(34, -17, 42, -10, 0);
        m.look(stone, 6);
        m.floor(46, 6, 50, 10, 0);
        m.floor(50, 2, 54, 14, 0);
        m.floor(54, 2, 64, 14, -5);
        m.floor(64, 2, 74, 14, 0);
        m.water(74, 2, 78, 14, 0, 3);
        m.floor(78, 2, 84, 14, 3);
        m.bed(84, 2, 94, 14, 3, 4);
        m.floor(94, 2, 98, 14, 3);
        m.floor(98, 6, 102, 10, 3);
        m.look(stone, 7);
        m.floor(102, -4, 126, 20, 3);
        m.look(stone, 5);
        m.floor(126, 6, 130, 10, 3);
        m.floor(130, 4, 134, 12, 3);
        m.stairs(134, 5, 139, 11, 3, 'e');
        m.floor(139, 4, 146, 12, 8);
        m.build();
        song(m);
        relay(m, LevelLogic.START, "chapel");

        // The porch, where there is still air.
        m.area(0, 0, 2, 18, 14, 0, 9);
        m.spawn("start", 3, 0, 8).transform.yaw(EAST);
        m.torch(4, 2);
        m.torch(11, 2);
        m.pillar(2, 4, stone);
        m.pillar(13, 4, stone);
        m.air(8, 0, 8, 7);
        for (int[] at : new int[][] {{1, 12}, {7, 3}, {14, 12}, {9, 13}}) m.put(at[0], 0, at[1], at[0] % 2 == 0 ? "tube_coral" : "horn_coral");
        Talker anselm = m.person("Brother Anselm", "Brother Anselm", "villager_librarian", 9.5f, 0, 6, SOUTH);
        anselm.lines = List.of(
                hello(1, "A visitor! Mind the puddles. When the bell came down it pushed its own air in here, and I have been living in it.", not(heard(1)), new Answer("I am looking for the bell", 2), new Answer("Are you well?", 3)),
                line(2, "It went through the floor and further down. But it left its clapper here, and the Choirmaster keeps it. He does not give things back.", new Answer("How do I get to him?", 4)),
                line(3, "Damp, but well. The singing keeps me company. I only wish that I knew who is singing.", new Answer("I am looking for the bell", 2)),
                line(4, "The way is a dry well, and nobody can jump that far. Close the sluice behind the nave and the water will carry you over.", does(Deed.Kind.GIVE, "bread"), new Answer("Thank you, Brother", 0)),
                hello(5, "The sluice is north of the nave, behind the pool. The water there pushes back, so keep close to the bottom and do not stop."));

        // The nave: first the fight, and then the two ways under the north wall.
        m.area(1, 18, -21, 48, 18, 0, 9);
        m.air(33, 0, 8, 11);
        for (int x : new int[] {24, 41}) for (int z : new int[] {4, 13}) m.pillar(x, z, stone);
        for (int x = 28; x < 40; x += 3) for (int z : new int[] {6, 12}) m.fill(x, 0, z, x + 1, 1, z + 3, "dark_prismarine_slab[type=bottom]");
        m.torch(22, -2);
        m.torch(26, -2);
        m.torch(41, -2);
        for (int z = 7; z < 11; z++) for (int x = 20; x < 46; x++) if (m.luck(x, 5, z) < 0.8f) m.put(x, -1, z, z == 7 || z == 10 ? "dark_prismarine" : "prismarine_bricks");
        m.fill(28, -1, -8, 39, 6, -2, "prismarine_bricks*3,prismarine,dark_prismarine");
        for (int x : new int[] {28, 33, 38}) m.put(x, 1, -2, "sea_lantern");
        // A light on the bottom shows where each one goes, and the second one is darker.
        m.put(30, -6, -3, "sea_lantern");
        m.put(30, -6, -7, "sea_lantern");
        m.light(30.5f, -3.5f, -5, 7);
        m.put(35, -5, -9, "sea_pickle[pickles=3,waterlogged=true]");
        m.foe("drowned", 31, 0, 9);
        m.foe("drowned", 36, 0, 5);
        m.foe("drowned", 38, 0, 15);
        m.foe("bogged", 43, 0, 9);
        m.barrel(22, 0, 16);
        m.barrel(44, 0, 0);
        m.zone("at the pool", 33, 0, 4.5f, 12, 3, "at the pool");
        m.message("Two ways go under the wall. One of them has a current", "at the pool", 5);
        current(m, "sluice water", 29, -10, 32, -2, -5, -0.125f, 0, 1.3f, "sluice");
        particles(m.place("bubbles", 30.5f, -4.5f, -7), "bubble", "", 14, 1, 0.6f, 0.1f);
        m.lever("sluice", 27, 0, -17, "sluice", false);
        m.fill(24, 0, -20, 30, 3, -19, "prismarine_bricks,dark_prismarine");
        m.fill(26, 0, -20, 28, 2, -19, "iron_bars[east=true,west=true]");
        m.torch(23, -20);
        m.light(27, 2, -14, 10);
        m.message("The current stops, and somewhere a well begins to fill", "sluice", 5);
        shell(m, 39.5f, 0, -14.5f, "");
        m.put(35, 0, -16, "tube_coral_block");
        m.put(36, 0, -16, "brain_coral_block");
        m.put(36, 1, -16, "bubble_coral_block");
        m.put(41, 0, -16, "fire_coral_block");
        m.put(41, 0, -12, "bubble_coral");
        m.spawn("treasure", 36.5f, 0, -12.5f);
        m.light(38, 2, -13, 9);
        m.door(48, 0, 8, true);

        // The well. Whoever falls in while it is dry comes out by the ladder.
        m.area(2, 48, 2, 64, 14, 0, 9);
        for (int y = -5; y < 0; y++) m.put(54, y, 8, "ladder[facing=east]");
        Liquid well = m.liquid("well water", 54, 2, 64, 14, -10, -5.125f);
        Mover rises = well.entity().add(new Mover());
        rises.on = "sluice";
        rises.moveY = 5;
        rises.seconds = 6;
        m.torch(52, 2);
        m.light(59, -2.5f, 8, 9);
        for (int[] at : new int[][] {{56, 4}, {61, 12}, {58, 11}, {62, 3}}) m.put(at[0], -5, at[1], "brain_coral_block");
        Pickup coins = m.item("coins in the well", 60.5f, -5, 6.5f, "", 1);
        coins.coins = 15;
        coins.entity().add(Mason.model("coin_stack_medium"));

        // The aisle that broke: first a floor that leans, over calm water, and then a raft over water that brings back whoever falls.
        m.area(3, 64, 2, 100, 14, 0, 13);
        Entity ramp = m.place("ramp", 74, 0, 8);
        ramp.transform.rotation.rotationY(EAST).rotateX((float) -Math.atan2(3, 4));
        ramp.add(Mason.model("ramp"));
        BoxCollider leans = ramp.add(new BoxCollider(3, 0.5f, 5));
        leans.offsetY = -0.5f;
        leans.offsetZ = 2.5f;
        leans.lean = true;
        m.pillar(67, 4, stone);
        m.pillar(67, 11, stone);
        m.torch(70, 2);
        m.torch(81, 2);
        m.torch(96, 2);
        current(m, "back water", 84, 2, 94, 14, -1, 2.875f, -3.8f, 0, "");
        // More than a metre from the edges, or whatever the water takes there would stop it for ever.
        platform(m, 86.6f, 3, 8, 4.8f, 3);
        m.zone("at the raft", 81, 3, 8, 5, 12, "at the raft");
        m.message("The water takes back whoever falls. Wait for the raft", "at the raft", 5);
        m.foe("drowned", 70, 0, 6);
        m.foe("drowned", 71, 0, 11);
        m.foe("bogged", 96.4f, 3, 4.5f);
        m.barrel(96.6f, 3, 12.4f);
        m.door(100, 3, 8, true);

        // The choir.
        m.area(4, 100, -4, 128, 20, 3, 10);
        m.air(114, 3, 8, 10);
        for (int x : new int[] {107, 120}) for (int z : new int[] {1, 14}) m.pillar(x, z, stone);
        for (int x = 105; x < 125; x += 6) m.torch(x, -4);
        for (int z = 6; z < 11; z++) for (int x = 102; x < 126; x++) m.put(x, 2, z, z == 6 || z == 10 ? "dark_prismarine" : "prismarine_bricks");
        // The stalls of the singers, on both sides. Lower than a block, or somebody could dodge from there over the wall.
        for (int x : new int[] {106, 112, 118}) for (int z : new int[] {-1, 17}) if (z > 0 || x != 112) m.fill(x, 3, z, x + 4, 4, z + 1, "dark_prismarine_slab[type=bottom]");
        m.fill(110, 3, -3, 118, 4, -1, "dark_prismarine");
        for (int x = 110; x < 118; x += 2) m.put(x, 4, -2, "candle[candles=2,lit=true]");
        Foe master = m.foe("evoker", 118, 3, 8);
        master.entity().name = "The Choirmaster";
        master.entity().transform.yaw(WEST);
        master.boss = true;
        master.health = 480;
        master.damage = 15;
        master.speed = 2.6f;
        master.coins = 40;
        master.moves = "fangs, volley";
        master.angry = "second voice";
        master.signal = "choirmaster down";
        waits(m.foe("drowned", 109, 3, 16), "second voice");
        waits(m.foe("drowned", 109, 3, 0), "second voice");
        m.message("\"Second voice, if you please!\"", "second voice", 3);
        m.zone("in the choir", 108, 3, 8, 8, 20, "in the choir");
        Cutscene enters = scene(m, "the choirmaster", 118, 3, 8, "in the choir", "");
        camera(enters, 0, Ease.CUT, -9, 3.5f, 4, 0, 1.4f, 0);
        camera(enters, 4.6f, Ease.SMOOTH, -5, 2.4f, 3, 0, 1.7f, 0);
        says(enters, 0.4f, 4.2f, "The Choirmaster", "totem_of_undying", "You are late, and you are out of tune. The clapper stays. It keeps the time.");
        sound(enters, 0.2f, "minecraft:entity.evoker.prepare_summon");
        Pickup clapper = m.item("clapper", 114, 3, 8, "", 1);
        clapper.on = "choirmaster down";
        clapper.signal = "clapper";
        clapper.radius = 1.6f;
        clapper.entity().add(own("clapper"));
        clapper.entity().add(new PointLight(1.6f, 1.2f, 0.5f, 7, 0.4f, 0.1f));
        m.message("He leaves something heavy on the floor", "choirmaster down", 4);
        m.gate("choir gate", 128, 3, 8, true, "clapper", "");
        m.message("The clapper hums in your hand. Hilda has to see this", "clapper", 5);
        advancement(m, "Under the choir", "Take the clapper from the Choirmaster", "gold_block", "task", "clapper");

        m.area(5, 128, 4, 139, 12, 3, 14);
        m.area(6, 139, 4, 146, 12, 8, 9);
        m.torch(131, 4);
        m.torch(142, 4);
        m.zone("the stairs", 143, 8, 8, 5, 8, "the stairs");
        Cutscene up = scene(m, "daylight", 143, 8, 8, "the stairs", "way up");
        camera(up, 0, Ease.CUT, -6, 4, 6, 0, 1, 0);
        camera(up, 4.4f, Ease.SMOOTH, -4, 5, 5, 1, 2, 0);
        says(up, 0.4f, 4, "", "snow_block", "The stairs go up and up, until the cold smells of snow. There is a tower there, and a storm that sits on it.");
        fade(up, 3.6f, 0.9f, true);
        goal(m, "way up", "Bring back the voice of the bell");
        return m;
    }

    // ---- 3 The Tower of Winds ----

    private Mason tower() {
        Mason m = new Mason(Theme.ICE_CAVES, 37);
        // Each terrace has its own ground, so that nobody asks which one it is. Snow lies where nobody walks: next to a light it is only white.
        Look camp = new Look(Theme.mix("dirt_path*3,gravel*2,coarse_dirt*4"), Theme.mix("snow_block*4,cobblestone,stone_bricks*2"), Theme.mix("stone_bricks*4,cracked_stone_bricks,packed_ice,andesite"), null,
                Theme.mix("snow_block"), Theme.mix("stone*3,packed_ice,andesite"), Theme.mix("packed_ice"), List.of("spruce_log", "stripped_spruce_log", "spruce_log"), "stone_brick_stairs", true);
        Look wood = new Look(Theme.mix("podzol*5,coarse_dirt*2,moss_block"), Theme.mix("snow_block*5,mossy_cobblestone,stone"), camp.wall(), null, camp.crown(), camp.rock(), camp.bed(), camp.pillar(), camp.stairs(), true);
        Look foundry = new Look(Theme.mix("bricks*4,packed_mud*2,mud_bricks*3,cobblestone"), Theme.mix("polished_andesite,stone_bricks"), Theme.mix("bricks*4,stone_bricks*2,mud_bricks"), Theme.mix("waxed_cut_copper"),
                Theme.mix("snow_block*2,stone_bricks"), camp.rock(), camp.bed(), List.of("chiseled_stone_bricks", "bricks", "waxed_chiseled_copper"), "brick_stairs", false);
        Look court = new Look(Theme.mix("andesite,polished_andesite*4,stone_bricks*3"), Theme.mix("chiseled_stone_bricks,stone_bricks"), Theme.mix("stone_bricks*5,cracked_stone_bricks,andesite"), null,
                Theme.mix("snow_block*2,stone_bricks"), camp.rock(), camp.bed(), List.of("chiseled_stone_bricks", "polished_andesite", "chiseled_stone_bricks"), "stone_brick_stairs", false);
        Look deck = new Look(Theme.mix("spruce_planks*6,dark_oak_planks"), Theme.mix("stripped_spruce_log[axis=x]"), Theme.mix("spruce_planks*3,stripped_spruce_wood"), Theme.mix("stripped_spruce_log[axis=x]"),
                Theme.mix("spruce_planks,snow_block"), Theme.mix("dark_oak_planks*2,spruce_planks"), camp.bed(), List.of("spruce_log", "stripped_spruce_log", "spruce_log"), "spruce_stairs", false);
        Look tower = new Look(Theme.mix("polished_andesite*3,stone_bricks*2,polished_deepslate"), Theme.mix("waxed_cut_copper*3,waxed_exposed_cut_copper"), Theme.mix("stone_bricks*5,cracked_stone_bricks,andesite"), Theme.mix("waxed_cut_copper"),
                Theme.mix("snow_block*3,stone_bricks"), camp.rock(), camp.bed(), List.of("chiseled_stone_bricks", "waxed_cut_copper", "waxed_chiseled_copper"), "stone_brick_stairs", false);
        m.dim = 0.62f;
        m.look(camp, 5);
        m.floor(0, 0, 28, 16, 0);
        m.floor(11, -5, 15, 0, 0);
        m.look(wood, 5);
        m.round(4, -22, 22, -4, 0);
        m.floor(11, -22, 15, -20, 0);
        m.floor(-2, -16, 4, -10, 3);
        m.look(foundry, 5);
        m.floor(4, -38, 24, -22, 6);
        // The tower broke off here, and one looks down to the trees.
        m.hole(20, -26, 24, -22, 6);
        m.floor(4, -38, 10, -32, 9);
        m.look(court, 5);
        m.round(4, -54, 22, -38, 12);
        m.floor(15, -42, 19, -38, 12);
        m.floor(18, -49, 22, -43, 12);
        m.hole(22, -54, 34, -38, 12);
        m.look(deck, 3);
        m.floor(34, -54, 46, -41, 12);
        m.look(tower, 3);
        m.round(26, -78, 50, -54, 18);
        m.floor(36, -56, 42, -54, 18);
        m.build();
        song(m);

        // The camp.
        m.area(0, 0, -2, 28, 16, 0, 9);
        m.spawn("start", 4, 0, 11).transform.yaw(EAST);
        m.air(14, 0, 8, 10);
        house(m, 17, 0, "spruce_planks*4,stripped_spruce_log", "spruce_log");
        m.put(13, 0, 9, "campfire[lit=true]");
        m.light(13.5f, 0.8f, 9.5f, 10);
        m.fill(4, 0, 1, 7, 1, 2, "stone_bricks");
        m.put(4, 1, 1, "blast_furnace[lit=true,facing=south]");
        m.put(5, 1, 1, "anvil[facing=east]");
        m.put(6, 1, 1, "smithing_table");
        m.put(8, 0, 1, "lava_cauldron");
        m.light(5, 1.5f, 2.6f, 8);
        for (int x = 20; x < 26; x++) m.put(x, 3, 9, x % 2 == 0 ? "red_wool" : "white_wool");
        for (int x : new int[] {20, 25}) m.fill(x, 0, 9, x + 1, 3, 10, "spruce_fence");
        for (int[] at : new int[][] {{1, 2}, {1, 14}, {26, 14}, {10, 14}}) for (int y = 0; y < 3; y++) m.put(at[0], y, at[1], y < 1 ? "spruce_log" : "spruce_leaves[persistent=true]");
        // The snow that was swept aside.
        for (int[] at : new int[][] {{2, 14}, {3, 14}, {2, 13}, {25, 2}, {26, 2}, {26, 3}, {11, 14}}) m.put(at[0], 0, at[1], "snow_block");
        lamp(m, 9.5f, 0, 6.5f);
        lamp(m, 17.5f, 0, 12.5f);
        Talker hilda = m.person("Hilda", "Hilda", "villager_toolsmith", 7.5f, 0, 4, SOUTH);
        hilda.lines = List.of(
                hello(1, "I know that hum. That is the clapper of my bell! My grandmother cast it, and I have waited all my life to be asked.", not(heard(1)), new Answer("The bell lies under the lake", 2), new Answer("Can you mend it?", 2)),
                line(2, "A bell needs a voice, and a voice needs an arm. Hold still. There. Now the clapper has a handle, and you have a hammer.", does(Deed.Kind.GIVE, "bell hammer"), does(Deed.Kind.START, "hammer"), new Answer("It is heavy", 3), new Answer("What now?", 4)),
                line(3, "It is supposed to be. Swing it slowly and mean it. What it hits thinks twice about getting up.", new Answer("What now?", 4)),
                line(4, "Something sits on top of the tower and keeps a storm on the lake. We call it the Gale. While it blows, nobody gets down to the bottom.", new Answer("How do I get up there?", 5)),
                line(5, "The stairs are gone, but the wind is not. The first one sleeps under the ice, in the wood: wake it with the hammer. Then two vanes tell it where to go.", new Answer("I am on my way", 0)),
                again(hello(6, "Lost it? You are as bad as my apprentice. Here, I made two.", not(when(When.Kind.ITEM, "bell hammer")), does(Deed.Kind.GIVE, "bell hammer"))),
                hello(7, "Two vanes, and then the Gale. Come down in one piece, please. The hammer too."));
        Talker ilo = shopkeeper(m, 21.4f, 0, 7.6f);
        ilo.lines = List.of(
                hello(1, "Welcome to the highest shop in the world! My brother Bruno does the selling, and I do the talking.", new Answer("What do you have?", 2), new Answer("What is up there?", 3), new Answer("Goodbye", 0)),
                line(2, "Storm tonic, for when it hits hard. Wind bread, for when you have to run. Boots, because the snow is snow.", new Answer("What is up there?", 3), new Answer("Goodbye", 0)),
                line(3, "Wind. It is a good wind if you step into it and a bad one if you argue with it. There is a ledge to the west that only a jump gets you to.", new Answer("What do you have?", 2), new Answer("Goodbye", 0)));

        // The wood. The first wind sleeps under ice, and only the hammer wakes it. Hilda is a few steps away, for whoever came without.
        m.area(1, -2, -22, 24, -4, 0, 9);
        for (int z = -13; z < -5; z++) for (int x = 14; x < 22; x++) if (Math.hypot((x - 17.6) / 1.2, z + 9.4) < 2.7 + m.luck(x, 3, z) * 0.6) m.put(x, -1, z, m.luck(x, 4, z) < 0.3f ? "blue_ice" : "ice");
        for (int[] at : new int[][] {{6, -19, 4}, {8, -21, 5}, {19, -20, 4}, {17, -21, 5}, {5, -8, 2}, {20, -6, 2}}) tree(m, at[0], at[1], at[2]);
        m.fill(8, 0, -8, 11, 1, -7, "spruce_log[axis=x]");
        m.put(18, 0, -7, "moss_carpet");
        m.zone("at the wind", 13, 0, -10, 12, 8, "at the wind");
        m.message("Under the ice something breathes. A hammer would wake it", "at the wind", 6);
        Entity ice = m.place("the ice", 13, 0, -20);
        ice.add(own("ice_lid"));
        Mover breaks = ice.add(new Mover());
        breaks.on = "wind free";
        breaks.moveY = -1.6f;
        breaks.seconds = 0.5f;
        particles(m.place("splinters", 13, 0.4f, -20), "snowflake", "wind free", 0, 2, 1.2f, 0.4f).burst = 50;
        noise(m.place("crack", 13, 0, -20), "block.glass.break", "wind free", 0, 40);
        Trigger strike = m.zone("on the ice", 13, 0, -18, 7, 7, "strike");
        strike.use = strike.repeat = true;
        script(m, "ice rules", """
                # Only the bell hammer breaks the ice over the first wind.
                let broken = false

                on signal "strike"
                  if broken
                    return
                  end
                  for player in players("on the ice")
                    if has(player, "bell hammer") and not broken
                      broken = true
                      send "wind free"
                      show("The ice breaks. Step into the wind, and it will lift you", 5)
                    end
                  end
                  if not broken
                    show("Too thick for a sword. Hilda, in the camp, makes heavier things", 5)
                  end
                end
                """);
        m.wind("first wind", 11, -22, 15, -18, 0, 7.5f, 0, 4.5f, -1.2f).on = "wind free";
        m.foe("frostbite", 8, 0, -14);
        m.foe("frostbite", 18, 0, -13);
        m.foe("stray", 19, 0, -16);
        m.pad(7, 0, -13, -5, 13, 0);
        m.spawn("treasure", 0.5f, 3, -14);
        Pickup flask = m.item("flask", 0.5f, 3, -11.5f, "", 1);
        flask.potions = 1;
        flask.entity().add(Mason.model("potion"));
        m.light(1, 5, -13, 8);
        lamp(m, 10.5f, 0, -6.5f);
        lamp(m, 9.5f, 0, -17.5f);

        // The foundry, where the bell was cast: its mould is still in the pit. A pad to a ledge, and a fall that only costs the walk back.
        m.area(2, 4, -38, 24, -22, 6, 9);
        for (int z = -33; z < -26; z++) for (int x = 17; x < 24; x++) {
            double far = Math.hypot(x - 20, z + 30);
            if (far < 3.4) m.put(x, 5, z, far < 1.5 ? "magma_block" : far < 2.5 ? "polished_blackstone" : "waxed_cut_copper");
            if (far >= 1.5 && far < 2.5) m.put(x, 5, z, "chiseled_nether_bricks");
            if (far >= 1.5 && far < 2.5 && z < -30) m.fill(x, 6, z, x + 1, 8, z + 1, "bricks*3,mud_bricks");
        }
        m.fill(23, 6, -33, 24, 10, -32, "spruce_log");
        m.fill(20, 9, -33, 23, 10, -32, "stripped_spruce_log[axis=x]");
        m.put(20, 8, -33, "iron_chain");
        m.light(20, 7.2f, -29, 9);
        m.put(5, 6, -24, "blast_furnace[lit=true,facing=south]");
        m.put(5, 7, -24, "blast_furnace[facing=south]");
        m.put(5, 6, -23, "lava_cauldron");
        m.light(6.2f, 7, -22.6f, 7);
        for (int[] at : new int[][] {{11, -37}, {12, -37}, {11, -36}}) m.put(at[0], 6, at[1], "raw_copper_block");
        m.put(12, 6, -36, "raw_gold_block");
        m.pad(7.5f, 6, -29.2f, 0, 13, -5);
        vane(m, 6.5f, 9, -35.5f, "vane one");
        m.message("The vane turns, and a new wind rises in the north", "vane one", 4);
        m.wind("second wind", 15, -38, 19, -34, 6, 13.5f, 0, 4.5f, -1.2f).on = "vane one";
        m.foe("stray", 20, 6, -34);
        m.foe("frostbite", 13, 6, -28);
        m.foe("frostbite", 14, 6, -31);
        m.pillar(8, -24, foundry);
        m.pillar(18, -24, foundry);
        m.torch(13, -38);
        m.torch(21, -38);
        m.barrel(22.4f, 6, -35.6f);

        // The court of the winds, with a rose of copper in its floor, and then the gap. The wind blows across it, and under it there is nothing.
        m.area(3, 4, -54, 46, -38, 12, 9);
        for (int z = -52; z < -40; z++) for (int x = 7; x < 19; x++) {
            int dx = Math.abs(x - 12), dz = Math.abs(z + 46), most = Math.max(dx, dz), least = Math.min(dx, dz);
            boolean ray = least == 0 || most < 5 && least <= 1 && most <= 2 || dx == dz && most < 4;
            if (most < 7 && ray) m.put(x, 11, z, z < -46 && dx == 0 ? "waxed_copper_block" : "waxed_oxidized_cut_copper");
            else if (Math.round(Math.hypot(dx, dz)) == 5) m.put(x, 11, z, "polished_deepslate");
        }
        m.put(12, 12, -46, "waxed_chiseled_copper");
        m.put(12, 13, -46, "lightning_rod[facing=up]");
        // Rags on a line, which show where the wind goes.
        for (int x = 6; x < 9; x++) m.put(x, 12, -43, "snow[layers=2]");
        // On the other side, the deck of whoever watched the lake: a mast with its flag, crates and a fire.
        m.fill(44, 12, -43, 45, 17, -42, "spruce_log");
        for (int y = 14; y < 17; y++) for (int x = 41; x < 44; x++) m.put(x, y, -43, (x + y) % 2 == 0 ? "light_blue_wool" : "white_wool");
        m.put(35, 12, -53, "barrel[facing=up]");
        m.put(36, 12, -53, "barrel[facing=south]");
        m.put(35, 13, -53, "barrel[facing=west]");
        m.put(34, 12, -52, "hay_block");
        m.put(45, 12, -53, "campfire[lit=true]");
        m.light(45, 13, -52.2f, 8);
        platform(m, 23.6f, 12, -46, 8.8f, 4.5f);
        m.wind("cross wind", 26, -54, 30, -38, 11, 15, 0, 0, 1.1f);
        m.zone("at the gap", 19.5f, 12, -46, 5, 14, "at the gap");
        m.message("The wind pushes south in the middle. Lean against it", "at the gap", 5);
        m.pillar(8, -51, court);
        m.pillar(17, -51, court);
        m.torch(12, -54);
        m.torch(42, -54);
        m.foe("stray", 8, 12, -46);
        m.foe("frostbite", 11, 12, -42);
        m.foe("stray", 43, 12, -42);
        m.foe("frostbite", 39, 12, -44);
        vane(m, 43.5f, 12, -48.5f, "vane two");
        m.message("The storm lets you in", "vane two", 4);
        m.wind("third wind", 37, -54, 41, -50, 12, 19.5f, 0, 4.5f, -1.2f).on = "vane two";
        Pickup second = m.item("flask", 36, 12, -42.5f, "", 1);
        second.potions = 1;
        second.entity().add(Mason.model("potion"));

        // The top.
        m.area(4, 26, -78, 50, -54, 18, 12);
        for (int z = -78; z < -54; z++) for (int x = 26; x < 50; x++) {
            double far = Math.hypot(x + 0.5 - 38, z + 0.5 + 66);
            if (Math.round(far) == 7) m.put(x, 17, z, "waxed_cut_copper");
            else if (far > 4 && far < 7 && Math.abs(Math.abs(x + 0.5 - 38) - Math.abs(z + 0.5 + 66)) < 1) m.put(x, 17, z, "waxed_weathered_cut_copper");
        }
        m.air(38, 18, -66, 11);
        for (int x : new int[] {31, 44}) for (int z : new int[] {-73, -60}) m.pillar(x, z, tower);
        for (int z = -69; z < -62; z++) for (int x = 35; x < 42; x++) if (Math.hypot(x - 38, z + 66) < 3.6f) m.put(x, 17, z, Math.hypot(x - 38, z + 66) < 2 ? "waxed_oxidized_cut_copper" : "waxed_cut_copper");
        for (float[] at : new float[][] {{31.5f, -72.5f}, {44.5f, -72.5f}, {31.5f, -59.5f}, {44.5f, -59.5f}}) m.light(at[0], 22.4f, at[1], 11);
        placed(m, "The Gale", 38, 18, -68, SOUTH, "gale calm");
        // Two old bells. Here they help, and at the bottom of the lake they are needed.
        echoBell(m, 30.5f, 18, -66);
        echoBell(m, 45.5f, 18, -66);
        script(m, "roof rules", """
                # The bells of the roof wake again when the Gale is angry.
                on signal "on the top"
                  wait 5 seconds
                  show("Two old bells. The hammer knows them: ring one, and the Gale loses its breath", 7)
                end

                let calm = false

                on signal "gale angry"
                  send "bells wake"
                  wait 5 seconds
                  if not calm
                    show("It wraps itself in wind, and blows do little. The bells go through, and no wing stands their voice", 7)
                  end
                  while not calm
                    wait 20 seconds
                    if not calm
                      send "bells wake"
                      show("The bells found their voice again", 3)
                    end
                  end
                end

                on signal "gale calm"
                  calm = true
                end
                """);
        // Beside the pillars there is a wind that lifts nobody, only to be seen.
        particles(m.place("storm", 38, 20, -66), "gust", "", 1, 9, 0.3f, 0.3f).off = "gale calm";
        noise(m.place("howling", 38, 20, -66), "entity.breeze.idle_air", "", 5, 30).off = "gale calm";
        m.zone("on the top", 38, 18, -58, 20, 6, "on the top");
        Cutscene roars = scene(m, "the gale", 38, 18, -68, "on the top", "");
        camera(roars, 0, Ease.CUT, 3, 3, 10, 0, 1.6f, 0);
        camera(roars, 4.6f, Ease.SMOOTH, -2, 2, 6, 0, 2, 0);
        says(roars, 0.4f, 4, "The Gale", "wind_charge", "Down! Down! Everything goes down in the end!");
        sound(roars, 0.2f, "minecraft:entity.breeze.inhale");
        Cutscene calm = scene(m, "the calm", 38, 18, -66, "gale calm", "storm over");
        camera(calm, 0, Ease.CUT, 6, 5, 9, 0, 1, 0);
        camera(calm, 6.4f, Ease.SMOOTH, 9, 9, 14, 0, 0, 0);
        says(calm, 0.6f, 5.4f, "", "bell", "The wind lies down like a tired dog. Far below the lake is flat, and in the middle of it a light goes round and round, down to the bottom.");
        fade(calm, 5.8f, 0.8f, true);
        advancement(m, "Above the weather", "Calm the Gale on top of the tower", "wind_charge", "goal", "gale calm");
        // The storm of the whole story. It ends with the one that made it, and the sun comes up over the lake.
        sky(m, 19, 0, Weather.STORM, 1);
        SkyChange morning = m.place("the storm ends", 38, 18, -66).add(new SkyChange());
        morning.on = "gale calm";
        morning.weather = Weather.CLEAR.word();
        morning.toHour = 7;
        morning.seconds = 5;
        goal(m, "storm over", "Calm the storm at the top of the tower");
        return m;
    }

    /** A small spruce. */
    private static void tree(Mason m, int x, int z, int high) {
        for (int y = 0; y < high; y++) {
            m.put(x, y, z, y < high - 1 ? "spruce_log" : "spruce_leaves[persistent=true]");
            if (y > 0 && y < high - 1 && (high - y) % 2 == 0) for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) m.put(x + side[0], y, z + side[1], "spruce_leaves[persistent=true]");
        }
    }

    /** A lever with the arrow of a vane, which turns once somebody pulls it. */
    private static void vane(Mason m, float x, float y, float z, String signal) {
        Entity vane = m.place("wind vane", x, y, z);
        vane.add(own("vane"));
        vane.add(new BoxCollider(1, 1.6f, 1));
        Trigger turn = vane.add(new Trigger());
        turn.width = turn.depth = 4;
        turn.height = 2;
        turn.use = true;
        turn.signal = signal;
        Mover arrow = vane.add(new Mover());
        arrow.on = signal;
        arrow.turn = 540;
        arrow.seconds = 2.4f;
        noise(vane, "block.copper.break", signal, 0, 30);
        particles(vane, "gust", signal, 0, 0.6f, 0, 0.8f).burst = 3;
        m.light(x, y + 1.6f, z + 1, 7);
    }

    // ---- 4 Where the Bell Sleeps ----

    /** A way that is paler than the floor around it. */
    private static void walk(Mason m, int x0, int z0, int x1, int z1) {
        for (int z = z0; z < z1; z++) for (int x = x0; x < x1; x++) if (m.luck(x, 9, z) < 0.86f) m.put(x, -1, z, m.luck(x, 10, z) < 0.25f ? "chiseled_tuff_bricks" : "tuff_bricks");
    }

    /** A lantern of the sea on a low post, for an edge that has to be seen. */
    private static void glow(Mason m, int x, int y, int z) {
        m.put(x, y, z, "polished_tuff_wall");
        m.put(x, y + 1, z, "sea_lantern");
        m.place("Light", x + 0.5f, y + 2.2f, z + 0.5f).add(new PointLight(0.55f, 0.95f, 1.05f, 12, 0, 0));
    }

    private Mason deep() {
        Mason m = new Mason(Theme.ANCIENT_CITY, 53);
        // The edges are paler than the floors, and a way of tuff goes through all of it: it is dark, but nobody walks blind.
        Look plain = Look.of(Theme.ANCIENT_CITY, "gravel,sculk,deepslate");
        Look city = new Look(Theme.mix("sculk,deepslate_tiles*4,cracked_deepslate_tiles,deepslate_bricks*4,polished_deepslate*2"), Theme.mix("polished_tuff*4,chiseled_tuff"), plain.wall(), plain.band(), Theme.mix("polished_tuff*3,tuff_bricks*2,sculk"), plain.rock(),
                Theme.mix("gravel,prismarine,clay"), plain.pillar(), plain.stairs(), plain.rough());
        m.look(city, 6);
        m.floor(0, 0, 20, 16, 0);
        m.floor(20, 6, 24, 10, 0);
        m.floor(24, -4, 48, 20, 0);
        m.floor(48, 6, 52, 10, 0);
        m.floor(52, 2, 56, 14, 0);
        m.bed(56, 4, 80, 12, 0, 5);
        m.bed(66, 0, 69, 4, 0, 5);
        m.look(new Look(city.floor(), city.border(), city.wall(), city.band(), city.crown(), city.rock(), city.bed(), city.pillar(), city.stairs(), true), 4);
        m.floor(63, -9, 73, 0, 0);
        m.look(city, 6);
        m.floor(80, 0, 92, 16, 0);
        m.floor(92, 6, 96, 10, 0);
        m.look(city, 8);
        m.floor(96, -10, 134, 26, 0);
        m.build();
        song(m);

        walk(m, 2, 6, 24, 10);
        walk(m, 24, 7, 35, 9);
        walk(m, 38, 7, 56, 9);
        walk(m, 80, 7, 96, 9);

        // The bottom of the lake, where the others wait.
        m.area(0, 0, 0, 22, 16, 0, 9);
        m.spawn("start", 3, 0, 8).transform.yaw(EAST);
        m.torch(4, 0);
        m.torch(15, 0);
        m.put(10, 0, 10, "soul_campfire[lit=true]");
        m.light(10.5f, 0.8f, 10.5f, 9);
        m.fill(1, 0, 13, 3, 1, 15, "barrel[facing=up]");
        m.put(17, 0, 13, "white_bed[facing=east,part=foot]");
        m.put(18, 0, 13, "white_bed[facing=east,part=head]");
        lamp(m, 6.5f, 0, 12.5f);
        lamp(m, 17.5f, 0, 4.5f);
        for (int x : new int[] {19, 24}) for (int z : new int[] {5, 10}) glow(m, x, 0, z);
        m.air(10, 0, 8, 8);
        Talker tobias = m.person("Tobias", "Tobias", "villager_cleric", 9.5f, 0, 5.5f, SOUTH);
        tobias.lines = List.of(
                hello(1, "I came down with a new rope. Marta rowed. The bell is behind these halls, and so is the one who listens.", not(heard(1)), does(Deed.Kind.START, "listener"), new Answer("What does it want?", 2), new Answer("How do I stop it?", 3)),
                line(2, "What anybody wants after eleven bad nights. It is not wicked. It is awake, and every little noise hurts.", new Answer("How do I stop it?", 3)),
                line(3, "There are old bells in the hall. They crack its anger, but only a hammer with the voice of the big one can ring them. And each of them has to rest after it rang.", new Answer("I have the hammer", 4), new Answer("I have no hammer", 5), new Answer("I see", 0)),
                line(4, "Then tire it out, and ring the bell of Hollow Lake. I would do it myself, but these arms are only good for ropes.", when(When.Kind.ITEM, "bell hammer")),
                again(line(5, "Hilda thought of that. She sent another one. She says that you owe her a dinner.", not(when(When.Kind.ITEM, "bell hammer")), does(Deed.Kind.GIVE, "bell hammer"))),
                again(hello(6, "Without a hammer the old bells stay silent. Take this one.", not(when(When.Kind.ITEM, "bell hammer")), does(Deed.Kind.GIVE, "bell hammer"))),
                hello(7, "Walk softly. And when it is over, ring it well. They should hear it in the village."));
        Talker marta = m.person("Marta", "Marta", "villager_fisherman", 14.5f, 0, 9, SOUTH);
        marta.lines = List.of(
                hello(1, "My mother's shells... Listen, they still know the song. Then this is for you. It always brought her home.", when(When.Kind.TASK_DONE, "shells"), not(heard(1))),
                hello(2, "I can hear the shells when it is quiet down here. One of them hums behind the water of the long hall.", when(When.Kind.TASK_ON, "shells")),
                hello(3, "I lost three moon shells down here. They were my mother's. If you ever see them...", when(When.Kind.TASK_NEW, "shells"), does(Deed.Kind.START, "shells"), new Answer("I will look for them", 0)),
                hello(4, "The boat is tied well. Come back, and we all go home."));
        m.item("bread", 16, 0, 14, "bread", 3);

        // Two stones for two plates. The gate is only open while both are down.
        m.area(1, 22, -4, 50, 20, 0, 9);
        m.air(36, 0, 8, 11);
        m.scatter(25, -3, 48, 19, 0, "sculk_vein[down=true]", 0.1f);
        for (int x : new int[] {27, 45}) for (int z : new int[] {-1, 16}) m.pillar(x, z, city);
        m.torch(30, -4);
        m.torch(36, -4);
        m.torch(42, -4);
        glow(m, 25, 0, 15);
        glow(m, 34, 0, 15);
        glow(m, 47, 0, 5);
        glow(m, 47, 0, 11);
        glow(m, 34, 0, 1);
        // Walls that come to the knee. The stones have to go around them.
        m.fill(36, 0, -1, 37, 1, 6, "polished_deepslate,deepslate_bricks*3");
        m.fill(36, 0, 10, 37, 1, 17, "polished_deepslate,deepslate_bricks*3");
        m.fill(33, 0, 16, 36, 1, 17, "deepslate_bricks*3,polished_deepslate");
        m.box("north stone", 31.5f, 0, 2.5f, "crypt reset");
        m.box("south stone", 31.5f, 0, 13.5f, "crypt reset");
        m.plate("north plate", 42.5f, 0, 2.5f, "north down", "north up");
        m.plate("south plate", 42.5f, 0, 13.5f, "south down", "south up");
        m.lever("crypt lever", 26, 0, 4.5f, "crypt reset", true);
        m.zone("in the crypt", 27, 0, 8, 5, 12, "in the crypt");
        m.message("Two plates, two stones. The lever brings the stones back", "in the crypt", 6);
        m.gate("crypt gate", 50, 0, 8, true, "crypt open", "crypt shut");
        m.message("Both plates are down, and the gate opens", "crypt open", 4);
        script(m, "crypt rules", """
                # The gate is open while both plates are down.
                let north = false
                let south = false

                function look()
                  if north and south
                    send "crypt open"
                  end
                end

                on signal "north down"
                  north = true
                  look()
                end

                on signal "north up"
                  north = false
                  send "crypt shut"
                end

                on signal "south down"
                  south = true
                  look()
                end

                on signal "south up"
                  south = false
                  send "crypt shut"
                end
                """);

        // The long hall under water. It pushes back, and in the middle there is no air.
        m.area(2, 50, -9, 94, 16, 0, 9);
        current(m, "cold stream", 56, 4, 80, 12, -5, -0.125f, -1.3f, 0, "");
        m.liquid("quiet water", 66, 0, 69, 4, -5, -0.125f);
        m.fill(63, -1, 3, 72, 6, 13, "deepslate_bricks*4,cracked_deepslate_bricks,deepslate_tiles");
        m.fill(63, -1, 2, 72, 6, 3, "deepslate_bricks*4,cracked_deepslate_bricks");
        m.fill(66, -1, 1, 69, 6, 2, "deepslate_bricks");
        for (int x = 58; x < 80; x += 5) m.put(x, -6, 8, "sea_lantern");
        m.light(60, -3, 8, 9);
        m.light(68, -3.5f, 7, 9);
        m.light(76, -3, 8, 9);
        m.torch(53, 2);
        for (int[] at : new int[][] {{55, 3}, {55, 12}, {81, 3}, {81, 12}, {92, 5}, {91, 10}}) glow(m, at[0], 0, at[1]);
        m.zone("at the stream", 54, 0, 8, 4, 12, "at the stream");
        m.message("Breathe in here. The wall ends nine metres further on", "at the stream", 6);
        particles(m.place("bubbles", 67.5f, -4.5f, 3), "bubble", "", 10, 0.8f, 1.2f, 0.1f);
        shell(m, 66, 0, -6, "");
        m.spawn("treasure", 70.5f, 0, -5.5f);
        m.light(68, 2, -5, 9);
        m.put(64, 0, -8, "sculk_shrieker");
        m.put(72, 0, -8, "sculk_catalyst");
        m.foe("drowned", 86, 0, 5);
        m.foe("drowned", 87, 0, 11);
        m.foe("skeleton", 90, 0, 3);
        Entity chest = m.spawn("chest", 84.5f, 0, 1.6f);
        chest.add(new BoxCollider(1.6f, 1.1f, 1.3f));
        chest.get(Spawner.class).gives = "storm tonic 2, golden_apple";
        m.torch(88, 0);
        m.barrel(90.4f, 0, 14.4f);
        lamp(m, 82.5f, 0, 13.5f);
        m.door(94, 0, 8, true);

        // The hall.
        m.area(3, 94, -10, 134, 26, 0, 14);
        Trigger hall = m.zone("bell hall", 101, 0, 8, 8, 30, "bell hall");
        hall.height = 5;
        m.air(114, 0, 8, 14);
        for (int x : new int[] {105, 121}) for (int z : new int[] {-3, 18}) m.pillar(x, z, city);
        for (int x = 99; x < 116; x += 8) for (int z : new int[] {3, 13}) {
            m.put(x, 0, z, "polished_deepslate_wall");
            m.put(x, 1, z, "soul_lantern");
            m.light(x + 0.5f, 1.4f, z + 0.5f, 8);
        }
        m.scatter(97, -9, 122, 25, 0, "sculk_vein[down=true]", 0.12f);
        for (int x = 99; x < 134; x += 6) m.torch(x, -10);
        for (int z = 5; z < 12; z++) for (int x = 96; x < 128; x++) if (m.luck(x, 5, z) < 0.75f) m.put(x, -1, z, z == 5 || z == 11 ? "chiseled_deepslate" : "polished_deepslate");
        for (int z = 1; z < 16; z++) for (int x = 122; x < 134; x++) {
            double far = Math.hypot(x - 129, z - 8);
            if (far < 6 + m.luck(x, 6, z)) m.put(x, -1, z, far < 4 && m.luck(x, 7, z) < 0.5f ? "sculk_catalyst" : "sculk");
        }
        Entity bell = m.place("the bell of Hollow Lake", 129, 0, 8);
        bell.add(own("great_bell"));
        bell.transform.rotation.rotationZ(-0.16f);
        bell.add(new BoxCollider(6, 4.6f, 6));
        bell.add(new PointLight(1.5f, 1.1f, 0.4f, 12, 0, 0.1f));
        Trigger pull = m.place("the rope", 129, 0, 8).add(new Trigger());
        pull.width = pull.depth = 9.5f;
        pull.height = 4;
        pull.use = pull.repeat = true;
        pull.signal = "rope";
        for (float[] at : new float[][] {{102.5f, -5.5f}, {102.5f, 21.5f}, {118.5f, -6.5f}, {118.5f, 22.5f}}) echoBell(m, at[0], 0, at[1]);
        for (int[] at : new int[][] {{98, 0}, {98, 15}, {111, -4}, {111, 20}, {126, -2}, {126, 18}}) glow(m, at[0], 0, at[1]);

        // In each of its phases the bells do something that no weapon does: they hurt it, they send its helpers to sleep, and they go through its hands.
        placed(m, "Listener", 117, 0, 8, WEST, "listener down");
        Cutscene wakes = scene(m, "the listener", 117, 0, 8, "bell hall", "");
        camera(wakes, 0, Ease.CUT, -10, 5, 8, 12, 2, 0);
        camera(wakes, 3.6f, Ease.SMOOTH, -8, 3, 5, 0, 2, 0);
        camera(wakes, 7.4f, Ease.SMOOTH, -5, 2, 3, 0, 2.6f, 0);
        says(wakes, 0.4f, 3, "", "bell", "There it lies, the bell of Hollow Lake.");
        says(wakes, 3.8f, 3.6f, "", "echo_shard", "And something stands before it, with its head to one side. It has heard your heart.");
        sound(wakes, 3.6f, "minecraft:entity.warden.roar");
        script(m, "bell rules", """
                # The bell of Hollow Lake can be rung once the Listener is tired.
                let tired = false
                let rung = false

                on signal "bell hall"
                  wait 3 seconds
                  show("Ring the four old bells with the hammer. The notes show which ones are awake", 6)
                end

                on signal "listener angry"
                  send "bells wake"
                  wait 5 seconds
                  if not tired
                    show("The bells are awake again. Whoever walks in their sleep lies down when one rings", 7)
                  end
                end

                on signal "listener desperate"
                  send "bells wake"
                  wait 5 seconds
                  if not tired
                    show("Its hands keep your blows away, but not the bells. Ring them!", 7)
                  end
                  while not tired
                    wait 25 seconds
                    if not tired
                      send "bells wake"
                      show("The bells found their voice again", 3)
                    end
                  end
                end

                on signal "listener down"
                  tired = true
                  wait 1 second
                  show("It is only tired. Ring the bell of Hollow Lake", 8)
                end

                on signal "rope"
                  if rung
                    return
                  end
                  if not tired
                    show("Not while the Listener stands")
                    return
                  end
                  rung = true
                  send "bell rang"
                end
                """);
        Cutscene night = scene(m, "good night", 129, 0, 8, "bell rang", "good night");
        camera(night, 0, Ease.CUT, -9, 4, 8, 0, 2.4f, 0);
        camera(night, 5.6f, Ease.SMOOTH, -12, 6, 9, 0, 3, 0);
        sound(night, 0.3f, "minecraft:block.bell.use");
        sound(night, 2.6f, "minecraft:block.bell.resonate");
        sound(night, 5.2f, "minecraft:block.bell.use");
        says(night, 0.6f, 4.8f, "", "bell", "Once, as every evening for two hundred years. The Listener sighs, lies down in the dark, and sleeps.");
        says(night, 6, 4.6f, "Tobias", "", "There. Did you hear that? No? That is the best part. Nothing at all.");
        camera(night, 6, Ease.CUT, -7, 3, 7, -2, 2, 0);
        camera(night, 14.6f, Ease.SMOOTH, -13, 8, 12, 0, 2, 0);
        says(night, 11, 3.8f, "", "nautilus_shell", "They pulled the bell up the next morning, all the village on one rope. It has not missed an evening since.");
        fade(night, 13.6f, 1.4f, true);
        noise(m.place("the great bell", 129, 3, 8), "block.bell.use", "bell rang", 0, 200);
        particles(m.place("the voice", 129, 3, 8), "end_rod", "bell rang", 0, 3, 1.5f, 0.15f).burst = 80;
        advancement(m, "Good night", "Ring the bell of Hollow Lake", "bell", "challenge", "bell rang");
        goal(m, "good night", "Find the bell and let the Listener sleep");
        return m;
    }
}
