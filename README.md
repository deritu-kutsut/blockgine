# Blockgine

A small game engine that runs inside the Minecraft client, with **Crystal Depths**, a dungeon game for one or more players, as its demo. Working prototype, version 0.2.0.

> NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.

![Two teams fighting for the flags](docs/images/teams.png)

- **An editor inside the game.** Levels with blocks, rooms, signals, scenes and scripts, and enemies, items, abilities, rules and screens of your own, without Java. Press *Play* and it is played.
- **Alone or with others.** Encrypted co-op by invitation, and matches of two to four teams.
- **One file to share.** A game is a `.mygame` file that somebody else opens in their Minecraft.
- **Vulkan, OpenGL and ray tracing**, with the resource packs that each player uses.
- **Plugins in Java** for what the editor does not have, kept away from the files and the network of the player.

| | |
| --- | --- |
| ![The scene editor](docs/images/editor.png) | ![A gate that waits for a button, in the editor](docs/images/rules.png) |
| ![Crystal Depths](docs/images/depths.png) | ![Enemies that swim, jump and climb](docs/images/moves.png) |

It is an early version, made by one person and tried on few computers: expect faults, and keep copies of what you make. [Known limits](#known-limits) says what it does not do. Help is welcome: [how to](CONTRIBUTING.md).

The engine does not use the Minecraft world. It loads models, scenes and interfaces, builds levels with the blocks, mobs and items of the Minecraft that is running, runs its own physics, animation and network, and draws with its own shaders through Minecraft's graphics device, on Vulkan and OpenGL.

## Play

| Needs | |
| --- | --- |
| Minecraft Java Edition | 26.4 or any 26.4.x. Tried with 26.4.1 |
| [Fabric Loader](https://fabricmc.net/use/installer/) | 0.20.0 or later. Tried with 0.20.1 |
| [Fabric API](https://modrinth.com/mod/fabric-api) | The one for your Minecraft. Tried with 0.170.1+26.4.1 |
| Java | 25. The launcher of Minecraft brings it |

It goes in the client only, never in a Minecraft server. Vulkan and OpenGL both work. On a laptop with two graphics cards, Windows may give OpenGL the slow one: choose Vulkan in the video settings of Minecraft, or give Java the fast card in the graphics settings of Windows.

1. Install Fabric Loader for Minecraft 26.4.1.
2. Download `blockgine-0.2.0.jar` from [Releases](../../releases), and put it and the jar of Fabric API in the folder `mods` of Minecraft.
3. Start Minecraft with the Fabric profile and press **Blockgine** in the top right corner of the title screen.

Your games, saves and plugins are in the folder `blockgine` next to `mods`. To uninstall it, take out the jar, and that folder too if you do not want to keep them.

To build the jar yourself you need a Java 25 JDK installed:

- `gradlew :platform-fabric:jar` leaves it in `platform-fabric/build/libs`.
- `gradlew :platform-fabric:runClient` starts the game from here, without installing anything.

New here? [Making a game without code](docs/MAKING_GAMES.md) goes from the menu to a finished level, [Scripts](docs/SCRIPTING.md) gives it rules of its own, [scenes](docs/MAKING_GAMES.md#scenes) with their own camera tell its story, and [Plugins](docs/PLUGINS.md) is for those who write Java. [Trying Blockgine](docs/TRIAL.md) is for those who test it. What changed is in [CHANGELOG.md](CHANGELOG.md).

| Key | Action |
| --- | --- |
| WASD or arrows | Move |
| Mouse, left click | Aim, use what is in the hand |
| 1 to 9 or the wheel | Choose what is in the hand |
| I or Tab | Open the bag. The match goes on, and the hero stands still |
| Right click or Q, V | The two abilities of your hero (they use mana) |
| U | Choose an improvement, when a level is gained |
| Space or Shift | Dodge: nothing can hurt you while it lasts |
| B | Dive, in the water |
| F / E | Drink a potion / open, talk, or buy at a shrine |
| J | The tasks that somebody gave you |
| Z / X, C | Turn the camera, change its distance |
| M | Show or hide the map, in a level of any shape |
| T or Enter | Chat, in co-op |
| G | Hold it to see who plays, with their ping |
| R or the middle button | Mark a place or an enemy for your companions |
| E, held | Raise a companion who has fallen |
| L | Advancements |
| Esc | Pause. Alone the dungeon waits; in co-op it goes on |

These are the first keys: *Controls*, in the options, changes each one. A gamepad works in the match and in every window, and the texts name its buttons; the scene editor needs a mouse. *Accessibility* has high contrast, colours that do not depend on red and green, larger texts, less shake and flashes, and keys that stay on.

Leaving saves the level as it is, and so does every 10 seconds of play: *Continue* goes on from there, also after a crash and also in co-op, where players come back by the key of their computer.

**The bag** has 36 slots, those of the armor and the offhand. Click an item to take it and click again to put it; Shift and click, or a double click, wears it or brings it to the hand. `Q` drops one and `X` sells the whole slot, also with the buttons. **Collection**, there and in the main menu, shows the 1685 items of Minecraft, with a search and which ones you already found. A new item is announced on the left. The collection is kept on your computer: a new game does not empty it, and what you find in the matches of others counts too.

Every third blow in a row hits harder. Barrels break and drop coins or a potion. The three shrines of the fourth room sell upgrades that you keep, and the third room hides something. Below half its health the golem gets faster and its slam throws a ring of bolts. After winning, *Next depth* starts again with your coins and upgrades against stronger enemies; the game keeps your best time.

**Villagers and enchantments:** below the first dungeon, many have a quiet room with a villager, who buys and sells for coins, and an enchanting table, which also takes lapis lazuli. Press `E` in front of them. Effects such as poison or speed show their time next to the map.

**Advancements and statistics** are in the main menu and in the pause, and are kept on your computer.

**Difficulty:** easy, normal or hard, chosen when a match begins or in the pause. Each one has its own records. After several falls in the same place the game offers to lower it.

**Co-op:** upgrades are shared by the match. One player chooses *Host co-op*, presses Escape and *Copy invitation*; the others paste it in **Co-op** of the menu and press *Join*. For a server without Minecraft: `gradlew :demo-crystal-depths:runServer`; what players paste is in `invitation.txt` of its save folder. It listens on 127.0.0.1 unless another address is given. TCP port 25580. See [playing in co-op](docs/CO-OP.md).

## Scene editor

**My games** in the main menu keeps several games, each one with its own levels, models, pieces and saves. *Create a game* starts with an empty level of three rooms; the first game starts with the dungeon. *Scene editor* opens the game on screen in that list, or the last one used from the main menu.

The first time, the editor offers its *First steps*: a small level made step by step, in a game of its own. Rest the pointer on a value or press `F1` to read what it is for. To learn from a whole game, *Adventure* in the main menu plays *The Drowned Bell*, four levels with two bosses of their own that come with the engine, and *Edit a copy* opens them in the editor. A game may also carry [its own translations](docs/TRANSLATING.md).

- A level does not have to be a dungeon: its *goal* may be to survive, to beat waves, to collect, a race or something to defend, seen from above, from behind or from the side, with or without a jump. In *Levels*, three small examples are ready to start from. See [other kinds of goal](docs/MAKING_GAMES.md#other-kinds-of-goal).
- A *sky* gives a level an hour, fixed or passing, and rain, snow or a storm, with clouds and wind. Signals and scripts can change it.
- *Share* writes `blockgine/shared/<name>.mygame`, one file with the whole game, and replaces the one from before. Save games are not in it, and neither are files that the engine cannot use.
- *Own look* opens the title and the HUD of the game to change them with the mouse, as the players will see them in windows of several sizes, with warnings of what would not work. The files are Lienzo UI designs in the folder `ui`, and that program can open them too. Pause and settings always belong to the engine. See [docs/SCREENS.md](docs/SCREENS.md).
- *Abilities of the game* puts together what the heroes can do from a shape and up to six effects, and shows it at work. See [abilities of your own](docs/MAKING_GAMES.md#abilities-of-your-own).
- *Rules of the game* says how much a hero stands, how it moves and what there is: energy, bag, coins, potions, fights or lives. What a game does not have is nowhere in it. See [rules of the game](docs/MAKING_GAMES.md#rules-of-the-game).
- To install a game, drop its `.mygame` file on the window while the menu is open. It only holds levels, pieces, models and its screens with their pictures, never programs. Every file is checked, and a damaged or odd one is refused whole. It needs Blockgine and plays by the rules that its author chose.
- *Delete* moves the game to `blockgine/deleted`. To take it back, move its folder to `blockgine/games`.

The files of the first game are in `blockgine/project` and those of the others in `blockgine/games/<name>`. Where this page says `project`, use the folder of your game.

Press **Scene editor** in the menu. It opens the main level with a free camera; everything can be changed and undone.

- Click an object to select it. Drag the coloured handles to move it along one axis, or the square in the middle to move it over the floor.
- **Shift** selects several: click objects one by one, in the scene or in the list, or drag a rectangle over them. They move, turn, copy and go away together. *Group* (Ctrl+G) hangs them from a new object in the middle. The rectangle leaves out the floor.
- **Ctrl+C** and **Ctrl+V** copy what is selected and place it again, in this level or in another. *Save as piece* keeps it under *My pieces* for every level, as a file in `blockgine/project/pieces`: change its name or delete it there. Signals that only talk inside the copy get their own name, so two copies of a button with its gate do not open each other. *Duplicate* (Ctrl+D) keeps the names: the copy of a gate opens with the same button.
- *Make blueprint* turns what is selected into one thing with a name, under *My blueprints*. Unlike a piece it stays tied: changing the blueprint changes all the placed ones in every level. See [blueprints](docs/MAKING_GAMES.md#blueprints).
- In *Levels*, on the right, *Items* makes [weapons, food, armour and keys](docs/MAKING_GAMES.md#weapons-and-items-of-your-own) for every level of the game, and *Enemies* makes [enemies and bosses](docs/MAKING_GAMES.md#bosses-and-enemies-of-your-own) with several attacks and phases.
- *Somebody to talk to* is a person with a conversation, and *Tasks*, in *Levels*, what they may ask for. See [people and tasks](docs/MAKING_GAMES.md#people-and-tasks).
- [Water, lava, winds, jump pads and boxes to push](docs/MAKING_GAMES.md#water-wind-and-boxes) are in the list of what can be added.
- The left panel lists the objects and what can be added: enemies, lights, solid boxes, doors and every model of the game. The search filters both.
- The right panel changes the name, position, rotation, scale and every value of each component, and adds or removes components. *+ Collider* makes a solid box of the size of the model.
- *Play* saves and starts the edited level; *Leave* returns to the editor. *Play co-op* lets others join: they receive the level and your models. It never touches the saved game.
- Put your own models (GLB, glTF, OBJ or Blockbench, with PNG or JPEG textures, or [`.blocks`](docs/MAKING_GAMES.md#models-made-of-blocks)) in `blockgine/project/models` inside the Minecraft folder. They show up by themselves under *My models*. File names may have letters, digits, `_`, `-` and `.`, without spaces. After changing a model already in use, start Minecraft again.

- *Levels* keeps several levels in the project. *New level* starts with as many empty rooms as *Rooms* says, from 1 to 20, and can already be played; *New free level* starts one of any shape; *Copy level* takes the changes that are not saved yet. The box changes the name of a level.

Each level is a file in `blockgine/project/scenes`; to remove one, delete its file. `dungeon` is the main one and always exists. The editor opens the last one used. *New game* always uses the original dungeon.

*Levels* in **My games** plays the saved levels, alone or in co-op. They go one after another, `dungeon` first and the others by name, and *Next level* keeps coins, sword and upgrades. Each game has its own saves and keeps the best time of each level.

A playable level needs the altar, or a *goal* with a *Kind* or a signal in *Win*. **Check** lists what is wrong: first what stops the level from starting or being finished, then what may be a mistake, such as a signal that nobody sends, a teleporter that leads nowhere or a gate that only opens from behind. Click a line to go to the object; *Check* again returns to the list, which also opens by itself when *Play* cannot start. It also walks the level from the start, following signals, doors, platforms, teleporters, water and boxes that are pushed, and says what the players cannot reach. When it is not sure it assumes that they get through, so a level without lines may still be impossible to finish. It gives up on very large levels.

In a level without the piece *room*, rooms go in a row along X and **the doors divide them**: a door opens when everything on its west side, up to the previous door, is defeated. Add, move or delete doors to have more, larger or fewer rooms. *start* says where the players appear. With that piece, or from *New free level*, a level has [any shape](docs/MAKING_GAMES.md#levels-of-any-shape), on any floor, and its doors join the two rooms at their sides.

*Hangs from* ties an object to another, by name or by number (`#12`), and leaves it where it is. If both have a mover, the movements add up: the *carousel* of the palette turns three platforms that also go up and down.

*Animation* of a model plays one of the animations of its file again and again; the names are below the values. Shape keys move too.

*Roughness* and *Metallic* of a model go from 0 to 1 and change how it reflects light. With -1 it uses the values of its file.

Solid boxes and zones turn with their object, around the vertical, when *Follow turn* is on. The pieces of the palette and *+ Collider* on a turned object have it on already.

### Logic without programming

Pieces talk through **signals**, which are just names: one sends `button 264` and whoever waits for that name reacts. The palette has ready-made ones under *Logic* and *Effects*, and any object can get the components one by one.

| Component | What it does |
| --- | --- |
| Trigger | Sends *signal* when a player enters its zone, or presses E inside with *use*. *Leave* is sent when the last one goes out. |
| Mover | Moves or turns its object, and all that hangs from it, on the signal *on*, and back on *off*. Without *on* it starts by itself; *loop* goes back and forth. Players on top travel along, and it never squashes anybody: it waits. *Then* is sent on arrival. |
| Hazard | Hurts the players inside. On something that moves, it moves too. |
| Relay | Waits for all the signals of *on* (`a, b`) and sends its own: two buttons for one gate. |
| Timer | Sends *signal* every so many seconds, as many *Times* as it says or without end with 0. *On* starts it and *off* stops it; without *on* it runs from the start. |
| Counter | Counts each time that a signal of *on* arrives and sends its own at *Count*. *Reset* takes it back to zero. |
| Teleporter | Takes the player who goes in to the object that *To* names, or to its number (`#12`). Whoever arrives at another teleporter has to go out before it works. If the target moves, it leads to where it is then. |
| Goal | One for each level. *Win* and *Lose* take signals, such as the one of a timer in *Lose* for a time limit. *Lives* is how many falls the team can take, or 0 without a limit. *Text* replaces the task on screen. *Coins*, *Potions* and *Sword* are what players start with when nothing comes from the level before. After a defeat, *Try again* starts the level over with what you brought to it; in co-op the host decides and the others press *Reconnect*. Leaving and continuing starts the timers again. |
| Message | Shows a text to every player. |
| Particles | Glowing sparks from its object, wherever a mover takes it: *Rate* per second, or *Burst* at once each time that *on* arrives. *Rise* below 0 makes them fall. *Sprite* shows one of the particles of Minecraft, such as `flame`, `heart` or `portal`; *Red*, *Green* and *Blue* tint it, and with 1, 1, 1 it has its own colours. |
| Sound | A sound that comes from its object and fades with the distance up to *Radius*. *Sound* is one of the game, such as `coin`, or any of Minecraft, such as `minecraft:block.bell.use`: write a part of its name to choose it from the list. *Check* says when there is none with that name. It repeats *Every* so many seconds, or sounds once each time that *on* arrives. |
| Enemy | See below. *On* makes it appear, and *Signal* goes out when it is defeated. |
| Item | The same, with *Signal* when it is taken. |
| Spawner | With *on*, the enemy or treasure appears when the signal goes out. |

The game sends `start` and `room 0 cleared` to `room 4 cleared`. The *Signals* tab lists every signal, warns of those that nobody sends or nobody waits for, and gives one another name in all that uses it. A value that takes a signal offers them in a list. With an object selected, arrows show what it talks with and where it moves. Holes in the floor are fine: whoever falls goes back to the door.

An enemy that never got its signal does not keep its room closed.

### Enemies and items of your own

Place any model, add *Enemy* or *Item* to it, and the editor fills in its size and the animations that it finds. *Little golem*, *mimic*, *living crystal*, *key*, *healing flask*, *pile of coins* and *Minecraft item* are ready to place and to copy.

- An **enemy** has health, damage, speed and range, hits or shoots, leaves coins and may be a boss with its bar at the top. *Windup* is the time to dodge its blow.
- An **item** gives coins, potions, health or any item of Minecraft, once or again after some seconds. To choose which one, click the box of *Item*, write part of its name and click it in the list. A **key** is an item with a signal: place a gate after it and they are already connected. Keys survive a saved game.
- The front of a model looks toward +Z. For another one, hang the model from an empty enemy and turn it. Models, lights and effects that hang from an enemy go with it; solid boxes there do not count.
- `<` and `>` choose the animations. A model without any hops, lunges and falls over as a whole.
- The group *Mobs* of the palette has every mob of Minecraft: those that fight are enemies with values of their own, and the others decorate.
- A text file that ends in `.mob` in the folder `models` is a mob too, with another size or something in its hand: `{"mob": "wither_skeleton", "holds": "minecraft:stone_sword", "size": 1.5}`. The shape and the pictures come from the Minecraft of each player, so nothing of it is shared.

A level can have up to 200 of each.

## Ray tracing

*Ray tracing*, in the options, turns it on. It starts off. The frame is then drawn by the ray tracing cores of the graphics card (Vulkan ray queries): every light casts soft shadows, light bounces once, and each surface reflects as much as its roughness and metal say. A filter removes the grain.

It needs Minecraft running on Vulkan and a card and driver with `VK_KHR_ray_query`: NVIDIA RTX, AMD RX 6000 and Intel Arc or later. Anywhere else the options say why not, and the normal light is used. If it fails while playing, the engine says so, goes back to the normal light and gives back all the memory of the card; the options then offer to try again. It draws at most about 3.7 million pixels whatever the window, and *Ray quality* lowers that to 60 % or 30 %. At the highest quality an RTX 4070 Laptop took 12 to 18 ms per frame.

## Languages

English, Spanish, French, German, Brazilian Portuguese, Japanese and Simplified Chinese. The first time it follows the language of Minecraft, and the options change it. The English text is the key, so anything without a translation shows in English.

To add or correct one, put a file such as `it.json` in `.minecraft/blockgine/lang`: `{"@name": "Italiano", "Save": "Salva"}`. The texts are those of `blockgine/lang/es.json` and `crystal-depths/lang/es.json`. Texts in braces, such as `{0}`, must stay. The messages of a level can be translated the same way. The translations were written with AI and corrected with the reviews of two other AI models; no native speaker has checked them. [docs/TRANSLATING.md](docs/TRANSLATING.md) explains the texts that need context.

## Modules

| Folder | Contents |
| --- | --- |
| `engine-core` | Resources, importers (GLB, glTF, OBJ, Blockbench), scenes, physics, animation, level logic, games and their shared files, interface, network, plugins and render queues. Plain Java, no Minecraft. |
| `demo-crystal-depths` | The game: level, rules, bot, session, dedicated server and view. No Minecraft either. |
| `platform-fabric` | The only part that knows Minecraft: window, input, sound and graphics. |
| `examples` | Two plugins to start from: an object for the editor and Gem Rush, a whole game. They are not in the mod. |
| `tools` | Interface designs, FBX to GLB (Blender), generated props and the check of a release. |

Interfaces are Lienzo UI designs (`.editorgui.json`) read directly by the engine.

## Plugins

Plugins are jars in `blockgine/plugins` inside the Minecraft folder. They can add model formats, components and objects for the editor, hear what happens in a match, and bring whole games with rules of their own. Open **Plugins** in the menu, read what each one asks for and accept it: before that nothing of it runs, and a jar that changes asks again.

**Plugins are contained** unless the window says otherwise in red: they cannot open files, use the internet, start programs or touch Minecraft. It is not a perfect sandbox, so accept only those of people you trust. One that asks for full access can do anything that a program can.

Everyone in a match needs the plugins that its level uses. The dedicated server does not load any. [docs/PLUGINS.md](docs/PLUGINS.md) goes from the first plugin to a whole game, also without this repository. [examples/plugin-spinner](examples/plugin-spinner) is a complete one: `gradlew :plugin-spinner:jar`.

## Known limits

- Co-op is encrypted and only those with the invitation get in. It does not hide who plays with whom, nor stop a host who cheats. There are no accounts, and no outside expert has reviewed it.
- Contained plugins can still slow the game or use up its memory, and no outside expert has reviewed the containment. One with full access that hangs can only be stopped by closing Minecraft and removing its jar.
- Scripts reach only their own level: signals, enemies, items, players and what moves. New kinds of components, windows or controls need a plugin. See [scripts for a level](docs/SCRIPTING.md).
- Water and lava stay where the level puts them: they do not flow or fill a hole, and they are not seen in reflections. *Check* follows boxes and dives, but not boxes moved by wind, pads, slopes or scripts, or one on another: there, play the level.
- Every game made in the editor is one of heroes that walk, seen from above, from behind or from the side. Its health, energy, bag, coins, falls and speeds are values that can change or not be there, and its abilities, weapons, items, enemies and screens can be your own. A game of cars, cards or building needs a plugin. Enemies belong to no team, so in a match of teams they go for everybody, and nobody plays for a team without players. An enemy does not step from one platform onto another that moves. With ray tracing, the wind does not move the plants. In co-op with much delay, whoever stands on something that a script moves to another place in every moment is a little off. What comes next is in [docs/ROADMAP.md](docs/ROADMAP.md).
- The editor changes the scenes of Crystal Depths, whose rooms go in a row or have any shape. The windows of the bag, the shop, the pause and the settings always belong to the engine: only the title and the HUD are designed.
- FBX goes through Blender with `tools/fbx_to_glb.py`; it is not read directly.
- Models use their normal map, roughness, metal, emissive and occlusion images in each pixel, but not height images, and an emissive image does not light what is around it. Without ray tracing, what shines reflects what is seen from one place near the hero: close things are bent, and other rooms show the colour of the sky.
- Shape keys (morph targets) do not change tangents or texture coordinates: a normal map stays as in the rest pose.
- Skinning runs on the CPU. Heavy models have automatic levels of detail, which take about 40% more memory on the graphics card for what stays, and with ray tracing what stays is always whole.
- Java 25 has an error on Windows ([JDK-8394484](https://github.com/openjdk/jdk/pull/33729)) that can close Minecraft without a report while it compiles shaders, with or without mods. Blockgine avoids it from the moment that it loads; what runs before that is not covered.
- Without ray tracing, the sun and the closest lights cast shadows: eight, or four on integrated cards. The others do not.
- Ray tracing has no upscaling such as DLSS, and it draws at most 128 textures at once. The images of a material count too: colours come first, and a material whose other images do not fit is drawn without them.

## Third-party content

Blockgine is not an official Minecraft product, and it is not approved by or associated with Mojang or Microsoft. Minecraft is a trademark of Microsoft.

The dungeon, the hero, the enemies and the items are those of the Minecraft of each player, and no file of Mojang is included. The sounds are the ones already in the player's Minecraft; none is included. [CREDITS.md](CREDITS.md) has the list, which also goes in the jar.

## Licence

The engine, the examples and the tools are under the [MIT licence](LICENSE-MIT.txt). Crystal Depths, in `demo-crystal-depths`, is not: all rights reserved. [LICENSE.md](LICENSE.md) says it in full.
