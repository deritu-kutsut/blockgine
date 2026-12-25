# The look of your game

A game made with Blockgine can have its own title and its own HUD. **My games > Own look** opens them to change them with the mouse, and so does **Screens of the game** in the tab *Levels* of the editor. No other program is needed.

## The screen editor

At first the game has no screens of its own, and the players see the normal ones. **Start from the normal one** gives you a copy to change, and **Start from an empty one** nothing at all. *HUD* and *Title*, at the top left, are the two screens.

- **The window** in the middle is what a player sees, with the pictures of Minecraft and with examples in the place of the coins, the health and the rest. Its arrows go through five windows: a large one, the usual one, a small one, a very wide one, and one of a player who likes a small interface. The arrows at the right go through the moments of a match: a boss, a message, a fall, a victory. It begins as large as there is room for. **Closer** and the wheel make it larger, the right button moves it, and **All of it** goes back to how it began.
- **The list** at the left has all the elements. The gray ones are not seen in that moment, and choosing one goes to a moment where it is. What is inside of another one is under it, and moves and hides with it.
- **Add** puts a new element in the middle of the window. *Hotbar*, *Item name* and *Abilities* are places for things that the game draws, so there is only one of each.
- **The panel** at the right has the values of what is chosen. Everything that comes from the game, such as the coins, is chosen from a list by its name. *Looks like* has the pictures of Minecraft: write a part of the name to find one.
- **Held to** is the part of the window that the element stays next to when the window has another size. A new element holds to what is closest to where you leave it. Look at the small window before you finish.
- **Warnings** says what a player would suffer: something out of the screen, one thing over another, a button too small or that does nothing, a HUD without the health, a title without a way to play. Press one to see it. They are only advice, but when it says that the game cannot use the design, the players see the normal one.
- **The rules of the game** count here too: the page shows the energy, the coins, the hearts, the slots and the abilities of your game. What the rules take away has a line through it in the list, and choosing it says why. The players do not see it, but it stays in the design, for the day when the rules change.
- **Try it** saves and plays the level with the HUD. The title is tried without leaving the editor, with examples.
- **Back to the normal one** takes your design away. The file goes when you save, and a copy stays next to it.

| Keys and mouse | |
| --- | --- |
| Drag | moves what is under the pointer, and sticks to the sides and the middles of the rest |
| Drag a yellow square | changes the size |
| Another click in the same place | chooses what is under it |
| Shift and a click | chooses several |
| Arrows, and with Shift | one pixel of Minecraft, and ten |
| G | moves in steps of 1, 5 or 10 pixels |
| Ctrl+D, Delete, Ctrl+Z, Ctrl+Y, Ctrl+S | duplicate, delete, undo, redo and save |
| Esc | chooses nothing, and then goes back |

Drop a PNG or JPEG on the window to bring it to the game and to the design.

Nothing is written until you save. If another program changed the file in the meantime, the first *Save* only says so, and the second one writes yours and keeps the other as `hud.editorgui.json.bak`. A damaged file is kept in the same way. Those copies are not in the shared game.

## The files

The [rules of the game](MAKING_GAMES.md#rules-of-the-game) take out of the HUD, also out of your own, what the game does not have: a bar for mana, the coins, or the key to dodge. What hangs from an element that goes, goes with it.

| File | Where it shows |
| --- | --- |
| `ui/hud.editorgui.json` | during its levels, also with *Play* in the editor |
| `ui/title.editorgui.json` | when the player presses *Play* on the game in *My games*. Without it, that button is *Levels* |
| `ui/<name>.png`, `.jpg` or `.jpeg` | the pictures of both |

The folder is `blockgine/project/ui` for the first game and `blockgine/games/<name>/ui` for the others. Delete a design to go back to the normal one.

They are designs of Lienzo UI, which can open the same files: the editor keeps all that the other program wrote, also what this engine does not use. The HUD is read again each time that a level starts, and the title each time that it opens, so there is no need to close Minecraft. When a design has an error, the game says which one and uses the normal screen.

## What the player always has

The pause, with the settings and *Leave*, and the notice of a lost connection belong to the engine and are drawn over your HUD. Esc opens the pause, and goes back from the title. If the title has no button for `back` that can be seen, the engine adds one.

Victory and defeat are yours as long as the HUD shows a button for `leave` at that moment. Otherwise the normal windows appear.

The nine slots at hand are drawn by the engine over any HUD, because a design does not know what is in them. To say where they go, add an *Empty* with the name `Hotbar`: they take the largest whole size that fits in it, in the middle. The name of the item shows for a moment just over them, or in another *Empty* with the name `Item name`. With no size they are not drawn, and the keys go on working. A HUD without that element gets them over the place where the older designs had their panels, at the bottom. The bag and the collection are windows of the engine too. The abilities of a kind of hero are at their left, or from the corner of an *Empty* with the name `Abilities`, which needs 50 × 24 pixels of Minecraft.

The words of somebody who talks, the window of the tasks and the task of now, in the corner under the map, are of the engine too. A game without people and tasks never shows them. In a button or a text, `{key.tasks}` is the key that opens the window.

## Data and actions

The editor shows all this with names. In the file, and in Lienzo UI, which has no fields for it, it is in the `targets` of each element. The names in the tables are those of the file.

```json
"targets": {"blockgine": {"text": "Gold {player.coins}", "visible": "player.fallen", "bind": "player.health", "action": "leave"}}
```

- `text`: takes the place of the text of the element. Names in braces become their value.
- `visible`: a yes/no. The element, and those inside it, only show while it is yes.
- `bind`: a number from 0 to 1 that fills a *Slider*, or a yes/no for a *Toggle*.
- `action`: what a click does.
- `fade`: a number from 0 to 1 that makes a *Text* more transparent.
- `tip`: what a small box says while the pointer is on the element.
- `look`: a picture of Minecraft for the element. See below.

A design can only use the names of the list of its screen. Nothing else can be read or done, because a shared game may come from anyone: a button cannot change settings, delete games, accept plugins or open a match to others.

### HUD

| Data | Type | What it is |
| --- | --- | --- |
| `game.title` | text | name of the game |
| `game.depth` | text | name of the level, or the depth in Crystal Depths |
| `depth.short` | yes/no | that name has up to 14 letters, so it can be written large |
| `depth.long` | yes/no | it has more of them |
| `game.theme` | text | what kind of place a generated depth is, or nothing |
| `game.objective` | text | what to do now, or the *Text* of the goal |
| `game.intro` | number | 1 for a moment when the level starts, and then down to 0. For `fade` |
| `tips.visible` | yes/no | the match has just begun, and the title of the level is gone: time to show the controls |
| `player.health` | number | health, from 0 to 1 |
| `player.healthText` | text | health in points, such as `80 / 100` |
| `player.mana` | number | mana, from 0 to 1 |
| `player.manaText` | text | mana in points |
| `energy.name` | text | what the [rules of the game](MAKING_GAMES.md#rules-of-the-game) call the mana |
| `player.dodge` | number | rest of the dodge, 1 when it is ready |
| `player.weapon` | text | name of the item in the hand |
| `player.armor` | text | what everything that is worn protects |
| `player.armorBar` | number | the same from 0 to 1, for a bar |
| `player.armored` | yes/no | something that protects is worn |
| `player.coins` | text | coins |
| `coins.name` | text | what the rules of the game call them |
| `victory.text` | text | what is said when the game is won, with the coins if the game has them |
| `player.potions` | text | potions |
| `player.fallen` | yes/no | the player is down and will come back |
| `player.respawn` | text | seconds until then |
| `fallen.help` | text | in co-op, whether a companion can raise the hero, and the key to go back to the door. Alone it is empty |
| `teams.on` | yes/no | the level is of one [team](MAKING_GAMES.md#teams) against another |
| `teams.points` | text | the letters and the points of all the teams |
| `teams.time` | text | the time that is left, or nothing |
| `teams.news` | text | who has a flag, or who holds a place |
| `team.name` | text | the team of the player |
| `team.letter` | text | its letter, from A to D |
| `team.points` | text | its points |
| `team.part` | number | how near it is to winning, from 0 to 1 |
| `rival.name` | text | the team with the most points among the others |
| `rival.letter` | text | its letter |
| `rival.points` | text | its points |
| `boss.visible` | yes/no | there is a boss in the room |
| `boss.away` | yes/no | there is none, and the top of the screen is free |
| `boss.name` | text | its name: the one of its object in the editor |
| `boss.health` | number | its health, from 0 to 1 |
| `chest.near` | yes/no | there is something to use |
| `hint.text` | text | what it would do, with its key |
| `key.attack`, `key.spin`, `key.dodge`, `key.potion`, `key.interact`, `key.bag`, `key.map` and the others | text | the key or the button of the gamepad that the player has now for it. Write it instead of a key: `{key.dodge}  Dodge`. The spaces in the name of an action are `_`, as in `key.item_after`. Only in the HUD |
| `message.visible` | yes/no | a message of the level is on |
| `message.text` | text | that message |
| `lives.visible` | yes/no | the level has a limit of falls |
| `lives.text` | text | lives left |
| `growth.on` | yes/no | the heroes get experience in this match |
| `growth.level` | text | the level of the hero in this run |
| `growth.part` | number | how much of the way to the next level is done, from 0 to 1 |
| `ability.first` | text | the right button and what it does for this kind of hero |
| `game.won` | yes/no | the level was won |
| `victory.title` | text | title for the victory |
| `run.text` | text | time, best time and falls |
| `game.next` | yes/no | there is a level after this one |
| `next.text` | text | *Next level* or *Next depth* |
| `game.lost` | yes/no | the level was lost |
| `lost.text` | text | why |
| `game.retry` | yes/no | this player can start the level again |
| `lost.easier` | yes/no | this player can start it again on an easier difficulty |
| `easier.text` | text | *Try again on Easy*, or the one that it would be |
| `net.status` | text | whether the match is open to others, or on another computer |

| Action | What it does |
| --- | --- |
| `pause` | opens the pause |
| `leave` | leaves the match |
| `next` | goes to the next level. Only after a victory, while `game.next` is yes |
| `retry` | starts the level again. Only after a defeat, while `game.retry` is yes |
| `retry easier` | the same, on the difficulty under the one of now, while `lost.easier` is yes |

### Title

| Data | Type | What it is |
| --- | --- | --- |
| `game.title` | text | name of the game |
| `title.play` | text | *Continue* or *Play* |
| `title.saved` | yes/no | there is something to continue |
| `level.name` | text | the level that `play` starts |
| `level.info` | text | its number and the best time on that difficulty |
| `difficulty.text` | text | the difficulty with which `play` starts, such as *Difficulty: Normal* |
| `difficulty.free` | yes/no | the player can choose it |
| `difficulty.fixed` | yes/no | the level has only one |

| Action | What it does |
| --- | --- |
| `play` | starts the next level, or goes on with the one that was left |
| `levels` | opens the list of levels, where a co-op match can be hosted |
| `difficulty` | goes to the next difficulty that the level lets the player choose |
| `back` | goes back to *My games* |

## The look of Minecraft

With `look`, an element is drawn with a picture that Minecraft has while the game runs, the one of the resource pack of the player included. Nothing has to be copied, and nothing of Minecraft goes in your game.

```json
"targets": {"blockgine": {"look": "gui:widget/button", "text": "Leave", "action": "leave"}}
```

- `gui:` and the name of a file of `textures/gui/sprites`, or else of `textures/gui`, without `.png`. It is stretched, repeated or left as it is, as Minecraft does with it, always in whole pixels. `gui:container/window` is the light window of the chests, of any size.
- `item:` and the name of an item, such as `item:gold_nugget`.
- `shade:window`, `shade:menu` and `shade:death`: the backgrounds of a chest, of the menus, with what is behind out of focus, and of a defeat.
- `text:outline`, `text:splash`, `text:caption` and `text:fit`, for a *Text*: with an edge, as the number of the level of Minecraft, turned and moving, as the yellow one of its title, on a dark box, and with letters half as large when it does not fit in its box.
- `block:` and the name of a block, for a *Text*: large letters made of it, such as `block:amethyst_block`.

| Element | Look | How it is used |
| --- | --- | --- |
| *Button* | `gui:widget/button` | with the pointer on it, the one that ends in `_highlighted` |
| *Panel* | `gui:popup/background`, `gui:container/window`, `gui:toast/now_playing` | |
| *Toggle* | `gui:widget/checkbox` | while it is on, the one that ends in `_selected` |
| *Slider* | `gui:boss_bar/purple`, `gui:hud/experience_bar` | the one that ends in `_background`, and over it that part of the one that ends in `_progress` |
| *Slider* | `gui:hud/heart`, `gui:hud/armor`, `gui:hud/food` | ten icons: empty, half and full |

The fill and the stroke of the element are used when there is no such picture, and Lienzo UI shows them, so choose colours that are close. Elements without `look` are drawn with their fill, as always, and so are all of them in a version of Blockgine from before.

In a design of 1920 x 1080, three units are one pixel of the interface of Minecraft: a button is 600 x 60, the slots at hand 546 x 66, and a text of size 30 is as large as those of Minecraft. A title with a transparent background shows the one of the title of Minecraft.

For the same size as the rest of Minecraft, write `pixel` in the `targets` of the whole design, next to `width`: how many units make one pixel of its interface. Those of the editor have a 3.

```json
"width": 1284, "height": 720, "targets": {"blockgine": {"pixel": 3}}
```

Such a design is not stretched to the window. It follows *GUI Scale* of the options of Minecraft, in whole pixels, so on a small window there may be no more than 320 x 240 of them: use the anchors, and keep everything inside of that. A long *Text* is cut into lines when its box has room for several.

## Pictures

An *Image* shows a PNG or JPEG of the same folder. Lienzo UI keeps pictures in its own library, so drop the file on the editor of the engine, or copy it to `ui`. Only the name counts, and it may have letters without accents, digits, `_`, `-` and `.`. `gem.png`, which the designs of before used, is an amethyst cluster of Minecraft now, unless your folder has a file with that name.

## Limits

- Texts always use the font of Minecraft, in whole pixels. A large one becomes smaller to fit its box, and one that still does not fit moves from side to side. Text that the engine already has a translation for is translated.
- *Panel*, *Ellipse*, *Text*, *Button*, *Slider*, *Toggle*, *Image* and *Empty* are drawn. Any other element is a plain panel, and rotation is ignored.
- A design has up to 1 MB, 300 elements and 300 characters in each text. The size of the canvas goes from 320 x 180 to 7680 x 7680.
- A picture has up to 4 MB and 4096 pixels on each side, and those of one screen 16.7 million pixels together.
- Many large round corners and ellipses are slow to draw, so a design with too many is refused.

## Sharing and co-op

*Share* checks the screens and puts them in the `.mygame` file. A version of Blockgine from before asks for a newer one to install a game that has them; without screens nothing changes.

In co-op the guests receive the HUD of the host with its pictures, and check it by the same rules. One that cannot be used gives them the normal HUD. The title is only for whoever has the game.
