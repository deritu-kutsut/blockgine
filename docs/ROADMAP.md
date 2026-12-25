# What is missing

The phases between the prototype and an engine that other people can use for their own games, in order. Three other assistants (Codex, OpenCode and Qwen) read the source and answered on their own; each point below was agreed by at least two of them or checked in the code.

| | Phase | Adds | Why it is missing today |
| --- | --- | --- | --- |
| Done | Several games | Each game has its own levels, models, pieces and saves | |
| Done | Sharing | One `.mygame` file to give a game to someone else | |
| Done | Goals of your own | A level is won or lost by signals, with its own lives and starting equipment | |
| Done | Plugins inside the game | A folder of plugins that the player accepts one by one, with components of their own | |
| Done | Enemies and items of your own | Any model with health, speed and attack as values, and things to pick up | |
| Done | Look of your own | Title and HUD from the folder of the game | |
| Done | Checking the way | Says what the players cannot walk to | |
| Done | Rules in a plugin | Another game in Java, with rules of its own: `examples/plugin-gem-rush` | |
| Done | Saving in the middle | A level goes on with its signals, enemies and platforms, and a co-op game survives a crash of the host | |
| Done | Levels of any shape | Rooms anywhere, on several floors and with branches, with a camera that turns and a map | |
| Done | Building with blocks | The blocks of Minecraft in the editor, with its structure files | |
| Done | Endless depths | Dungeons made from a seed, with eight themes and their bosses | |
| Done | Scripts | A small safe language for the rules of a level, written in the editor | |
| Done | Encrypted co-op | An invitation with a secret, and players known by the key of their computer | |
| Done | Trading and enchanting | Villagers, an enchanting table and effects that last, in Crystal Depths | |
| Done | Contained plugins | A plugin only reaches what is on a list, and one that never ends is stopped | |
| Done | Scenes | Camera, words, fades and signals on a time line, made in the editor | |
| Done | Playing together | Chat, players, marks, raising the fallen, and coming back after a cut | |
| Done | Advancements and statistics | In the look of Minecraft, and for the games of others too | |
| Done | Materials and detail | Bumps, roughness, metal and light in each pixel, and simpler models from far away | |
| Done | Controls | Every key can be changed, gamepads, volumes and accessibility | |
| Done | Kinds of hero | Five heroes with their own abilities, improvements in a run, and own kinds in the editor | |
| Done | Blueprints and ramps | Groups that change together in every level, and solids that lean | |
| Done | Reflections | What shines shows the room without ray tracing, with more shadows and calm bumps | |
| Done | Items of your own | Weapons, food, armour and keys made in the editor, one list for each game | |
| Done | Conversations and tasks | People with answers to choose, and tasks that go on from level to level | |
| Done | Water, boxes and winds | Swimming, lava, ladders, boxes to push, jump pads and platforms that lean | |
| Done | Enemies and bosses of your own | Kinds made once for the whole game, with several attacks, phases, helpers and what they drop | |
| Done | First steps | A guide inside the editor that notices what is done, help on every value, and *Check* for boxes and long dives | |
| Done | An adventure to learn from | *The Drowned Bell*, four levels that can be copied into the editor, and games with their own translations | |
| Done | Signals that are seen | Signals chosen from a list, arrows between what they join, one step to rename them, and readable names in the editor | |
| Done | Other kinds of game | Waves, races, collecting and defending, three cameras, a jump and rules for each level, with three examples | |
| Done | Hour and weather | Sun, moon and stars, rain, snow and storms, clouds and wind in the plants | |
| Done | Easy, normal and hard | Chosen by the host, limited by the author, with a record for each; platforms that a signal starts move in time for every guest | |
| Done | Loose ends of 0.20 | Long tasks that stay in their place, platforms moved by scripts in time for guests, checkpoints and wave places that ride on a platform, a rename that says what it could not read, and the tests on GitHub | |
| Done | A trial that anybody can do | The numbers of 0.2.0, a guide for who tries it, a report without private data to send back, and messages that say what to do | |
| Done | Games that are not Crystal Depths | The title and the HUD designed inside the editor, abilities put together from pieces, and rules of the game that change or go away without Java, with an example that has none of the demo | |
| Done | Enemies that move better, and teams | Enemies that jump, climb and swim to get to the players, two to four teams that choose their side, and falls, flags, places to hold, races and collecting of one against another, with an example of each | |
| 1 | Release 0.2 | A trial by someone else with [its guide](TRIAL.md), co-op between two computers, a real gamepad, cards of AMD and Intel, and native speakers for the translations | Only its author has tried it |
| 2 | Large levels in the editor | Changes in levels of thousands of objects without a pause (50 to 60 ms with 4000), *Check* that works in the background, layers that can be hidden or locked, and *Check* for boxes moved by wind, pads and slopes | The editor slows down before the game does |
| 3 | A world that is more alive | Water that flows and fills, plants moved by the wind with ray tracing, water in the reflections, and light from emissive images | |
| 4 | Speed on modest computers | Skinning on the graphics card, upscaling for ray tracing, more than 128 textures at once, and less memory for the levels of detail | Heavy models use the processor, and rays need a strong card |
| 5 | Version 1.0 | Interfaces for plugins that no longer change, the largest classes split, a scene editor with a gamepad, and somebody from outside who reviews the encryption and the containment | |

Phase 1 comes first: what people find in the trial may change the order of the rest. Phases 2 to 4 do not depend on one another.

**The main risk:** few people have played it. Co-op was only tried on one computer, and the translations wait for native speakers.
