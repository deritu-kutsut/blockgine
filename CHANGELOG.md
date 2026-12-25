# Changes

## 0.2.0, not released yet

**For who plays**

- Everything looks and sounds like Minecraft: mobs, items, blocks, windows and the skin of each player, with the resource packs in use.
- Endless depths made from a seed, five kinds of hero that get better in a run, 1685 items, villagers, enchantments, advancements and three difficulties. *Adventure* is a story in four levels.
- A match goes on from where it was left, also after a crash.
- Co-op is encrypted and by invitation, with chat, marks, raising the fallen and coming back after a cut.
- Gamepads, keys to choose, volumes, larger texts, colours easy to tell apart, and seven languages.
- Better light with and without ray tracing, an hour and weather, and fewer stops.

**For who makes games**

- Tutorials in the editor for beginners, intermediate and professional makers, with the button *Tutorials*. Each step notices when it is done.
- Several games, each in one file to share. *First steps* teaches the editor, and *Check* says what the players cannot do.
- Levels of any shape, built with the blocks of Minecraft, with ramps, water, winds, boxes and platforms, and blueprints that change in every level at once.
- Own enemies, bosses, items, heroes, conversations, tasks and scenes without code, and scripts for the rest.
- Goals other than a dungeon: waves, races, collecting and defending, with other cameras and a jump.
- Two to four teams against each other: falls, flags, places to hold, collecting and races.
- Models and animations from Blockbench (with meshes), Blender and Mine-imator, and [what to do when one cannot be read](docs/IMPORTING.md).
- Plugins in Java bring whole games. They are contained, and each player accepts them.

**Before changing to it:** everybody in a match needs the same version. Saves, levels and `.mygame` files of 0.1.0 go on working, but 0.1.0 does not open what this one shares if it uses something new.

The rest of this part is the whole list.

### Added
- [Teams](docs/MAKING_GAMES.md#teams): the goal of a level can have two to four of them, with a name and a colour of Minecraft. Three new kinds, *Falls*, *Flags* and *Hold a place*, and *Collect*, *Race* and the crystal also work for them. A match begins in a window where everybody chooses, and ends in another with what each one did. Rivals hurt each other with half of what enemies take and never fall at one blow, and whoever comes back is safe for a moment. *Two banners* is an example.
- The chat of the team, with `Y` or `/tm `, and the marks of a team are never sent to the others.
- Triggers, hazards and teleporters can be for one team. The match sends signals such as `team 1 scored`, and scripts have `team`, `points` and `score`. A HUD has the points of the teams.
- *Save a report*, in the options: a text file for whoever tries the engine, with the versions, the graphics card, how the last match went and the last errors. It never has names, addresses, invitations or chat, and nothing is sent. [Trying Blockgine](docs/TRIAL.md) has short sessions for testers.
- The options say why there is no ray tracing and what to do, and *Controls* says when a controller is connected that the engine does not know.
- The tests run on GitHub with each change of `main` and each pull request (`.github/workflows/tests.yml`).
- The task at the side of the screen has up to five lines, and one that is still longer ends in dots instead of sliding.
- The arrows to the companions also keep away from the hints: what is near, an improvement that waits and the difficulty that can be lowered.
- Plugins can bring whole games, with rules, a picture and controls of their own, alone or over the network. They ask for the new permission `GAMES`.
- Guides: [making a game without code](docs/MAKING_GAMES.md) and [writing plugins](docs/PLUGINS.md). The tests compile and run their examples.
- A plugin can be compiled without this repository, against the jar of the mod or against `engine-core` with its sources.
- The jar of the mod carries its credits, in `META-INF/CREDITS.md`.
- `tools/check_release.mjs` checks the finished jar, and `runJar -PrunDir=<folder>` tries it as a new player.
- A level goes on from where it was left, with its enemies, signals and platforms. A co-op game survives a crash of the host, and the players come back to what they had.
- Gem Rush, a second game, as an example of a plugin. It is made of blocks, items, sheep, particles and sounds of Minecraft.
- Crystal Depths has the 1685 items of Minecraft: a bag for each player, weapons, armour, food and things to throw, that fall from enemies, barrels and the chest. A level can give any of them. Saves from before become items.
- The hero is the character of Minecraft with the skin of the player, and shows what it holds and wears. Items have their real models in the hand, on the floor and in the air, with the resource packs in use.
- The enemies are mobs of Minecraft: zombies, wither skeletons, evokers and an iron golem that cracks as it loses. The editor has all the mobs, ready as enemies or as decoration, and `.mob` files give them another size or something to hold.
- Slots at hand on the screen, a bag, and a collection with the 1685 items of Minecraft. The editor places any of them, found by name.
- The key `look` of a design draws an element with a picture that Minecraft has, such as `gui:widget/button` or `item:gold_nugget`, and plugins have the same in `Skin`. See [the look of your game](docs/SCREENS.md).
- Everything sounds as it does in Minecraft: each weapon, what is thrown by what it is, steps and doors by their block, armour by its material, buttons, torches and caves, with the music of Minecraft for each moment. They obey its sliders and the *Sound* button. The editor offers the sounds of the running game by name, and *Check* says when there is none.
- The particles are those of Minecraft, and an emitter can choose one of them with *Sprite*. The games of plugins get them with `files.particles()`.
- Sheep in the sixteen colours of Minecraft.
- Levels of any shape: *room* of the editor is a box that says where a room is, on any floor, and a room may have several. Doors join the two rooms at their sides, so a level has branches and optional rooms, and *New free level* starts one. Enemies and the self test walk round what is in their way. Levels without these boxes stay a row of rooms.
- Building with blocks in the editor: the inventory of Minecraft, a bar of nine, and tools to place, draw lines, fill boxes, paint, replace, and copy, turn or mirror a region. Each stroke is one step to undo. Blocks are drawn from the running Minecraft, join as there, are solid by their shape and sound under the feet. See [building with blocks](docs/MAKING_GAMES.md#building-with-blocks).
- `.nbt` files of structure blocks and `.schem` files, dropped on the editor, bring buildings of Minecraft to a level.
- `Z` and `X` turn the camera and `C` changes its distance. Walls and ceilings open where they hide the hero, with and without rays. A level of any shape has a map of the rooms already visited, that `M` hides.
- Under the first dungeon of Crystal Depths, every depth is another one, made from a seed: caves, temples, fortresses and cities out of the blocks of Minecraft, each with its light, music, mobs, treasures and boss. The bosses have attacks that are seen on the floor before they hit. *New game* asks for a seed, and has a dungeon of the day. The deepest depth is saved. A game saved before goes on at its depth, from the beginning of the new dungeon.
- Scripts: a small language to write the rules of a level in the editor, without Java. They hear and send signals, make enemies, give and drop items, heal, hurt, move what has a mover, show texts, and play sounds and particles. They wait in the middle of what they do, also through a save. They reach nothing outside of the level, so a level of anybody may have them, and one that fails stops alone and says its line. See [scripts for a level](docs/SCRIPTING.md).
- *Generate level*, in the editor, makes one of those dungeons to start from. Enemies have *Moves*, *Ammo* and *Angry*.
- Co-op is encrypted, and only those with the invitation of the host get in: one line with the address and a secret, to copy from the pause and paste in *Co-op*. An address alone is not enough any more. A dedicated server keeps its secret in the folder of its saves. See [playing in co-op](docs/CO-OP.md).
- A player who comes back is known by a key of their computer and not only by the name, so nobody takes the place or the items of another. Two players of a match cannot have the same name. Rules of plugins get that key too.
- Villagers of six professions trade in quiet rooms of the generated dungeons, in the window of Minecraft: they buy what enemies leave and sell weapons, armour, food, arrows and potions, a few of each. The offers come from the seed and the depth, and what is sold is sold for everybody. No round of buying and selling gives coins.
- Thirteen enchantments of Minecraft with their levels, such as Sharpness, Fire Aspect, Looting, Power and Thorns. An enchanting table has three offers for coins and lapis lazuli, bosses leave something enchanted, and it shines with the glint of the running game.
- Effects that last, on heroes and enemies: speed, slowness, strength, weakness, regeneration, poison, wither, hunger, freezing, resistance and fire, with their icon and time next to the map and in the bag. Potions and arrows have something inside, with its colour, and mobs give what they give in Minecraft: cave spiders, husks, strays, wither skeletons and others.
- The editor has the villagers and the enchanting table, with their level and their seed.
- The text over an item is in the order and the colours of Minecraft.
- Co-op has a chat (`T`), a list of the players with their real ping (`G`), marks that everybody sees (`R`), names over the heads and arrows towards who is out of view. A player can mute another, and the host can remove somebody until the match ends. The games of plugins have the chat and the list too. See [playing together](docs/CO-OP.md#playing-together).
- Players see the skin of each other in co-op, in the world and in the list. It goes through the host, and no website is asked.
- A fallen companion can be raised: hold `E` beside them. Alone nothing changes.
- A guest whose connection breaks comes back by itself to the same hero, which nothing hurts meanwhile. Rules of plugins hear it in `away`.
- The self test can host with `-Phost=<file>`, so that a second Minecraft of the same computer joins.
- Enchanted things shine with that glint in the hand, on whoever wears them, on the floor and in the air, with and without rays.
- Advancements, in the window of Minecraft: 38 of them for the depths, the battles, the riches and the life below, with their toast and sound. A level gives its own with the new component *Advancement*, from a signal or a script, and each game has a page. They are in the menu, in the pause and under `L`.
- Enemies jump up and over gaps, let themselves fall, climb ladders or walls and swim to get to the players, each as its mob does, with the animations of Minecraft. *Jump*, *Drop*, *Climbs* and *Water* change it, for what is placed and for the enemies of the game, and helpers do it with *Agile*. What was made before, and the dungeons of the game, play as they did. *Check* says which enemy never comes, and *Nowhere to hide* is an example.
- Statistics of each player, kept on their computer: time, depths with the best time of each, enemies by kind, damage, items, trades, enchantments and falls.
- Scenes: the camera goes along a way made with the view of the editor, somebody speaks in a window of Minecraft, and there are fades, sounds and signals, all on a time line that plays in the editor. A signal, the beginning of the level or `cutscene(name)` in a script starts one. In co-op everybody sees it at once, and more than half have to press `E` to skip it. Every boss has a short one, once in each saved game.

- Models show their normal map, their image of roughness and metal, and their emissive image in each pixel, with ray tracing and without it, from glTF, GLB and the materials of Blockbench. See [what a model may bring](docs/MAKING_GAMES.md#what-a-model-may-bring).
- The images of materials have smaller versions for what is far away, so fine bumps do not sparkle there: what was bumps becomes a rougher surface. The pixels of Minecraft stay as they are.
- The occlusion image of glTF materials, with its strength. It darkens the light from everywhere and what is reflected, and never the light of lamps or the sun, with ray tracing and without it.
- Without ray tracing, metals, ice, glass and all that is polished reflect the room around them, with its doors and whoever moves in it, and not only the colour of the sky.
- Without ray tracing, eight lamps cast shadows on a graphics card of its own. On one that is part of the processor they are still four.
- Heavy models have coarser versions, made while they load, and each one shows as much detail as can be seen from where the camera is, also while it moves.
- Plugins are contained: they only reach what the engine gives them and the harmless part of Java, without files, network, programs, threads, reflection or Minecraft. All of their code is read before any runs, and the window says what was wrong. One that needs more asks for the new permission `FULL_ACCESS`, and is shown in red as not contained. Those accepted before ask again. See [what it does not protect from](docs/PLUGINS.md#what-this-does-not-protect-from).
- A contained plugin that never ends, or that asks for too much memory, is stopped with its name on the screen, and the match or the editor goes on.
- *Controls*, in the options: every action with its key and its button of a gamepad, as the key binds of Minecraft, for Crystal Depths and for each game of a plugin. What is used twice shows in red, and each one or all go back to the first ones. All the texts name the key of now, with the layout of the keyboard, and a HUD can do it with `{key.attack}`.
- Gamepads, through the SDL that Minecraft has: the left stick walks as fast as it is pushed, the right one aims, and every window works with it, the bag, the trades and the letters to write included. The names of the buttons are those of the gamepad, and change with what was used last. Whoever plays alone and loses it finds the match paused. The arrows, Tab and Enter go through the windows too. The scene editor still needs a mouse.
- *Sounds*: a volume for the music, the effects, the voices of the mobs and the windows, under the sliders of Minecraft.
- *Accessibility*: high contrast for danger and enemies, colours that do not depend on red and green, larger texts in a match, less shake and flashes, one attack for each press, and keys that stay on without holding them.
- Blueprints: several objects become one thing with a name that is placed many times. Changing it changes all of them in every level, and a placed one keeps what was changed only in it. Their signals are private to each copy unless they are shared, one blueprint may have others in it, and *Cut loose* unties one. They travel in `.mygame` files, which then need this version.
- Solid boxes lean in any direction with *Lean*, and there is a ramp in the palette. Heroes and enemies walk up to 45 degrees and slide down what is steeper. *Check* and the ways of the enemies know ramps.
- Five kinds of hero in Crystal Depths: the adventurer of always, a warrior, a ranger, a mage and a guardian, each with its own health, speed, mana, things and abilities. Each player chooses theirs before a new game, alone and in co-op, and it still is them with their skin.
- Experience: enemies give it to the whole team, and each level lets every player choose one of three improvements until the end of the run. The match never waits for it.
- Games made in the editor can have their own kinds of hero and the experience. See [heroes](docs/MAKING_GAMES.md#heroes).
- Statistics by kind of hero, and two advancements more. The self test chooses a hero with `-Phero=<number>`.
- Conversations: *somebody to talk to* in the editor speaks in a window of Minecraft with a name, a face and up to four answers. Lines have conditions and do things: signals, items, coins, tasks and scenes. *Edit conversation* shows them as boxes joined by strings, and *Check* finds the ones that nobody reaches. In co-op they stop nobody.
- Tasks: a list for each game, with steps, a reward and a place in the corner of the screen, that goes on from level to level and is of the whole team. `J` or the pause opens it, and marks over the heads and on the map say who has something to say. Scripts have `talk`, `task`, `starttask`, `nexttask` and `endtask`. See [people and tasks](docs/MAKING_GAMES.md#people-and-tasks). A `.mygame` file with any of this needs this version.
- Some quiet rooms of the depths have a traveller with a small task for that depth, which nobody has to do.
- The self test writes a conversation and plays it with `-Ptalk=1`.
- Weapons and items of your own, made in the editor without Java: melee, ranged, thrown, food, drink, clothes and keys, with a name, a look of Minecraft or a model of the game, and an effect on hit. They are kept once for each game, and work on the floor, in chests, in the hands of enemies and in what they drop, in what heroes carry, with villagers, in enchanting, signals and scripts, and in co-op with guests who do not have the game. See [weapons and items of your own](docs/MAKING_GAMES.md#weapons-and-items-of-your-own).
- Scripts can ask for what a player has with `has`, and take it with `take`.
- Water and lava to swim in, as a box of any size or made of blocks: heroes swim, dive with `B`, run out of air and get out on an edge, water puts out fire and lava burns, and items and boxes float or sink. They have the moving pictures, sounds and particles of the running Minecraft, waves, and are seen through, with and without rays.
- Zones that push: winds, currents and jump pads, with their particles. *Push* in the editor, with an arrow.
- Boxes that players push by walking against them. They fall, stop at walls, hold buttons down, ride platforms, float, and go back to their place with a signal.
- Ladders, vines and scaffolding made of blocks are climbed. *Swim and climb* of the object with the blocks switches it on in levels from before.
- Platforms that move may lean, also while they turn, and carry who stands on them.
- *Adventure*, in the menu: The Drowned Bell, a story in four levels with people, tasks, diving, winds, jump pads, puzzles with boxes, a raft, weapons of its own, a trader, secrets and three bosses, two of them with phases of their own, alone or in co-op. It is made only with what the editor has, and *Edit a copy* opens one to look into and change.
- Games made in the editor can have translations, in `lang/<code>.json`: *Translate* in *My games* writes the texts that are missing. They go with the shared file, whose format is 5 then, and to the guests of a match. See [other languages](docs/MAKING_GAMES.md#other-languages).
- The self test wins a whole level of the adventure with `-Pstory=<1 to 4>`.
- The name of a level has the room that it needs on the screen, and goes under the rest while a boss is there. Designs have `boss.away`, `depth.short` and `depth.long` for it.
- *Translate* also finds the names of the bosses of a game and what they say in each phase, and those are shown translated.
- The bots of the self test swim, climb, use pads and push boxes onto buttons, and *Check* knows the ways through water, ladders, winds and pads.
- Enemies and bosses of your own: *Enemies of the game* makes kinds of enemy for every level, with a look, up to twelve attacks out of sixteen, weaknesses, and phases that change its attacks and speed, say something and send a signal. All that they do is seen before it hits. Scripts make them by name. See [bosses and enemies of your own](docs/MAKING_GAMES.md#bosses-and-enemies-of-your-own). A shared game with them is of format 5, which older versions refuse.
- *First steps*: the first time, the editor offers to make a small level step by step, in a game of its own. Each step shows the real control and notices when it is done, and they may be skipped, left and taken up again.
- The editor explains each component, value and button where the pointer rests, and with `F1` while writing a value.
- *Share game* in the list of levels of the editor.
- *Check* follows the boxes that players push, and says when none gets onto a button that needs it or when one can be lost in a corner. It also finds ways under water that are longer than the air.
- The self test goes through the first steps with `-Psteps=1`.
- Signals are chosen from a list in the editor, with the mouse or the keys, in every value that takes one: those of the level, of the game, of its tasks and of its items. A new name can still be written, and the editor says when nobody answers to it and which one was probably meant.
- An object shows at the top of its values who sends what it waits for and who hears what it sends, and a click goes there. The lines of the scene have an arrow and the name of the signal.
- A signal gets another name in one step in all that uses it: objects, scripts, conversations, scenes, and when they use it too, blueprints, tasks, items, enemies and the other levels. One undo takes it back everywhere.
- The list of objects has readable names in the seven languages. The search finds those and the ones of before, which scripts and files keep.
- Goals of other kinds, without code: to survive a time, waves of enemies, to collect, a race with checkpoints and to defend something, each with its counter, its record and its way to lose, alone and in co-op. See [other kinds of goal](docs/MAKING_GAMES.md#other-kinds-of-goal).
- Two more cameras for a level: behind the hero and from the side. See [cameras](docs/MAKING_GAMES.md#cameras).
- Three small levels to start from in **Levels** of the editor: waves in a court at dusk, a race and a climb seen from the side, each with its goal and its sky.
- A level of an own game shows its name while it is played, also to the guests, and nothing about depths. The main one is called like the game.
- Rules of a level, in its goal: whether the players jump, whether anybody fights, whether the players hurt each other, and what they carry at the start.
- Checkpoints, where whoever falls comes back, work in any level.
- *Check* says when one of those goals cannot be won.
- *Sky*, in the editor: a level outdoors has an hour, that stays or passes, with sun, moon, stars, clouds, fog, shadows and reflections that follow it, with ray tracing and without it. Signals go out at dawn and at dusk, and lamps with *At night* light by themselves. Levels without a sky look as before.
- Weather: rain, storms with lightning and thunder, and snow, with the pictures and sounds of Minecraft. Nothing falls under a roof. *Sky change* and the script functions `sethour` and `setweather` change it little by little, the same for everybody in co-op.
- Leaves, grass, flowers and crops move in the wind without ray tracing. *Accessibility* can stop them, and the flashes of lightning.
- The Drowned Bell begins at dusk, and its tower stands in a storm that ends with the Gale.
- The Gale fights about three times as long with softer blows, and wraps itself in wind that only the echo bells go through. They find their voice again every twenty seconds.
- The bot no longer stands next to an enemy that it could not reach from another room, and does not roll over an edge.
- The self test tries hours and weather with `-Psky=1`.
- Easy, normal and hard. Whoever plays alone or hosts chooses when a match begins and may change it in the pause. It changes the health and the blows of the enemies, how long they warn, the potions, and how much each player more counts. Normal is the game as it was. The best times are kept for each one, and an author can leave out some of them with *Difficulty* of the goal.
- After three falls in the same place the engine says that the difficulty can be lowered, and a defeat offers another try on an easier one. It never does it by itself.
- Abilities of your own for the heroes, without programming: *Abilities of the game* in the editor puts them together from a shape, such as all around, a line, something thrown, a circle where the pointer is, a dash or a leap, and up to six effects: hurt, heal, push, pull, a status, stop, shield, call helpers or send a signal. They have their cost, their rest and a time to prepare, with particles and sounds of Minecraft and the ones of always to start from. The middle of the window shows each one at work while it changes, and *Try* uses it against enemies at once. See [abilities of your own](docs/MAKING_GAMES.md#abilities-of-your-own).
- Before a game, the pictures of the two abilities of each hero, and how often they can be used.
- Rules of the game, in *Levels* of the editor: health in hearts, games of one hit, health that comes back alone, energy with another name and colour or none, speed, weight, jump and dodge, slots of the bag, coins with another name and item, potions, experience, drops, lives, where whoever falls comes back, the collection and the advancements. They are one file for the whole game, start from four examples, and what a game does not have is nowhere: not in the HUD, the windows, the keys, the levels or *Check*. Games without the file are as before; those with it need this version (format 7 of `.mygame`).
- *Stars above the clouds*, an example of another kind of game, with rules of its own.
- With much delay, an ability used with just enough mana no longer takes the hero ahead and back.
- The HUD and the title of a game are designed inside the engine, with the mouse: *Screens of the game* in the editor and *Own look* in *My games*. The page shows them as a player will, in five windows and in each moment of a match, with the pictures of Minecraft and with names instead of ids, and warns of what would not work. *Try it* plays with them. Files of Lienzo UI open as they are and keep all that the program wrote. They follow the rules of the game, and what the game does not have is crossed out and stays in the file.

### Fixed
- Guests read the name of the level also when its game has none of its own, instead of *Depth 1*.
- The list of players hides what would be read through it, such as messages, the points of the teams and the health of a boss, and says where the match is.
- A long message no longer covers the keys, nor the arrows and the names of two flags each other.
- Whoever cannot join or open a match reads what to do: a port that is taken, a firewall, a computer with no match open, an address that does not exist or another version. The host reads about the firewall when copying the invitation and nobody is in yet.
- When ray tracing fails while playing, the player is told and not only the log.
- In co-op, what a signal moves begins at the same time for a guest far away: at 200 ms the platform was 78 cm late, and now 12. The edge of a fast carousel no longer jumps, and neither does whoever rides a platform after a cut of seconds.
- The same for what a script moves or turns: at 200 ms it was 84 cm late, and now 14. One that turned back half way took whoever was on it up to 6 metres away for a moment, and now goes on without a jump.
- Whoever joins or comes back in the middle of a warning sees how much of it is left, and not another one from its beginning.
- A match no longer stops for a moment when it begins with the languages of a large game: they are read while it loads.
- A server or a guest that sends places without sense, such as infinite ones, cannot close the match of others, and neither can a damaged save.
- Bots leave room for whoever brings a box to a button.
- A guest far from the host stands still on a moving platform, instead of sliding on it and being moved back.
- What stands on a box that somebody pushes goes with it on every screen, and a box that two push at once jumps less.
- When nothing arrives for a moment, the others slow down and go on, instead of stopping at once and leaping. Who has a bad connection no longer leaps on the screens of the others, and is not late for the rest of the match.
- A box that fell out of the level waits for its place without falling faster and faster.
- The classes of the engine are read while the menu opens, and no longer by the first frame that needs each one.
- A heavy model that appears in the middle of a match is not simplified there, which stopped a frame.
- In a model file, the strength of the light counts without an image too, and an image that does not fit is refused each time.
- Two gamepads with a button held no longer take turns in each frame.
- Shift+Tab can be chosen as a key: it is Tab, and it was kept as one that never answered.
- A pasted text that is too long is not cut in the middle of an emoji.
- Pausing stops the dungeon for whoever plays alone. In co-op it goes on.
- A wall between two rooms opens when the hero is behind it, from the front too.
- A guest that asked for many files at once, or sent large messages without end, could stop the match or fill the memory of the host.
- A player who closed the game without leaving the match comes back to the same character at once, and not as somebody new.
- Nothing flickers where two faces are in the same place: parts of a mob or of a model, pieces of a level that touch or overlap, blocks of two grids, the blocks that the editor shows before they are put, and rings on the floor. One of them is always seen, the same with and without rays, and the back of a face never covers the front of another.
- Saving, sharing, deleting a game and leaving a match do not wait for the disk: another thread writes, in order, and all is there before the engine closes.
- Whoever was in a match could see *Connection lost* and not the reason, such as *The host left*, when their computer was sending at that moment.
- What the enemies of a game say, and the names of its bosses, can be translated as the rest of its texts.
- An enemy that is stunned while it runs does no harm any more, and one whose only attack is a leap also leaps from close.
- What somebody changed by hand in the folder of the included adventure is kept in `deleted` when it is restored.
- A game with a damaged translation says so when it is checked or shared, and not to whoever installs it. A translation cannot change the buttons of the engine in any language, nor be much longer than its text.
- A level that goes on on another difficulty counts for the records as the easiest one that it had, and its enemies keep the part of their health that they had.
- The difficulty also says how much the enemies hurt what is defended, and no longer how much the players hurt each other.
- A platform or a gate that waits for a player who is far away does what the last signal says, also when that player leaves.
- When a file cannot be written in the middle of renaming a signal in the whole game, those already written get back what they had.
- After going on with a race, whoever falls comes back to the checkpoint that they passed, and not to another one with the same number.
- The editor leaves less garbage in each frame with a signal that thousands of objects hear, and *Check* finds similar names faster.
- A checkpoint or a place for waves on something that moves goes with it, for the players, the arrow, the map and *Check*. What is defended cannot hang from a mover, and the editor says so.
- A signal is not renamed in the whole game when one of its files cannot be read, and the editor says which one. It also says which damaged files keep the old name.
- A shared game whose goal gets its kind, its camera or its jump only in a placed blueprint asks for the version that knows them.
- An example level is made faster, so the editor stops less when it is chosen.
- The editor of screens fits in every language: its buttons take the lines that their words need, and the size of the window is whole.
- The theme of a level and the rules show the items and the biomes with their names in the language of the engine, and no longer with their ids or in the language of Minecraft.
- The rules, the tasks, the items, the enemies and the abilities of a game say when another program has changed their file, as the screens do, and keep a copy of it.
- With mana for only one of two abilities, a guest is no longer seen jumping or dashing and then pulled back.
- The bot uses expensive abilities in games without energy, where they are free.
- The pictures of the particles are ready before the first one, and not decoded in its frame.

### Changed
- The boss of the first dungeon is called as in Minecraft.
- The menu, the windows, the HUD and the scene editor look like those of Minecraft, with its pictures and colours and the resource packs in use. They follow its *GUI Scale* in whole pixels, with its lists, its options, an inventory with the figure of the player and a collection like the creative inventory. A design can do the same with `pixel`, and has new looks for shades, titles and tips. Designs that a game already has stay as they are.
- Light has the colours of Minecraft: under full light a surface shows its texture as it is, each side of a block is as dark as there, and floors are no longer damp. The effects use the colours of its dyes and texts.
- The engine, a match, the scene editor and the games of plugins are prepared in other threads, with a loading screen like the one of Minecraft when it takes long, and appear whole. What a level may need later, such as the boss and its cracks, is ready before it starts.
- Another choice of resource packs changes everything at once: levels, mobs, items, players, particles, icons and titles.
- Smoother frames: the engine leaves about a third of the garbage that it left in each frame, does not draw what is out of the picture, and does not work out the light of blocks that others cover or of lamps that do not reach. With rays, new rooms are prepared a little in each frame while the old ones are seen.
- The build looks for an installed Java 25 by itself, and no longer needs it in a fixed folder.
- The bar of the editor has its buttons in groups, with pictures of Minecraft, and *Play* stands out. *Levels* and *Check* are now on the right, with *Object* and *Signals*, and nothing has to be let go to open them.
- *Levels* of the editor has the list of levels at the top and the rest in groups: a new level, what to start from and the game. The examples and the themes are chosen with arrows.
- The camera of the editor goes to the start of the level that opens.
- The arrows to checkpoints, companions and marks go where nothing else is written.

## 0.1.0, 2026-12-23

The prototype. It was never published. In the order in which it came:

- The engine inside the Minecraft client: importers for GLB, glTF, OBJ and Blockbench, scenes, physics, animation, interface, network and renderer. With it, Crystal Depths, alone or in co-op, and a dedicated server.
- Scene editor with undo, own models and levels that are played at once.
- Logic without code: triggers, movers, hazards, relays and messages. Later timers, counters, teleporters, particles and sounds.
- Optional ray tracing on Vulkan, with a try again after a failure.
- Seven languages, and more from a folder.
- Crystal Depths: dodge, combo, shrines, barrels, spikes, a secret room, a second phase of the golem and deeper runs.
- A way around JDK-8394484, which could close Minecraft on Windows without a report.
- Several levels, from 1 to 20 rooms, played one after another with their own saves and times.
- Objects that hang from others, solid boxes that turn, roughness and metal, JPEG textures, shape keys and cubic glTF curves.
- Multiple selection, pieces, and copies between levels.
- Without ray tracing, the four closest lights cast shadows.
- Several games, shared as `.mygame` files. Goals, lives and defeat.
- Enemies and items made from any model, and an own title and HUD for each game.
- *Check* lists what is wrong in a level and what the players cannot reach.
- Plugins that the player accepts one by one: model formats, components, objects for the editor and events.

## The numbers of a version

| Where | Now | Changes |
| --- | --- | --- |
| `version` in `gradle.properties` | 0.2.0 | In each release. The names of the jars and `fabric.mod.json` take it from here |
| `Engine.VERSION` in `engine-core` | 0.2.0 | Together with the one above. Plugins are compared with it |
| `README.md`, `docs/PLUGINS.md` and `docs/TRIAL.md` | 0.2.0 | In each release: they name the jar, and the first line of the README the version |
| `CrystalDepthsGame.VERSION` | crystal-depths 0.22.0 | Only when the previous one would not understand a level or a message. Players with different ones cannot play together |
| `Message.PROTOCOL` | 5 | Only when the messages of the network change |
| `Projects.FORMAT` | 8 | Only when an older version could not install a `.mygame` file |
| `SceneSerializer.FORMAT` | 1 | Only when the file of a scene changes its shape |

`node tools/check_release.mjs` fails while any of them is not the one in this table, or the first three disagree. The `engine` of a plugin is the oldest version that it needs, so the examples keep 0.1.0 unless they use something newer. One that brings a game needs 0.2.0.
