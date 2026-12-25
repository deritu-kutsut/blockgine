# Translating

The English text is the key. Each language is one JSON file in two places:

- `engine-core/src/main/resources/blockgine/lang/`: the editor and the engine.
- `demo-crystal-depths/src/main/resources/crystal-depths/lang/`: the game.

The texts of a game made with the editor are in the game itself, in `lang/<code>.json`: see [other languages](MAKING_GAMES.md#other-languages). Those of the included adventure are in `demo-crystal-depths/src/main/resources/crystal-depths/story/bell/lang/`, checked by `DrownedBellMenuTest`.

**State of the translations:** they were written with AI. Two other AI models then reviewed the texts up to 0.18 on their own, and their corrections were accepted one by one. Those of the included adventure have had no second look yet. No native speaker has checked them yet. If you are one, a pull request that only fixes words is welcome.

Rules, checked by `LanguageTest`:

- Every text on screen has a translation in every file.
- Everything in braces stays exactly the same.
- Two or more spaces together separate a key from its action, or one hint from the next. Keep them.

Also: `Crystal Depths` is a name and is not translated, German uses "du", and terms that Minecraft already has follow its official translation. Buttons are small: try to stay under 1.6 times the length of the English text.

## Texts that need context

| Text | Meaning |
| --- | --- |
| `Use` | editor field, yes/no: the trigger works with the key to open instead of by walking in |
| `Leave` | TWO places: in the editor it is a field (signal sent when the last player leaves the zone); in the game it is the button that quits the match |
| `On` | editor field: name of the signal that STARTS this mover (not an on/off switch) |
| `Off` | editor field: name of the signal that sends the mover BACK (not an on/off switch) |
| `Then` | editor field: signal sent when the mover arrives |
| `At end` | editor field: signal sent when a scene is over |
| `Every` | editor field: seconds between two wounds |
| `Turn` | editor field: degrees that the mover rotates |
| `Delay` | editor field, seconds |
| `Passable` | editor field, yes/no: players can cross it once it has moved |
| `Loop` | editor field, yes/no: goes back and forth |
| `Repeat` | editor field, yes/no: the trigger can work more than once |
| `Range` | editor field |
| `Kind` | editor field: which enemy or piece appears here |
| `Rooms` | editor field: how many rooms a new level gets |
| `room` | piece of the editor: a box that says where a room of the level is |
| `New free level` | button: starts a level of any shape, instead of a row of rooms. It has nothing to do with money |
| `Order` | editor field: the number of a room, from 0 |
| `{0} {1}  Turn    {2}  Zoom    {3}  Map` | keys of the camera and the map, each one before what it does |
| `Follow turn` | editor field, yes/no: the solid box or zone rotates together with its object |
| `start` | piece: where the players appear |
| `Hangs from` | editor field: the object that carries this one when it moves |
| `Roughness`, `Metallic` | editor fields: how the surface reflects light |
| `carousel` | piece: a pillar that turns with three platforms around it |
| `Sprite` | editor field of particles: the picture that each one shows |
| `Rate`, `Burst` | editor fields of particles: how many per second, and how many at once |
| `Life` | editor field: seconds that a particle lasts |
| `Rise` | editor field: how fast particles gain height |
| `Pitch` | editor field: how high or low a sound is |
| `Group` | button that ties several selected objects together |
| `To` | editor field of a teleporter: the name of the object where it leads |
| `Times`, `Count` | editor fields: how many times a timer sends its signal, and how many signals a counter waits for |
| `Reset` | editor field: the signal that takes a counter back to zero |
| `Build`, `Brush`, `Layer`, `Region`, `Paint` | tools to build with blocks of Minecraft: how wide it builds, the flat layer of blocks to build on, a marked box, and changing blocks for others |
| `Top`, `Bottom` | the highest and the lowest layer of the marked region |
| `Empty`, `Fill` | buttons: take all the blocks out of the region, or fill it with one |
| `My pieces`, `Save as piece` | groups of objects that the player keeps to use in any level |
| `Blueprint`, `My blueprints`, `Make blueprint` | a group of objects with a name that is placed many times, and whose changes go to all the placed ones |
| `Cut loose` | button that unties a placed blueprint: from then on it is only its objects |
| `As in the blueprint` | button that takes away what is different in a placed blueprint |
| `Lean` | editor field, yes or no: the solid box tilts with its object |
| `Back` | button that closes the list of levels, or the blueprint that is open |
| `turning wall` | wall that rotates by itself |
| `Spawner` | editor component: marks where an enemy or piece appears |
| `Play` | button that tests the level now |
| `Exit` | button that closes the editor |
| `Relay` | component that waits for several signals and then sends one |
| `Mover` | component that moves an object |
| `Hazard` | component that hurts players |
| `You fell` | the hero was defeated (not a literal fall) |
| `Falls` | times that the hero was defeated |
| `Back in {player.respawn}` | seconds until the hero comes back to life |
| `{0} fell`, `{0} raised {1}`, `Hold {0}  Raise {1}` ({0} is the key) | a hero was defeated and lies on the floor, and a companion helps them to stand up |
| `{0}  Back to the door now` | what the key does for a fallen hero: come back to life at the door of the room instead of waiting for a companion |
| `Away` | in the list of players: the connection of this one is broken for now |
| `Host` | in the list of players: whoever runs the match on their computer |
| `Read {0} again` | button: see the lines of a muted player again |
| `{0}  {1} m` | the name of a player and how many metres away they are |
| `{0}  Chat    {1}  Players    {2}  Mark` | keys, each one before what it does. A mark is a sign that everybody sees over a place or an enemy |
| `Time {0}  -  Best {1}  -  Falls {2}` | time of this run, fastest run, times defeated |
| `Spin` | editor field of an item, yes/no: it turns on itself while it waits |
| `mimic` | enemy that looks like a chest |
| `key`, `healing flask`, `pile of coins` | items that the hero picks up by walking over them |
| `Idle`, `Run`, `Attack`, `Death` | editor fields: which animation of the model an enemy plays while it does that |
| `Depth {0}` | difficulty level: each time you win you go one depth deeper |
| `{0}  {1}  -  {2} coins` | press the key {0} to buy {1} for {2} coins |
| `The host left` | the player who hosted the match quit |
| `Host co-op` | button: open a cooperative match that others can join |
| `It is on`, `Turned off` | state of a plugin |
| `Contained`, `Not contained` | kind of a plugin: it cannot, or it can, do whatever a program can. Short, next to the name of its file |
| `Plugins: {0} new` | button: {0} plugins wait for the player to accept them |
| `Done` | button that closes the options |
| `Finished`, `In progress` | state of a level in the list: the player won it, or left it halfway |
| `Invitation of the host` | over the box where a guest pastes the text that the host sent: an address and a secret |
| `Copy invitation`, `Copied` | button of the host, and what it says after a click: the text to send to friends is in the clipboard |
| `New invitation` | button: makes another one, and those from before stop working |
| `{0} to invite` | in a corner while others can join: the Escape key, or the button of a gamepad, opens the window with the invitation. It has to be short, up to 17 letters |
| `Made with Blockgine!` | yellow text next to the title, like the ones of Minecraft |
| `Own look` | button: opens the title and the HUD of the game of the player, to change them |
| `Nothing` | what a plugin asks for, when it asks for nothing |
| `Seed`, `Seed: {0}` | number or text that a dungeon is made from, with the word that Minecraft uses for its worlds |
| `Deepest {1}` | the deepest depth that the player ever reached |
| `Scenery`, `Theme` | editor component and its field: what kind of place a level is |
| `First`, `Second` | editor fields of a kind of hero: its first and its second ability |
| `Blows`, `Shots` | editor fields of a kind of hero: how much what it hits, and what it shoots or throws, hurts next to the usual |
| `Recovery`, `Carries` | editor fields of a kind of hero: how much mana comes back in each second, and the items it begins with |
| `Leap`, `War cry`, `Volley`, `Leap back`, `Blink`, `Shield bash`, `Last stand` | names of abilities. *Volley* is five arrows at once, and *Blink* is to appear a few metres ahead |
| `Difficulty: {0}`, `Easy`, `Normal`, `Hard` | use the words of Minecraft. `Normal` is also the size of the texts |
| `Try again on {0}` | button after a defeat: the same level with an easier difficulty, such as `Easy` |
| `Reserve`, `Clarity`, `Mastery`, `Steady hand` | names of improvements: more mana, mana that comes back faster, abilities and shots that hurt more |
| `Spin` | next to its key on the screen: the attack that turns around. It has to be short |
| `Level {0}` | the experience of the hero, as in Minecraft, and not a level of the game |
| `Not now` | button: closes the improvements, which wait for later |
| `Moves` | editor field: the special attacks of a boss |
| `Ammo`, `Angry` | editor fields: the item that an enemy shoots, and the signal that it sends when it has lost half of its health |
| `Desert Temple`, `Ocean Monument`, `Nether Fortress`, `Bastion Remnant`, `Ancient City` | places of Minecraft: use its official names |
| `Crystal Depths` | name of the game, never translated |
| `Save a report` | button and title of a window: a text file about how the engine went, for who asked to try it. Not a report against a player |
| `Save the report` | button in that window, which writes the file |
| `Merchant`, `Profession`, `Level` | editor component, a villager who trades, and its fields: what it trades with and how experienced it is, from 1 to 5 |
| `Enchanter`, `Power` | editor component, an enchanting table, and its field: how strong its enchantments are |
| `Burns` | editor field of a trap: it is fire, so who resists fire is not hurt |
| `On fire` | what happens to a hero, next to the effects of Minecraft |
| `Pays {0} coins for {1}  -  Left: {2}` | what a villager gives for {1} of an item, and how many times more |
| `Offhand`, `Helmet`, `Chestplate`, `Leggings`, `Boots` | slots of the bag, with the words of Minecraft |
| `Cross up`, `Stick left`, `Cross`, `Circle` | names of what a gamepad has, where Minecraft shows the name of a key. The first is the cross of four directions, and the third the button with an X on a PlayStation |
| `Not bound` | an action that has no key, as in the key binds of Minecraft |
| `Default` | button next to a key that was changed: gives it back the one of the beginning |
| `Yes`, `No` | also whether an option is on |
| `Hold`, `Press` | what the player does with a key: keep it down, or press it once to begin and once to end |
| `Attack again and again` | option: with the key held, one attack after another |
| `Less`, `Full` | how much the camera shakes and enemies flash |
| `Drop one  [{0}]` | button: throws one of the item to the floor |
| `To throw`, `To wear`, `Food`, `Drinks` | kinds of items, to filter the collection |
| `Saves your life once` | what a totem does |
| `New item  {0} / {1}` | over the name of an item that the player never had: how many they found and how many there are |
| `Not found yet` | an item of the collection that the player never had |
| `Advancement`, `Frame`, `After`, `Title` | what a level gives for something done, with the word of Minecraft, and its fields: the shape around its item, the one before it in the tree, and its name |
| `Cleared`, `Falls`, `Best time` | columns of the statistics, for each depth: times that it was won, times that the player fell, and the shortest time |
| `Item` | component, and also its field: the item of Minecraft that it gives |
| `Items of the game`, `Game item`, `My items`, `New item` | the weapons, food and keys that whoever makes a game invents for it, and the window where they are made |
| `This game` | tab of the collection: the items that only this game has |
| `melee`, `ranged`, `thrown`, `worn`, `key` | kinds of those items: for the hand, to shoot, to throw, clothes and what opens something |
| `Look` | field: the item of Minecraft that lends its picture |
| `Arc`, `Reach`, `Spread` | fields of a weapon: the degrees that a blow covers, how far it gets, and how much a shot may go to a side |
| `Flies`, `Pace` | fields: how fast a projectile goes, and how fast somebody walks with those clothes on |
| `Slot`, `body` | where something is worn. The body is not the chest that is opened |
| `Stack` | field: how many of an item fit in one place of the bag |
| `Holds`, `Drops`, `Gives`, `Sells` | fields: what an enemy has in the hand and leaves when it falls, what a chest gives, and what a villager sells |
| `Near`, `Spent` | fields of a key: the object next to which it works, and whether it is used up |
| `common`, `uncommon`, `rare`, `epic` | how rare an item is, with the words of Minecraft |
| `Mobs`, `Other looks of the mobs` | groups of the editor: the creatures of Minecraft, with the word that Minecraft uses, and their other colours and breeds. Their names come from Minecraft |
| `minion` | weak enemy, a zombie |
| `warrior` | enemy with a sword, a wither skeleton |
| `mage` | enemy that shoots magic, an evoker |
| `gate` | portcullis |
| `altar` | where the crystal of the final boss rests |
| `relay` | logic piece of the editor |
| `treasure` | pile of coins that appears |
| `light` | lamp |
| `{0}  -  Complete` | the upgrade {0} is at its highest level |
| `Might: stronger blows` | upgrade |
| `Spirit: mana comes back faster` | upgrade |
| `Cutscene`, `scene`, `Edit scene` | a short film inside a level, with its own camera. `Fade`, `To black` and `From black` are steps of it: the picture gets dark, or can be seen again |
| `Evenly`, `Smoothly`, `Slow start`, `Slow end`, `At once` | how the camera goes to a point, after `It comes` |
| `First steps` | the guide of the editor for the first day. It is also the name of the game that it makes, so only letters, numbers and spaces, 32 at most |
| `Previous`, `Next step`, `Skip step`, `No, thanks` | buttons of that guide |
| `Now look for {0}. It waits...`, `Look for {0} and place it...` | steps of that guide: {0} is the name of a piece, as the list on the left writes it. The names of buttons and values in these texts are the ones that your file gives them |
| `Look through`, `Look around` | buttons: see with the camera of the scene, or with the one of the editor |
| `Once` | editor field: each game sees that scene only one time |
| `script`, `Script`, `Edit script` | a page of rules in a small programming language, not the text of an actor |
| `Line {0}: {1}` | a line of a script. The other `Line` is a tool to build |
| `{0} is missing here`, `A value is missing before {0}` and the like | mistakes of a script. Its words, such as `end`, `let`, `every` or `wait`, stay in English |
| `Adventure` | button: opens the story that comes with the engine |
| `Edit a copy` | button: makes a game of the player with the files of the adventure, and opens it in the editor |
| `Translate` | button: writes the file where the author translates the texts of the game |
