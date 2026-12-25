package dev.deritu.crystaldepths;

import dev.deritu.crystaldepths.DungeonPlan.Room;
import dev.deritu.crystaldepths.DungeonPlan.Use;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Talker.Answer;
import dev.deritu.blockgine.logic.Talker.Deed;
import dev.deritu.blockgine.logic.Talker.Line;
import dev.deritu.blockgine.logic.Talker.When;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.minecraft.MobFiles;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.PointLight;
import dev.deritu.blockgine.scene.Scene;
import java.util.List;
import java.util.Random;

/**
 * Who else is down there: one or two people in the quiet rooms of a depth, each with a task for that depth that nobody has to do. What they
 * give is less than what one enemy or two leave, so that the depths are as hard with them as without them.
 */
final class Travellers {
    /** Enemies that a miner asks for, and the least that have to be left for it. */
    private static final int MOST = 8, LEAST = 4;
    /** How often there is a second one, in a depth with a market. */
    private static final float SECOND = 0.5f;

    private final Scene scene;
    private final DungeonPlan plan;
    private final byte[] edges;
    private final Random random;
    private final int depth;
    private final Tasks tasks = new Tasks();

    private Travellers(Scene scene, DungeonPlan plan, byte[] edges, Random random, int depth) {
        this.scene = scene;
        this.plan = plan;
        this.edges = edges;
        this.random = random;
        this.depth = depth;
    }

    static void add(Scene scene, DungeonPlan plan, byte[] edges, Random random, int depth) {
        new Travellers(scene, plan, edges, random, depth).add();
    }

    private void add() {
        Room market = room(Use.MARKET), rest = room(Use.REST);
        int left = market == null ? 0 : (int) scene.all(Foe.class).stream().filter(foe -> room(foe.entity()) > market.index).count();
        boolean both = random.nextFloat() < SECOND;
        if (market != null) {
            if (left >= LEAST && random.nextBoolean()) miner(market, Math.min(MOST, left * 2 / 3));
            else mapmaker(market);
        }
        if (rest != null && (market == null || both)) hungry(rest);
        if (!tasks.tasks.isEmpty()) scene.create("Tasks").add(tasks);
    }

    private Room room(Use use) {
        for (Room room : plan.rooms) if (room.use == use) return room;
        return null;
    }

    private int room(Entity entity) {
        int x = (int) Math.floor(entity.transform.position.x + DungeonPlan.SIZE / 2f), z = (int) Math.floor(entity.transform.position.z + DungeonPlan.SIZE / 2f);
        for (Room room : plan.rooms) if (x >= room.inside.x0() && x <= room.inside.x1() && z >= room.inside.z0() && z <= room.inside.z1()) return room.index;
        return -1;
    }

    /** The name of a task has its depth, so that the one of another depth is another task. */
    private Tasks.Task task(String name, String title, String text, int coins, String item, int count, Tasks.Step... steps) {
        Tasks.Task task = new Tasks.Task(name + " " + depth, title, steps);
        task.text = text;
        task.coins = coins;
        task.item = item;
        task.count = count;
        tasks.tasks.add(task);
        return task;
    }

    /** Against a wall, where nobody has to pass. Null when there is no room. */
    private Talker person(Room room, String name, String profession) {
        int[] spot = null;
        for (int attempt = 0; attempt < 200 && spot == null; attempt++) {
            int x = room.inside.x0() + random.nextInt(room.inside.x1() - room.inside.x0() + 1), z = room.inside.z0() + random.nextInt(room.inside.z1() - room.inside.z0() + 1);
            int edge = edges[z * DungeonPlan.SIZE + x];
            if ((attempt < 100 ? edge == 2 : edge >= 2) && free(room, x, z)) spot = new int[] {x, z};
        }
        if (spot == null) return null;
        Entity entity = scene.create(name);
        entity.transform.position.set(spot[0] + 0.5f - DungeonPlan.SIZE / 2f, room.y, spot[1] + 0.5f - DungeonPlan.SIZE / 2f);
        entity.transform.scale.set(MobFoes.SIZE);
        entity.transform.yaw((float) Math.atan2(room.inside.midX() - spot[0] - 0.5f, room.inside.midZ() - spot[1] - 0.5f));
        entity.add(new ModelRenderer()).model = MobFiles.model("villager_" + profession);
        entity.add(new BoxCollider(0.8f, 2, 0.8f));
        return entity.add(new Talker());
    }

    /** Whether nothing else is next to it. */
    private boolean free(Room room, int x, int z) {
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) if (!plan.floor(x + dx, z + dz, room)) return false;
        float px = x + 0.5f - DungeonPlan.SIZE / 2f, pz = z + 0.5f - DungeonPlan.SIZE / 2f;
        for (Entity entity : scene.entities()) {
            if (entity.get(Area.class) != null || entity.get(PointLight.class) != null) continue;
            var at = entity.transform.position;
            if (Math.abs(at.y - room.y) < 2 && Math.hypot(at.x - px, at.z - pz) < 2.2f) return false;
        }
        return true;
    }

    private static Line line(Talker who, int id, String text, When.Kind when, String task, Answer... answers) {
        Line line = new Line(id, text);
        if (when != null) {
            line.begins = true;
            line.when.add(new When(when, task, 1));
        }
        line.answers.addAll(List.of(answers));
        who.lines.add(line);
        return line;
    }

    private void miner(Room room, int count) {
        Talker who = person(room, "Wounded miner", "mason");
        if (who == null) return;
        String task = task("revenge", "Safe ways", "The miner cannot go home while the rooms ahead are full of enemies.", 10, "torch", 4, new Tasks.Step(Tasks.Kind.DEFEAT, "Defeat enemies", "", count)).name;
        line(who, 1, "They came out of the dark, and now I can hardly walk. If somebody made the next rooms safer, I could go home.", When.Kind.TASK_NEW, task, new Answer("I will do it", 2), new Answer("What did you see there?", 3), new Answer("Not now", 0));
        line(who, 2, "Thank you! I will wait here. It is the only quiet room that I know.", null, "").does.add(new Deed(Deed.Kind.START, task, 1));
        line(who, 3, "More of them than I could count. Step aside when they raise their arms, and never stay between two of them.", null, "", new Answer("I will do it", 2), new Answer("Not now", 0));
        line(who, 4, "Take care out there. I still hear them.", When.Kind.TASK_ON, task);
        line(who, 5, "It is so quiet now! I will be home for supper, thanks to you.", When.Kind.TASK_DONE, task);
    }

    /** They ask for a look at a room that is not on the way, or at the one of the captain. */
    private void mapmaker(Room room) {
        Room far = null;
        for (Room each : plan.rooms) if (each.index > room.index && (each.use == Use.SIDE || each.use == Use.CAPTAIN) && (far == null || each.use == Use.SIDE && far.use != Use.SIDE)) far = each;
        if (far == null) far = room(Use.REST);
        if (far == null) return;
        Talker who = person(room, "Mapmaker", "cartographer");
        if (who == null) return;
        String task = task("map", "A white spot on the map", "The mapmaker has drawn everything but one room.", 10, "bread", 1,
                new Tasks.Step(Tasks.Kind.REACH, far.use == Use.SIDE ? "Find the room that is off the way" : far.use == Use.CAPTAIN ? "Find the room of the golden chest" : "Find the room of the shrines", "Room " + far.index, 1)).name;
        line(who, 1, "Every map of this depth has the same white spot. I would go there myself, if my legs were as fast as yours.", When.Kind.TASK_NEW, task, new Answer("I will have a look", 2), new Answer("Not now", 0));
        line(who, 2, "Wonderful! You only have to set foot in it. I will hear about it, the walls down here talk.", null, "").does.add(new Deed(Deed.Kind.START, task, 1));
        line(who, 3, "The white spot is still there. No hurry, it does not go away.", When.Kind.TASK_ON, task);
        line(who, 4, "At last, a map without a hole in it! Yours is the first name on it.", When.Kind.TASK_DONE, task);
    }

    private void hungry(Room room) {
        Talker who = person(room, "Lost traveller", "nitwit");
        if (who == null) return;
        Tasks.Step bring = new Tasks.Step(Tasks.Kind.BRING, "Give some bread to the lost traveller", "bread", 1);
        bring.who = who.entity().name;
        String task = task("bread", "Something to eat", "Somebody next to the shrines has not eaten for days.", 12, "", 1, bring).name;
        line(who, 1, "I have been looking for the way out for days. Would you have a bit of bread for me?", When.Kind.TASK_NEW, task, new Answer("I will see what I have", 2), new Answer("Not now", 0));
        line(who, 2, "I will be here. I am too hungry to go anywhere.", null, "").does.add(new Deed(Deed.Kind.START, task, 1));
        Line waits = line(who, 3, "I can already smell it. Or is it the moss?", When.Kind.TASK_ON, task);
        waits.answers.add(new Answer("Not yet", 0));
        line(who, 4, "I had forgotten how good it tastes. Beware of what waits behind that door: it is much larger than you.", When.Kind.TASK_DONE, task);
    }
}
