# Plugins

A plugin is a jar with Java code that adds something to Blockgine. This page goes from an empty folder to a whole game. To make levels without code, see [MAKING_GAMES.md](MAKING_GAMES.md).

Every Java example here is compiled and run by the tests of the engine, so it works as it is written.

## Before you start: contained or not

Every plugin is one of two kinds, and the window of the plugins says which one before anybody accepts it:

- **Contained**, the usual one. It only reaches what the engine gives to plugins and the harmless part of Java. It cannot open files, use the internet, start programs, use reflection or threads, nor touch the classes of Minecraft. One that never ends is stopped.
- **Not contained**: its manifest asks for `FULL_ACCESS`. It can do whatever a program can do on that computer, and one that hangs can only be stopped by closing Minecraft.

Everything on this page is done by contained plugins, so ask for `FULL_ACCESS` only when there is no other way: most people should refuse it. [What a contained plugin can use](#what-a-contained-plugin-can-use) has the list, and [What this does not protect from](#what-this-does-not-protect-from) its limits.

- Accept only plugins of people you trust, contained or not.
- Nothing of a jar runs before the person presses **Accept**. The answer is for that exact file and that kind: a jar that changes asks again.
- A plugin never arrives inside a `.mygame` file or from a server. The person has to put the jar in the folder.

## Your first plugin

We are going to make a die: an object for the scene editor that waits for a signal and then sends one of two others, at random.

You need Java 25, Gradle 9 and the jar of the mod. The mod carries the whole engine, so it is all that you compile against.

**1.** Make a folder with these files:

```
dice/
  settings.gradle
  build.gradle
  libs/blockgine-0.2.0.jar
  src/main/java/example/dice/Dice.java
  src/main/java/example/dice/DicePlugin.java
  src/main/resources/blockgine-plugin.json
```

**2.** `settings.gradle` gives the name to the jar:

```groovy
rootProject.name = 'dice'
```

**3.** `build.gradle`:

```groovy
plugins { id 'java' }

java { toolchain { languageVersion = JavaLanguageVersion.of(25) } }
tasks.withType(JavaCompile).configureEach { options.encoding = 'UTF-8' }

repositories { mavenCentral() }

// All of this is already in the game, so none of it goes in the jar.
dependencies {
    compileOnly files('libs/blockgine-0.2.0.jar')
    compileOnly 'org.joml:joml:1.10.8'
    compileOnly 'com.google.code.gson:gson:2.13.2'
}
```

**4.** `Dice.java` is a component. Its public fields are what the editor shows:

```java
package example.dice;

import dev.deritu.blockgine.logic.ServerComponent;
import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.scene.Component;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;

public final class Dice extends Component implements ServerComponent, SignalUser {
    public String on = "", heads = "", tails = "";

    // Transient fields are neither saved nor shown.
    private final transient Random random = new Random();
    private transient boolean thrown;

    @Override
    public void hear(String signal) {
        if (hears().contains(signal)) thrown = true;
    }

    @Override
    public void tick(float seconds, Consumer<String> send) {
        if (!thrown) return;
        thrown = false;
        send.accept(random.nextBoolean() ? heads : tails);
    }

    @Override
    public List<String> hears() {
        return SignalUser.names(on);
    }

    @Override
    public List<String> sends() {
        return SignalUser.names(heads, tails);
    }

    @Override
    public void rename(Map<String, String> names) {
        on = SignalUser.renamed(on, names);
        heads = SignalUser.renamed(heads, names);
        tails = SignalUser.renamed(tails, names);
    }
}
```

**5.** `DicePlugin.java` is where the plugin starts:

```java
package example.dice;

import dev.deritu.blockgine.plugin.Plugin;
import dev.deritu.blockgine.plugin.PluginContext;
import dev.deritu.blockgine.scene.ModelRenderer;

public final class DicePlugin implements Plugin {
    @Override
    public void enable(PluginContext context) {
        context.addComponent("dice", Dice.class);
        context.addItem("die", entity -> {
            Dice dice = entity.add(new Dice());
            dice.heads = "heads " + entity.id();
            dice.tails = "tails " + entity.id();
            entity.add(new ModelRenderer("crystal-depths:models/crystal.blocks"));
        });
    }
}
```

**6.** `blockgine-plugin.json` says who it is and what it asks for:

```json
{
  "id": "dice",
  "name": "Dice",
  "version": "1.0",
  "engine": "0.1.0",
  "main": "example.dice.DicePlugin",
  "permissions": ["COMPONENTS"]
}
```

**7.** Run `gradle jar`. The plugin is `build/libs/dice.jar`.

**8.** Copy it to `blockgine/plugins` inside the Minecraft folder. Make the folder if it is not there.

**9.** In Minecraft press **Blockgine**, then **Plugins**. Read what it asks for and press **Accept**. The state changes to *It is on*.

**10.** Open the **Scene editor**. The panel *Add* has a group called *Dice* with *die*. Place it, place a button, and write the signal of the button in *On* of the die. Any mover, light or message can now wait for *heads* or *tails*.

There is another complete one in [examples/plugin-spinner](../examples/plugin-spinner).

### With sources and documentation

Someone with this repository can give you the engine as a small Maven repository, which also holds the sources for your IDE:

```
gradlew :engine-core:publish -PpublishTo=<folder>
```

Then use it instead of the jar in `libs`. It brings JOML and Gson by itself:

```groovy
repositories {
    mavenCentral()
    maven { url = file('<folder>') }
}
dependencies { compileOnly 'dev.deritu.blockgine:engine-core:0.2.0' }
```

## The manifest

`blockgine-plugin.json` goes at the root of the jar and takes up to 64 KB.

| Field | |
| --- | --- |
| `id` | Required. 1 to 64 characters: small letters, digits, `_` and `-`. It names your components in the levels, so never change it |
| `name` | What people see, up to 40 characters. Without it, the `id` |
| `version` | Required, up to 20 characters. Any text |
| `engine` | Required. The oldest version of Blockgine that it works with, such as `0.1.0`. A version with another first number never matches |
| `main` | Required. The class that implements `Plugin`, with a public constructor without arguments |
| `dependencies` | The `id` of each plugin that must be on before this one. A plugin does not see the classes of another |
| `permissions` | What it asks for, from the table below. An unknown one is an error |

| Permission | Gives |
| --- | --- |
| `COMPONENTS` | `addComponent` and `addItem`: components and objects for the editor |
| `EVENTS` | `on`: hear what happens in a match |
| `IMPORTERS` | `addImporter`: more kinds of model files |
| `READ_ASSETS` | `readAsset`: read the files of Crystal Depths |
| `GAMES` | `addGame`: whole games |
| `FULL_ACCESS` | Everything that Java can do. The plugin is not contained, and the person reads it in red |

Using one that the manifest does not ask for throws `SecurityException`, and the plugin does not start.

A jar takes up to 32 MB, 96 MB unpacked and 10,000 files, and the folder up to 50 plugins. If you use a library, put its classes in your jar. A jar inside the jar is not read. A library that uses reflection, files or threads needs `FULL_ACCESS`. The classes of a contained plugin cannot be in a package of Java, of the engine, of JOML, of Gson or of Minecraft.

`enable` runs when the plugin starts and `disable`, which is optional, when it stops. The engine undoes by itself all that you registered in the context. With `FULL_ACCESS`, the threads, files and connections that you open are yours to close in `disable`.

## What a contained plugin can use

Before anything of a jar runs, the engine reads all of its code. If a class, a method, a field or even a type in a signature is not in [the list](../engine-core/src/main/resources/blockgine/contained.txt), the plugin does not start and the window says what it was and in which class:

> It uses something that a contained plugin cannot: java.lang.Thread in example.dice.Dice

| Yes | No |
| --- | --- |
| Texts, numbers, `Math`, records, enums, lambdas, `switch`, text blocks | `Class.forName`, reflection, method handles, class loaders, `ServiceLoader`, native methods |
| `java.util` collections, `Random`, `Optional`, `java.util.function`, streams, patterns | Threads, executors, timers, parallel streams, `synchronized`, `wait`, `finalize` |
| `InputStream`, `OutputStream` and `Data...` streams over bytes in memory, `StandardCharsets` | Files, the network, `URL`, buffers, serialization, `Scanner`, `Properties`, `java.time` |
| `System.nanoTime`, `currentTimeMillis`, `arraycopy` and `getLogger` with a name | `System.exit`, `getProperty`, `getenv`, `out`, `Runtime`, `ProcessBuilder` |
| JOML, without buffers nor addresses of memory | Gson, LWJGL, Minecraft, Fabric |
| The engine as this page shows it | The rest of the engine: `PluginHost`, `SceneSerializer`, `GameServer`, connections, the editor |

To keep data use `files.saves()`, with records or classes of your own. They may hold texts, numbers, enums, collections, JOML and the records that the engine gives you, such as `EntityState`. A save has up to 8 MB of letters, and a plugin up to 100 saves.

What goes to the log is cut to one line of 2000 letters and 200 lines a minute.

### Time and memory

The engine puts a counter in the loops and the methods of a contained plugin. Each call that takes more than 3 seconds of work, or 10 when it loads something (`enable`, `rules`, `view` and the importers), is stopped, and also one that asks for too much memory at once: an array of an eighth of the memory of Java, or a quarter in one call of the game. A `catch` does not hold it. The match ends, or the editor goes on, and the screen says the name of the plugin and why. From then on each call of that plugin has a twentieth of a second, until somebody turns it off and on again in the menu.

A game does not notice the counter: a match of Gem Rush takes the same with it and without it. A tight loop of numbers takes two or three times longer, and up to twelve when Java could have done several at once. The first time a jar is read takes up to half a second more.

### What this does not protect from

This is a fence and not a perfect one, so it is no reason to accept a jar of somebody you do not trust.

- It is as good as the list and as Java itself. A mistake in either may be a way out.
- A plugin can still make the game slow, or draw and play what you do not want to see or hear.
- The counter is in the code of the plugin and not in that of Java. Something made to take very long inside Java, such as the `hashCode` of lists inside lists inside lists, is not stopped.
- Memory that is kept little by little, in many calls, is only noticed when almost none is left, and Minecraft may run out of it first.
- Pictures that a plugin gives are decoded by Minecraft and the driver of the graphics card, with the mistakes that those may have.
- What a game sends reaches the others in the match, and a plugin with `READ_ASSETS` or a game sees the models and texts of the game and of your resource packs. It has nowhere else to send them.
- Several contained plugins do not see each other, but all share the time of the game.

## Components

`addComponent(name, class)` lets levels use a component. It is saved as `<plugin id>:<name>`.

- The class extends `Component` and needs a constructor without arguments. The name has 1 to 32 characters: small letters, digits, `_` and `-`.
- The editor shows the public fields of the types `float`, `int`, `boolean` and `String`. Mark as `transient` what should not be saved.
- `SignalUser` tells the editor which signals it sends and hears. Its public fields with them are then chosen from a list. Implement `rename` too, or two copies of the same piece will mix their signals.
- `ServerComponent` makes it act in the match. `tick` runs 30 times per second, and `hear` gets the name of each signal in small letters.
- `save` gives what it has to remember when the level is left half way, as a text of up to 16384 letters, and `restore` gets it back in the next match. Without them it starts again.

Only the server runs a `ServerComponent`, on its own copy of the level. Moving `entity().transform` there shows nothing to anybody. To move, light or sound something, send a signal to a *Mover*, a *Particles* or a *Sound* of the engine, which everybody sees.

Everyone in a match needs the plugins of its level, because each computer reads the level. Whoever lacks one is told so and does not enter. The dedicated server loads no plugins.

### Objects for the palette

`addItem(name, fill)` adds an object to the panel *Add*, in a group with the name of your plugin. The name takes up to 40 characters. `fill` receives the new entity and gives it its components: those of the engine and those that you added **before**.

The editor does not see the files in `assets` of your jar; only your games do. Use a model of the game, such as `crystal-depths:models/wall.blocks`, or any block of Minecraft: `minecraft:block/oak_log.blocks`.

## Events

`on(class, listener)` hears three classes, and no others:

| Class | When |
| --- | --- |
| `MatchStarted(level, joined)` | The level is on screen. `level` is empty in the main dungeon and in a match of another computer |
| `GameEvent(name, entity, x, y, z, amount)` | Something happened in it |
| `MatchEnded(won)` | The match is over |

The names of `GameEvent` in Crystal Depths include `hit`, `hurt`, `death` (an enemy), `fallen` (a player), `respawn`, `dodge`, `spin`, `smash`, `door`, `chest`, `coin`, `potion`, `drink`, `taken`, `upgrade`, `summon`, `crystal`, `victory` and `defeat`.

```java
package example.tally;

import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.plugin.MatchEnded;
import dev.deritu.blockgine.plugin.MatchStarted;
import dev.deritu.blockgine.plugin.Plugin;
import dev.deritu.blockgine.plugin.PluginContext;

/** Writes in the log how many enemies fell. Its manifest asks for EVENTS. */
public final class TallyPlugin implements Plugin {
    private int defeated;

    @Override
    public void enable(PluginContext context) {
        context.on(MatchStarted.class, match -> defeated = 0);
        context.on(GameEvent.class, event -> {
            if (event.name().equals("death")) defeated++;
        });
        context.on(MatchEnded.class, match -> System.getLogger("Tally").log(System.Logger.Level.INFO, defeated + " enemies defeated"));
    }
}
```

They arrive on the thread that draws, so a slow listener makes the picture stutter.

## Model files

`addImporter` reads another kind of file into a `ModelData`: nodes, materials and triangles. Metres, Y up. Files of that kind in the folder `models` of a game then show up under *My models*.

This one reads the ground as rows of heights, one number per metre:

```java
package example.heights;

import dev.deritu.blockgine.asset.AssetException;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.asset.ModelImporter;
import dev.deritu.blockgine.plugin.Plugin;
import dev.deritu.blockgine.plugin.PluginContext;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Its manifest asks for IMPORTERS. */
public final class HeightsPlugin implements Plugin, ModelImporter {
    @Override
    public void enable(PluginContext context) {
        context.addImporter(this);
    }

    @Override
    public List<String> extensions() {
        return List.of("heights");
    }

    @Override
    public ModelData load(String name, byte[] file, Siblings siblings) {
        List<String[]> rows = new String(file, StandardCharsets.UTF_8).strip().lines().map(line -> line.strip().split("\\s+")).toList();
        int depth = rows.size(), width = rows.getFirst().length;
        if (width < 2 || depth < 2 || width * depth > 10_000) throw new AssetException(name + ": it needs from 2x2 to 10,000 heights");
        float[] positions = new float[width * depth * 3], normals = new float[width * depth * 3], uvs = new float[width * depth * 2];
        int[] indices = new int[(width - 1) * (depth - 1) * 6];
        for (int z = 0; z < depth; z++) for (int x = 0; x < width; x++) {
            int at = (z * width + x) * 3;
            positions[at] = x;
            positions[at + 1] = Float.parseFloat(rows.get(z)[x]);
            positions[at + 2] = z;
            normals[at + 1] = 1;
        }
        int next = 0;
        for (int z = 0; z + 1 < depth; z++) for (int x = 0; x + 1 < width; x++) {
            int a = z * width + x, b = a + 1, c = a + width, d = c + 1;
            for (int index : new int[] {a, c, b, b, c, d}) indices[next++] = index;
        }
        ModelData model = new ModelData(name);
        model.nodes.add(new ModelData.Node("ground", -1, new Vector3f(), new Quaternionf(), new Vector3f(1)));
        model.materials.add(new ModelData.Material("ground", 0.4f, 0.55f, 0.3f, 1, -1, 0, false));
        model.primitives.add(new ModelData.Primitive(0, -1, 0, positions, normals, uvs, indices, null, null));
        return model;
    }
}
```

- The front of a triangle is the side from which its corners go counterclockwise.
- `siblings.read("texture.png")` gives a file next to the model. A `Texture` is a PNG or JPEG as it is in the file.
- The engine checks the result, so a wrong index is an error and not a crash.
- The formats of the engine (`blocks`, `glb`, `gltf`, `obj`, `bbmodel`) and those of another plugin cannot be replaced.
- A game with such a model cannot be shared as `.mygame`. Convert it to `glb` for that.

## Whole games

`addGame(name, title, game)` adds a game of your own to the menu, with none of the rules of Crystal Depths. The title takes up to 40 characters. People find it in **Plugin games**, a button of the menu that is there while a plugin brings a game, to play alone, open it to others or join. The engine gives the window, the clock, the network and the pause. You write two halves:

- **`NetGame`, the rules.** Only the computer that hosts runs them. They decide everything.
- **`GameView`, the picture.** Each player has one. It reads the keys, draws, and changes nothing. `view(...)` runs in another thread behind a loading screen, so read all the models there. A change of resource packs asks for a new one while the match goes on.

They may be on different computers, so never share an object between them. All that the view knows is what the network brings: `EntityState`s, `GameEvent`s and `stats`.

Here is a small one for up to 8 players: run to the light before the others. First the plugin, with the step that both halves share:

```java
package example.chase;

import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.game.GameView;
import dev.deritu.blockgine.game.PluginGame;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.NetGame;
import dev.deritu.blockgine.plugin.Plugin;
import dev.deritu.blockgine.plugin.PluginContext;
import org.joml.Vector3f;

/** Its manifest asks for GAMES. */
public final class ChasePlugin implements Plugin, PluginGame {
    static final float EDGE = 8, SPEED = 6;

    @Override
    public void enable(PluginContext context) {
        context.addGame("chase", "Light chase", this);
    }

    @Override
    public NetGame rules(Files files) {
        return new ChaseRules();
    }

    @Override
    public GameView view(Files files, AudioOutput audio) {
        return new ChaseView(audio);
    }

    /** The rules and the prediction move a player with the same code, or the picture would jump. */
    static void step(Vector3f place, InputCommand command, float seconds) {
        place.x = Math.clamp(place.x + command.moveX() * SPEED * seconds, -EDGE, EDGE);
        place.z = Math.clamp(place.z + command.moveZ() * SPEED * seconds, -EDGE, EDGE);
    }
}
```

The rules:

```java
package example.chase;

import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.net.NetGame;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import org.joml.Vector3f;

final class ChaseRules implements NetGame {
    /** The numbers from 1 to 499 are for players. */
    static final int LIGHT = 500;

    private static final class Runner {
        final Vector3f place = new Vector3f();
        int points;
    }

    private final Map<Integer, Runner> runners = new TreeMap<>();
    private final Vector3f light = new Vector3f(5, 0, 0);
    private final List<GameEvent> events = new ArrayList<>();
    private final Random random = new Random();

    @Override
    public int maxPlayers() {
        return 8;
    }

    @Override
    public void join(int player, String name) {
        runners.put(player, new Runner());
    }

    @Override
    public void leave(int player) {
        runners.remove(player);
    }

    @Override
    public void input(int player, InputCommand command, float seconds) {
        ChasePlugin.step(runners.get(player).place, command, seconds);
    }

    @Override
    public void tick(float seconds) {
        runners.forEach((player, runner) -> {
            if (runner.place.distance(light) > 1) return;
            runner.points++;
            events.add(new GameEvent("caught", player, light.x, light.y, light.z, runner.points));
            light.set((random.nextFloat() * 2 - 1) * ChasePlugin.EDGE, 0, (random.nextFloat() * 2 - 1) * ChasePlugin.EDGE);
        });
    }

    @Override
    public List<EntityState> entities() {
        List<EntityState> all = new ArrayList<>();
        runners.forEach((player, runner) -> all.add(state(player, "runner", runner.place)));
        all.add(state(LIGHT, "light", light));
        return all;
    }

    private static EntityState state(int id, String type, Vector3f at) {
        return new EntityState(id, type, at.x, at.y, at.z, 0, 0, "", 0, 1);
    }

    @Override
    public Map<String, Float> stats(int player) {
        return Map.of("points", (float) runners.get(player).points);
    }

    @Override
    public List<GameEvent> drainEvents() {
        List<GameEvent> all = List.copyOf(events);
        events.clear();
        return all;
    }
}
```

And the view:

```java
package example.chase;

import dev.deritu.blockgine.audio.AudioOutput;
import dev.deritu.blockgine.game.GameView;
import dev.deritu.blockgine.input.InputMap;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.InputCommand;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.LightRig;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.List;
import org.joml.Vector3f;

final class ChaseView implements GameView {
    private final AudioOutput audio;
    private final Camera camera = new Camera();
    private final LightRig lights = new LightRig();
    private final RenderQueue floor = new RenderQueue(), moving = new RenderQueue();
    private final List<RenderQueue> still = List.of(floor);
    private float time;

    ChaseView(AudioOutput audio) {
        this.audio = audio;
        floor.ring(0, 0, 0, 0, ChasePlugin.EDGE * 1.5f, 0xFF404860, 0);
    }

    @Override
    public void bind(InputMap input) {
        input.bind("game", "left", "key.a", "key.left").bind("game", "right", "key.d", "key.right")
                .bind("game", "up", "key.w", "key.up").bind("game", "down", "key.s", "key.down");
    }

    @Override
    public void input(InputMap input, GameClient client, float pointerX, float pointerY, float width, float height) {
        client.input(input.axis("left", "right"), input.axis("up", "down"), 0, 0);
    }

    @Override
    public void update(GameClient client, float seconds) {
        time += seconds;
        moving.clear();
        lights.points.clear();
        for (EntityState entity : client.entities().values()) {
            if (entity.type().equals("light")) {
                moving.spark(entity.x(), 0.8f + 0.2f * (float) Math.sin(time * 3), entity.z(), 0.3f, 0xFFFFE080, 1);
                lights.points.add(new LightRig.Point(entity.x(), 1.5f, entity.z(), 8, 1, 0.8f, 0.4f));
            } else {
                boolean own = entity.id() == client.player();
                moving.ring(entity.x(), 0.05f, entity.z(), 0, 0.5f, own ? 0xFF60D0FF : 0xFFE07060, 0.5f);
                if (own) camera.follow(entity.x(), 0, entity.z(), 6, seconds);
            }
        }
    }

    @Override
    public void event(GameEvent event) {
        if (event.name().equals("caught")) audio.play("coin", 1, 1, 0);
    }

    @Override
    public void drawInterface(UiPainter painter, GameClient client, float width, float height) {
        painter.text("Points " + Math.round(client.stats().getOrDefault("points", 0f)), 0, 20, width, 40, 32, 0xFFFFFFFF, true, 1, 1);
    }

    @Override
    public GameClient.Predictor predictor() {
        Vector3f place = new Vector3f();
        return new GameClient.Predictor() {
            @Override
            public void reset(EntityState state) {
                place.set(state.x(), state.y(), state.z());
            }

            @Override
            public void apply(InputCommand command, float seconds) {
                ChasePlugin.step(place, command, seconds);
            }

            @Override
            public EntityState state(EntityState base) {
                return new EntityState(base.id(), base.type(), place.x, place.y, place.z, base.yaw(), base.verticalSpeed(), base.animation(), base.animationStart(), base.health());
            }
        };
    }

    @Override
    public Camera camera() {
        return camera;
    }

    @Override
    public LightRig lights() {
        return lights;
    }

    @Override
    public float time() {
        return time;
    }

    @Override
    public List<RenderQueue> still() {
        return still;
    }

    @Override
    public RenderQueue draw() {
        return moving;
    }
}
```

To draw windows, buttons, fields and bars like those of Minecraft, with the resource packs of the player, use `Skin`, and `GuiColors` for the colours. `painter.image` also takes the names of `look` in [the look of your game](SCREENS.md), such as `item:gold_nugget`.

A larger one, with models, saves and collisions, all of it made of Minecraft, is in [examples/plugin-gem-rush](../examples/plugin-gem-rush).

### Blocks, mobs, particles and sounds of Minecraft

They come from the Minecraft of each player, with its resource packs, so your jar only has their names.

- **Blocks and items.** `new BakedMesh(files.assets().model(ResourceId.parse("minecraft:block/hay_block.blocks")))` is one block, and a [`.blocks` file](MAKING_GAMES.md#models-made-of-blocks) in your `assets` makes a model of many, or of items. Draw it with `RenderQueue.add`: in `still` what never moves, in `draw` the rest. For a model of thousands of triangles, `new BakedMesh(model).simplify()` makes its coarser versions too. It may take a second, so do it where you load and not in a frame.
- **Mobs.** `minecraft:mob/sheep_orange.mob`, or a `.mob` file of yours with another `size` or something that it `holds`. All of them look towards +Z and have the clips `idle`, `sleep`, `spawn`, `run`, `attack`, `shoot`, `slam`, `hit` and `death`. A `ModelInstance` for each one on screen plays them with its `animator`.
- **Particles.** `files.particles()` gives a `Particles` with their pictures. It reads many files, so ask once, in the constructor of the view. `new Particles.Kind("crit", from, to, glow)` is one of `ParticleSheet.NAMES`, with a colour between two that tints it, `burst` throws some, and `crumbs` throws pieces of a model. Draw them with `particles.draw(queue, camera, time)`.
- **Sounds.** `audio.play` takes the names of the events of Minecraft, such as `minecraft:entity.sheep.hurt`.
- **Light.** From 1.2 on, a surface shows its picture as it is. The sun and the sky of the `LightRig` add up to that by day.

### What the engine calls

Everything runs on the thread that draws the picture. There are 30 ticks per second.

- In each tick the view gets `input`, and the rules then get `input` for each command that arrived, and `tick`.
- For each picture the view gets `update`, then its `camera`, `lights`, `still` and `draw`, and then `drawInterface`.
- Call `client.input` once in each `input` of the view. The match goes on while the pause is open: the engine then sends a player who stands still.
- `still` is what rarely changes. Return the same list while nothing does, and a new list when it changes.
- `drawInterface` uses pixels of the screen and colours `0xAARRGGBB`. An image of the plugin is called `<plugin id>:<path>`.

### Keys and gamepads

Bind the actions in the context `"game"`, each one with the keys that it has at first: `key.a` to `key.z`, `key.0` to `key.9`, `key.up`, `key.down`, `key.left`, `key.right`, `key.space`, `key.shift`, `mouse.left`, `mouse.right`, `mouse.middle` and `mouse.4` onwards. The other keys are called as in Minecraft, such as `key.left.control` or `key.f5`. Escape always opens the pause of the engine.

- **The player may choose others**, in *Options*, *Controls*. That window shows the actions of your game without any work from you, and what was chosen is kept on that computer for your game. So ask for actions with `down`, `pressed` and `axis`, never for keys.
- **A gamepad works too**, with the same actions. Whatever moves with W, A, S and D or the arrows goes with the left stick, and `axis` then gives anything from -1 to 1: use it as it comes. The space bar is `pad.a`, `key.e` is `pad.x`, the buttons of the mouse are the triggers, and the other actions get the buttons that are free. To say them yourself, put them in `bind` with the keys: `pad.a`, `pad.b`, `pad.x`, `pad.y`, `pad.lb`, `pad.rb`, `pad.lt`, `pad.rt`, `pad.l3`, `pad.r3`, `pad.back`, `pad.up`, `pad.down`, `pad.left`, `pad.right`, `pad.p1` to `pad.p4` behind, and `stick.left`, `stick.right`, `stick.up` and `stick.down`. `pad.none` is for an action that should not have any. `pad.start` is the pause.
- **The right stick aims**: it puts the pointer that `input` gets around the character of the player.
- `input.title("dash", "Dash and push")` is how the window calls an action, and `input.group("To fight", "dash", "hit")` puts some under a title. Without them the window shows the name of the action.
- **Never write a key in a text.** `input.label("dash")` is what the player has to press now, on their keyboard or on the gamepad if that is what they used last. Ask for it each time that you draw. `input.pad()` says which one it is.
- In a match with others the engine has two actions more: the chat, with Enter, `key.t` or `pad.up`, and the list of the players, with `key.g`. A game that binds one of these keeps it for itself. While somebody writes, their character stands still.

### Files and saves

- `files.assets()` reads what is in the folder `assets` of your jar: `assets/models/arena.blocks` is `<plugin id>:models/arena.blocks`. The files of Crystal Depths can be read too, as `crystal-depths:models/wall.blocks`.
- `files.saves()` keeps objects as JSON on this computer, in a folder of your plugin. A name has 1 to 40 characters: small letters, digits, `_` and `-`. In the middle of a match use `saveLater`, which does not wait for the disk, with an object that does not change any more.
- `rules` and `view` are called again for each match. Keep nothing in static fields.

### The rules of the network

- **The server decides.** A view only sends one direction of up to length 1, one angle and 32 bits for buttons. Never trust more than that.
- **Ids.** The entity of a player has the number of the player, from 1 to 499. Number everything else from 500, and never give the same number to two things. There can be up to 4096 entities. No text may be null.
- **`stats`** goes only to its player. A number `won` above 0 tells the other plugins, with `MatchEnded`, that this player has won. What everybody should see goes in the entities.
- **`GameEvent`** is for effects and sounds. State goes in the entities, because whoever joins later never gets the old events.
- **Delay.** The view shows the others 0.1 seconds late, so that they move smoothly. A `predictor` moves the own character at once: it starts from each answer of the server and repeats the commands that the server had not seen. Use the same code for both, as `step` does. Without a predictor the character waits for the server.
- **Versions.** Everyone needs the plugin with the same `version`; the others are turned away with *Different version*. Change it whenever the rules or what they send change.
- **Players.** The engine never lets more than 32 in, whatever `maxPlayers` says. A place is kept for 60 seconds for someone who lost the connection, and `leave` comes after that.
- **Who is away.** `away(player, true)` says that nobody is at the controls of a character, because the connection broke or nothing has arrived for a second and a half, and `away(player, false)` that they are back. It would be unfair to hurt the character meanwhile. The guest tries to come back by itself.
- **What the engine gives.** The chat, the list of players with their ping, muting, and removing for the host. The list shows the `health` of the entity of each player. Marks, names over the heads and arrows are not there: a view that wants names finds them in `client.members()`.
- **Who is who.** Rules that give something back to a player who returns in another match have to implement `join(int player, String name, String key)` too, and remember the `key`, not the name. It is a text that the engine has checked, always the same for that player and empty for whoever opened the match. Nobody can have the key of another, while anybody can choose a name.
- **Names.** There are never two players with the same name in a match.
- What travels is encrypted, and only those with the invitation of the host get in: see [CO-OP.md](CO-OP.md). That does not make a guest honest: check all that arrives, as always.

## When something fails

| What | What happens |
| --- | --- |
| The jar or its manifest is wrong, or needs another version of Blockgine | *It does not work*, with the reason. Nothing of it runs |
| Two jars with the same `id` | Neither of them starts |
| `enable` throws | The plugin does not start, and what it had registered is removed |
| A listener of `on` throws | It is written in the log and not called again |
| A component throws in `tick` or `hear` | It is written in the log and stays still until the next match |
| An importer throws | That model cannot be read. The rest goes on |
| The rules or the view of a game throw | The match ends with *The match had an error and was closed*. Minecraft goes on |
| The plugin of a level is off | The level does not open, and says which component is missing |
| The jar uses something that a contained plugin cannot | *It does not work*, with what it was. Nothing of it runs |
| Something never ends or asks for too much memory, in a contained plugin | It is stopped, and the screen says so with its name. Turn it off and on to try again |
| The same with `FULL_ACCESS` | Minecraft stops responding. Close it and take the jar out of `blockgine/plugins` |

The reasons are in `logs/latest.log` of the Minecraft folder. Plugins start and stop only in the menu, never during a match.
