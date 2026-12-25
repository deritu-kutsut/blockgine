# Making a game without code

From the title screen of Minecraft to a finished level that you can send to a friend. Nothing here needs programming. For rules of your own there are [scripts](SCRIPTING.md), and for whole games [plugins](PLUGINS.md).

What is in bold letters is written on the screen just like that.

## First steps in the editor

The first time that you open the **Scene editor** it offers the **First steps**: a small window that says one thing to do at a time, shows where, and goes on by itself when you have done it. You move the camera, place something, move it, make a room, a gate that opens with a button and an enemy, and then you save, play and share it.

They happen in a game of their own, called **First steps**, so nothing of yours changes. **Skip step** leaves one out, **Previous** goes back, and the cross leaves them for another day: **First steps** is always on the right side of the editor when nothing is selected, and goes on where you left it.

## Help while you work

Rest the pointer on a value, on the title of a component or on a button at the top, and the editor says what it is for. While you write a value, `F1` shows the same, and hides it again.

## A whole game to look into

Press **Adventure** in the main menu. *The Drowned Bell* is a story in four levels that comes with the engine, and all of it is made with what this guide explains: people and tasks that go on from level to level, scenes with a camera, water to dive in, winds, jump pads, boxes and plates, a floor that leans, a raft, weapons of its own, a trader, a blueprint with a script inside, and enemies of its own, with two bosses that change with each phase.

**Edit a copy** makes a game of yours with the same files and opens the chosen level in the editor. Change what you want: the one in the menu stays as it is. The copy is in **My games**, and **Tasks of the game**, **Items of the game** and **Enemies of the game** have the rest.

## Your first level

It has three rooms: an enemy, a key that opens a gate, and a last fight that wins the level.

### 1. Create the game

1. Press **Blockgine**, at the top right of the title screen of Minecraft.
2. Press **My games** and then **Create a game**. Write a name and press **Save name**. The new game has one level, called `dungeon`, with three empty rooms.
3. Press **Scene editor**.

### 2. Look around

| Mouse | |
| --- | --- |
| Drag with the right button | Turn the camera |
| Drag with the middle button, or `W` `A` `S` `D` | Move the camera |
| Wheel | Come closer or go away |
| Click on an object | Select it. `F` takes the camera to it |

The left side has the list **Objects** and, below it, **Add** with everything that you can place. **Search** filters both. The right side shows the values of what is selected. The four buttons over it change what it shows, and what is selected stays so: **Object**, **Signals**, **Levels** and **Check**.

The names in the list are in your language, such as `Floor with rocks`. Rest the pointer on one to see its own name, `floor_tile_large_rocks`, which is the one for scripts and teleporters. **Search** finds both, and the number too: `#12`.

The rooms go in a row toward greater X. The players start in the first one, at the lowest X. A door opens by itself when all the enemies before it are defeated.

### 3. An enemy

1. In **Add**, under **Enemies**, click **little golem**.
2. Click on the floor of the first room, about its middle.
3. Press **Play**. Attack with the left button, aim with the mouse and walk with `W` `A` `S` `D`. When it falls, the door opens.
4. Press `Esc` and then **Leave** to go back to the editor.

**Play** saves the level first. If something goes wrong while you edit, `Ctrl+Z` takes back one change at a time.

### 4. A key and its gate

1. Under **Items**, click **key** and place it in the second room.
2. Under **Logic**, click **gate** and place it in the third room.
3. On the right, write **Position X** 41, **Position Z** 6 and **Turn** 90. The gate now stands behind the second door.

That is all. A gate takes the signal of the newest button, enemy or item, so it already waits for the key. Select the gate and look at **On**: it says `key` and a number. The key has the same text in **Signal**. That is how everything talks here.

### 5. Tell the player

1. Under **Logic**, click **message zone** and place it in the second room, after the door.
2. Change **Text** to `The key of the gate is in this room`.

### 6. How it is won

A new level is won by taking the crystal of the altar, in the last room. Here we choose another way:

1. Under **Enemies**, click **warrior** and place it in the third room, away from the gate.
2. Select the altar, at the end of the third room, and press **Delete**.
3. Under **Logic**, click **goal** and place it anywhere.
4. Click on **Win** and choose `room 2 cleared` in the list. The rooms are counted from 0, so this is the third one.
5. In **Text** write what the players have to do, such as `Defeat the warrior`.

### 7. Check it and share it

1. Press **Check**. It should say **Nothing wrong found**. If not, click on a line to go to the object.
2. Press **Play** and win your level.
3. Press **Levels** and then **Share**, or **Exit** and then, in **My games**, **Share**. The file is `blockgine/shared/<name>.mygame`, inside the Minecraft folder.

To install a game, open the menu of Blockgine and drop its `.mygame` file on the window.

## Signals

A signal is just a name. One object sends `button 12`, and all those that wait for `button 12` react. Capitals do not matter. Several names go with commas: `button 12, button 13`.

The game sends some by itself: `start` when the level begins, and `room 0 cleared`, `room 1 cleared` and so on when the enemies of a room are defeated. A level with [teams](#teams) has more.

**Choosing one.** Click on a value that takes a signal, such as **On**, and a list opens with the signals of the level, those that the game sends and those of the tasks and the items, each one with whoever is at the other end. Click on one, or go to it with the arrows and press `Enter`. With `Shift` a click adds it to those that are there, or takes it out. What you write filters the list, and `Enter` alone keeps what you wrote, so a new signal is only a new name. If nobody answers to it yet, the editor says so, and which one you may have meant.

**Seeing them.** Select an object. At the top of its values it says what it waits for and what it sends, with the objects at the other end: a click goes to them. In the level, lines go from whoever sends to whoever hears, with the name of the signal. What nobody sends or nobody hears is yellow.

**Signals**, on the right, has all those of the level. Click on one to see both ends.

**Another name.** Click on a signal at the top of an object, or in the list of **Signals**, press **Rename** and write the new one. It changes in everything that has it: objects, scripts, conversations and scenes. If the tasks, the items or the enemies of the game use it too, or a blueprint shares it, it changes in all the levels and files of the game, which are saved at once. One `Ctrl+Z` takes all of it back. Two signals cannot become one like this, those of the game keep their names, and a script with a mistake has to be corrected first.

Every object is made of components. Press **+** and the name of one to add it, and `x` to take it out. These are the ones of the logic:

| Component | What it does |
| --- | --- |
| **Trigger** | Sends **Signal** when a player enters its zone, or presses `E` inside with **Use**. **Leave** is sent when the last one goes out. Without **Repeat** it works once |
| **Mover** | Moves or turns its object, with all that hangs from it. **On** starts it and **Off** brings it back. Without **On** it starts by itself. **Loop** goes back and forth without end. **Then** is sent on arrival |
| **Hazard** | Takes **Damage** from the players inside, **Every** so many seconds |
| **Liquid** | Water, or lava with **Lava**, to swim in. See [Water, wind and boxes](#water-wind-and-boxes) |
| **Push** | A wind, a current or a jump pad: it takes along or throws whoever is in it |
| **Pushable** | A box that players push by walking against it |
| **Relay** | Waits for *all* the signals of **On** and then sends its own: two buttons for one gate |
| **Timer** | Sends **Signal** **Every** so many seconds, **Times** times, or without end with 0 |
| **Counter** | Counts *any* signal of **On** and sends its own when it gets to **Count** |
| **Teleporter** | Takes whoever enters to the object that **To** names, or to its number, such as `#12` |
| **Message** | Shows **Text** to everybody for some **Seconds**. Without **On** it shows when the level begins |
| **Goal** | See below |
| **Advancement** | See [below](#advancements) |
| **Cutscene** | A scene with its own camera, that everybody watches: see [Scenes](#scenes) |
| **Sky** and **Sky change** | The hour, the weather, the clouds and the wind of the level. See [The sky](#the-sky) |
| **Script** | Rules that you write, for all that the others cannot do. [SCRIPTING.md](SCRIPTING.md) explains them |

Recipes:

- **Two buttons for one gate.** Place both buttons. Place a relay and write both signals in its **On**, and a new name in its **Signal**. Write that name in **On** of the gate.
- **Surprise attack.** Write a signal in **On** of an enemy: it only appears when the signal goes out.
- **Three crystals.** Give three items the same **Signal**, and place a counter with that name in **On** and 3 in **Count**.
- **A platform over a hole.** Place a platform: it moves by itself, and players on top travel along. **Move x**, **Move y** and **Move z** say how far it goes, in metres, and **Seconds** how long it takes. Whoever falls goes back to the last door.
- **A time limit.** The goals of [other kinds](#other-kinds-of-goal) have one. For any other level, place a timer with 60 in **Every** and 1 in **Times**, and write its signal in **Lose** of the goal.

## Goal

One for each level. It takes the place of the altar, or goes with it.

| Field | |
| --- | --- |
| **Win** and **Lose** | The signals that end the level |
| **Text** | The task on the screen |
| **Lives** | How many falls the team can take. With 0 there is no limit |
| **Coins**, **Potions** and **Sword** | What the players start with, when nothing comes from the level before |
| **Experience** | Enemies give experience to everybody, and each level lets each player choose one of three improvements with `U`. They last until the end of the level, or of the game when it goes on in another one |
| **Difficulty** | Which ones the players may choose. Empty, all of them; with only one, it is always that one |
| **Jump** | How many metres the players jump, up to 4: see [Jumping](#jumping). With 0 they do not |
| **No fighting** | Nobody attacks. Enemies are only in the way, and the rooms open without defeating them. Food, drinks and keys still work, and so do the abilities that take the hero somewhere |
| **Friendly fire** | The blows, the abilities and the shots of the players hurt the others too, half as much as an enemy. Whoever falls can be raised, as always |
| **Carries** | What each player has at the start besides the usual sword and bread, when nothing comes from the level before. Each **Thing** says an **Item** and **How many** |
| **Team** and **Points** | One team against another: see [Teams](#teams) |
| **View** | From where the level is seen: see [Cameras](#cameras) |
| **Kind** | What has to be done. Empty: to take the crystal of the altar, or what the signals say |

A level needs a way to be won: an altar, something in **Win**, or a **Kind**.

### Cameras

**View** of the goal says from where the players see the level. Each level of a game may have its own.

| View | |
| --- | --- |
| **Top** | From above, as always. The pointer shows where to aim on the floor |
| **Behind** | Behind the hero. The pointer aims, and turns the camera when it is far from the middle of the screen. With a gamepad the right stick turns it, and the hero looks ahead. The map has a line that says where that is. The camera comes closer, or looks from higher, where a wall leaves it no room |
| **Side** | From the south, for levels that go from west to east and up. The pointer says whether the hero looks to the right or to the left, or at the enemy under it. It never turns |

Walking, dodging, the abilities and the rules are the same with all of them. A level for **Side** is best narrow from north to south, and open to the south: a wall there is only cut around the hero. For **Behind**, make the rooms at least 8 metres long, and with a ceiling if it should look closed, because this camera does not take it away.

### Jumping

With something in **Jump**, `Space` jumps and `Shift` dodges. With a gamepad `A` does both: on the floor it jumps, and in the air it dodges. A jump of 1.5 metres gets onto a ledge of 1.4, and over a gap of 3 metres, or of 5 with a dodge in the air. Enemies jump too, those with a [**Jump**](#how-enemies-move) of their own. **Check** knows how high and how far the players get, and says what is out of their reach.

### Other kinds of goal

**Kind** of the goal chooses what the level is about. Then no crystal appears, and the values that the kind needs are under it. The players see the time, the wave or how much they have at the top of the screen, and what to do at the bottom, unless you write your own **Text**. **Win**, **Lose** and **Lives** still work with all of them.

| Kind | Won | Lost |
| --- | --- | --- |
| **Survive** | When the time of **Seconds** ends | When nobody is on their feet, if there are no **Lives** |
| **Waves** | When the last enemy of the last wave falls | When nobody is on their feet, if there are no **Lives** |
| **Collect** | With **Count** of what **Item** says: an item, `coins` or `potions`. Without an item, everything that there is to pick up counts, and with 0 they are all those that the level has | When the time of **Seconds** ends. With 0 there is no hurry |
| **Race** | At the last checkpoint | When the time of **Seconds** ends. With 0 there is no hurry |
| **Defend** | After the last wave or, with **Seconds**, when the time ends | When what is defended is destroyed |

- **Waves.** The goal has a list of groups. Each **Group** says its **Wave**, an **Enemy** and **How many** come. Those with the same wave come together, and the next wave begins **Rest** seconds after the last enemy of the one before. An enemy can be `minion`, `warrior`, `mage`, one [of your own](#bosses-and-enemies-of-your-own), or the name of an enemy that is in the level. They know where the players are. **Survive** and **Defend** take waves too, and with a time the waves begin again after the last one.
- **Where they come from.** Place one or more of **place for waves**. With a number in **Wave**, only that wave comes from there.
- **Checkpoints.** Place several of **checkpoint**, each one on the way: every new one has the next **Order**. The players go through them in that order, and with the same number any of them will do. **Seconds** of a checkpoint is time that they win. An arrow and the map show the next one. They work in any level: whoever falls comes back to the last one. One that hangs from a **Mover** goes with it, and so do the places for waves, but not what is defended.
- **Something to defend.** Place up to four of **something to defend**, with a **Name** and its **Health**, or put **Guarded** on any object. The enemies go for it, unless a player gets close to them.

The record of a level is its best time. When the time is always the same, as in **Survive**, it is the fewest falls. In co-op all this is of the whole team, and a level goes on from where it was left.

### Teams

With two to four teams in the goal the players are rivals. Add a **Team** for each one and choose its **Color**, one of the 16 of Minecraft, and a **Name** if you want one. Everywhere the team also has a letter, A to D, so nobody needs to tell the colours apart.

A **place of a team** is where its players begin and come back to after a fall. **Team** is its number: 1 is the first one of the goal. With several places for the same team, each player comes back to the one that is farthest from the rivals. A team without one begins where the level does.

| Kind | A point for |
| --- | --- |
| **Falls** | each rival who falls by a blow, a shot, an ability or a helper of the team, or who falls into something within 8 seconds of one |
| **Flags** | each flag of the rivals that is brought to the own one, which has to be in its place. Place a **flag of a team** for each. Whoever touches a flag of the rivals carries it, and drops it with a fall. The own team takes it back by touching it, and after the seconds of **Back** it goes by itself. **Item** gives it another look than the banner |
| **Hold a place** | each second in which only one team is in a **place to hold**. With several places, each one counts |
| **Collect** | each thing that is picked up. The first team with **Count** wins. With 0, the one that has more when nothing is left |
| **Race** | each checkpoint. Each team goes through them at its own pace, one player is enough, and the first one at the end wins |

In *Falls*, *Flags* and *Hold a place* the first team with **Points** wins, or with 0 the one that has more at the end of **Seconds**: one of the two has to be there. In all of them the one that has more wins when the time ends, and with the same number it is a draw. In a level with an altar or a signal in **Win**, whoever takes the crystal wins for the team, and the signal ends the match with the points of then. **Lose** ends it for all. *Survive*, *Waves* and *Defend* are not for teams, and there are no **Lives**.

**Rivals** hurt each other with everything: blows, shots, abilities, what they throw and the helpers that they call. All of it does half as much as to an enemy, and no single blow takes more than 40 % of the health, so nobody falls at once. Companions only hurt each other with **Friendly fire**. What helps, such as healing, shields and raising, is only for the own team. Whoever comes back is safe for three seconds, or until the first attack.

The enemies of the level go for everybody. They cannot be of a team. What they give is for all, and coins, potions and items are of whoever picks them up. The chest gives to each player, and a shrine makes everybody stronger.

**Zones.** A **Trigger**, a **Hazard** and a **Teleporter** have a **Team** too: with 1 only the first team opens that door, is hurt there or goes through. A gate for one team is a trigger with its number and a mover that hears it.

**Signals.** A match sends these by itself, with the number of the team: `team 1 scored`, `team 1 won`, `draw`, `team 1 took the flag of team 2`, `the flag of team 2 fell`, `the flag of team 2 is back`, `team 1 brought a flag` and `team 1 holds a place`. A [script](SCRIPTING.md) knows the team of a player, and can give points.

**Trying it alone.** There are no bots. With one player the match begins and everything works, but a team without players cannot score or win, and nobody carries its flag. To try the rest, open a second Minecraft and join your own match. [CO-OP.md](CO-OP.md#teams) says how the players choose and what each team knows of the other.

**Check** says which team has no place, no flag or no way to a flag, a place to hold or the place of another team, and which numbers are of no team.

### Easy, normal and hard

Whoever plays alone or hosts chooses the difficulty when a match begins and may change it in the pause. Normal is what you wrote in the level, so make and try your game there: a level played from the editor begins on normal.

| Next to normal | Easy | Hard |
| --- | --- | --- |
| Health of the enemies | 80 % | 125 % |
| How much they hurt | 60 % | 145 % |
| How long they warn before a blow | 130 % | 80 % |
| How often there is a potion, and how much it heals | 150 % and 150 % | 60 % and 75 % |
| Health that each player after the first gives to an enemy | 45 %, and not 60 % | 70 % |

What the level does by itself stays the same: traps, lava, holes, timers, lives, prices and what you wrote in a script. If a boss only makes sense with its own times, write **normal** in **Difficulty** of the goal, or **normal or hard** to leave out the easy one. When the enemies fell somebody three times in the same place, the engine says that the difficulty can be lowered, and never does it by itself.

## Rules of the game

What is the same in every level: how much a hero stands, whether there is mana, a dodge, a bag, coins or potions, and what happens to whoever falls. A new game is an adventure as Crystal Depths, and here it becomes something else. In **Levels**, under **The game**, press **Rules** (**Rules of the game** where there is room).

The buttons on the left are places to start from: **Adventure**, as always, **Platformer**, **Puzzles without fighting** and **One hit**. Each one changes everything at once, and `Ctrl + Z` brings back what there was. In the middle there is a card for each part, with what you changed in white. Press one, or go with the arrow keys, and change its values on the right.

| Part | |
| --- | --- |
| **Health** | **Health** is how much a hero stands, and **Hearts** how many hearts that is on the screen. With 3 of both and 1 in **Each wound**, anything takes one of three hearts, and then nothing hurts for a second. With **One hit** there are no hearts: any wound is the last. **Health each second** comes back alone, three seconds after the last wound |
| **Energy** | **Energy** is the mana. It can have another **Energy name**, **Energy color**, most and speed. With No the abilities are free, and only wait |
| **Movement** | **Speed**, from 0.3 to 2, next to that of always. **Weight** is how fast they come down: with less than 1 they float. **Jump** is for the levels that do not say it. **Dodge** |
| **Fighting** | **Fighting** and **Abilities**, whether enemies give **Experience** in all the levels or in none, and whether enemies and barrels leave something, with **Drops** |
| **Bag** | How many **Slots**, from none to 36, and what they start with in **Carries**, such as `bow, arrow 64` |
| **Coins and potions** | Whether there are any. **Coin name** and **Coin item** make them something else, such as `Stars` and `nether_star` |
| **Falls** | **Lives** of the team in the levels that do not say it, where who fell **Comes back**, the **Seconds down** before it, and whether **Companions raise** them |
| **Notices** | Whether there is a **Collection** and **Advancements** |

What is not in the game is nowhere: not on the screen, in the keys, in a window or in a hint, and not in the levels either. Without coins there are no merchants, and an item that would only give coins is not there. Without a bag there are no chests, enchanting tables or items on the floor. The level itself does not change: bring the coins back and its merchants are there again. **Check** says which objects a level has that nobody will see, and which tasks give something that has no place.

The [goal](#goal) of a level and the rules may speak of the same thing, and this is who wins:

- **Jump** and **Lives** of the goal win when they are not 0. With 0, the rules say it.
- **Experience** of the goal counts only while the rules leave it empty.
- **No fighting** of a goal takes the fights away in that level. A goal cannot bring them back where the rules took them away, nor anything else that the game does not have.
- A level with [heroes](#heroes) keeps how they differ: with 50 of **Health**, one of 120 has 60. Whoever carries something of its own keeps it.

The rules are for everybody in a match, and guests get them with the level. A [script](SCRIPTING.md) that gives coins, potions or items that the game does not have gives nothing. If you change them, who had left a level in the middle begins it again, and carries only what there is still a place for. How hard a game is still changes with the [difficulty](#easy-normal-and-hard), except for wounds that always take the same.

They are in the file `rules.json` of the game. A game with the rules of always has no such file.

## Heroes

Without anything, everybody is the hero of always. To give others, place one of the group **Heroes** of the palette for each: an adventurer, a warrior, a ranger, a mage or a guardian, ready to play or to change. Where they are does not matter. With two or more, each player chooses one before a new game begins, and with only one everybody is that one.

| Hero kind | Goes from | |
| --- | --- | --- |
| **Name** and **Text** | | Up to 24 letters, and one line of up to 120 about how it plays. Two with the same name count as one |
| **Item** | | The item of Minecraft that is its picture |
| **Health** | 1 to 1,000 | The hero of always has 100 |
| **Mana**, **Recovery** | 0 to 1,000 and 0 to 100 | How much it has for its abilities, and how much comes back in each second. The usual is 100 and 6 |
| **Speed** | 0.3 to 2 | Next to the usual: with 1.1 it walks a tenth faster |
| **Blows**, **Shots** | 0 to 10 | How much what it hits, and what it shoots or throws, hurts next to the usual |
| **First**, **Second** | | Its abilities, for the right button and for `V`. `<` and `>` choose them: those of the table below, and [your own](#abilities-of-your-own) |
| **Carries** | | What it begins with: names of items with commas, of Minecraft or [of the game](#weapons-and-items-of-your-own), up to 9, and how many of each, such as `bow, arrow 64, bread 3`. What can be worn is put on |

| Ability | Mana | Rest | |
| --- | --- | --- | --- |
| `spin` | 30 | 0.7 s | A turn with the weapon that hits all around |
| `leap` | 30 | 5 s | Jumps forward and hits everything where it lands |
| `cry` | 35 | 14 s | Stops the enemies near for a moment, and gives strength to all the team near |
| `volley` | 35 | 4 s | Five arrows at once, none of them from the bag |
| `retreat` | 20 | 5 s | Jumps away from the pointer, where nothing hurts, and slows the enemies near |
| `fireball` | 26 | 1 s | Bursts where it lands and leaves everything burning |
| `blink` | 25 | 4 s | Appears a few metres ahead, also on the other side of a hole |
| `bash` | 25 | 6 s | Runs ahead with the shield and leaves whoever is in the way without breath |
| `stand` | 40 | 15 s | Less hurts all the team near for a while, and the enemies near go for this hero |

### Abilities of your own

With nothing selected, press **Abilities of the game**. As the enemies and the items of the game, they are made once for all its levels. The palette has some to start from: a healing circle, a frost ray, an explosion, a call of the wolves and others, and copies of the ones in the table above, put together from the same pieces as yours. Only `spin` has none, because it is a blow with the weapon in the hand. Press one, change it and give its name to a hero in **First** or **Second**.

The middle of the window shows what the chosen one does: a hero who uses it again and again on two who only stand there, with its shape drawn on the floor, and each change at once. Turn it with the right button and the wheel, and `F` puts it as at first. It is silent.

**Try**, at the top, saves them and starts a court with enemies that keep coming, as a hero who has the chosen one and mana to use it again and again. Leave the match to go on changing it.

| Ability | Goes from | |
| --- | --- | --- |
| **Name**, **Text** and **Item** | | Up to 32 letters, one line of up to 120 that is read where the hero is chosen, and its picture |
| **Cost** | 0 to 1,000 | The mana that it takes |
| **Rest** | 0.3 to 120 | Seconds until it can be used again |
| **Prepare** | 0 to 5 | Seconds before it happens. The hero walks at half its pace meanwhile. A dodge breaks it off, and what it cost is lost |
| **Shape** | | Whom it reaches, and whether it takes the hero somewhere |
| **Particles** and **Sound** | | Of Minecraft. Without them, those of its shape |

| Shape | | Its values |
| --- | --- | --- |
| **Around** | All around the hero | **Radius** up to 8 |
| **Ahead** | In front, as a wide blow | **Range** up to 6 |
| **Line** | All along a line, up to a wall | **Range** up to 20, **Width** up to 6 |
| **Thrown** | What flies looks like **Throws item**. It hits one, or all around where it lands if it has a **Radius** | **How many** up to 9, **Range** up to 20, **Speed** 4 to 30 |
| **Pointer** | A circle where the pointer is. With **Stays** it remains there, and does its thing again each second | **Range** up to 12, **Radius** up to 8, **Stays** up to 20 |
| **Dash** | The hero runs, and reaches those in the way | **Range** up to 10, **Width** |
| **Leap** | The hero jumps, and reaches those around where it lands | **Range** up to 10, **Height** up to 4, **Radius** |
| **Blink** | The hero appears further ahead, also on the other side of a hole, and reaches those around | **Range** up to 10, **Radius** |

With **Back** a dash or a leap goes away from the pointer, and with **Safe** nothing hurts the hero on the way.

Press **+ Effect** for each thing that happens, up to 6. They happen in their order:

| Effect | |
| --- | --- |
| **Hurt** | Takes **Amount** of health from the enemies. It breaks barrels too |
| **Heal** | Gives **Amount** of health to the hero and to the companions that it reaches, or only to the hero with **Only me** |
| **Push**, **Pull** | Moves the enemies away or closer, some **Metres**. Not a boss |
| **Status** | An effect of Minecraft, of some **Level** and for some **Seconds**. A bad one, such as `slowness`, `poison` or `fire`, is for the enemies, and a good one, such as `strength` or `speed`, for the hero and the companions |
| **Stun** | The enemies stop and forget what they were about to do, for up to 5 **Seconds**. Not a boss |
| **Shield** | Stops the next **Amount** of hurt, for some **Seconds**. It is read next to the health |
| **Call** | Mobs that fight for the hero for up to 30 **Seconds**, and take **Amount** of health with each blow. Nobody attacks them. A hero has 3 at most. With **Agile** they [jump, climb and swim](#how-enemies-move) as their mob does |
| **Signal** | Goes out once each time that the ability is used, as the one of a button. A gate, a script, a scene or a **Goal** can wait for it. Only the levels where some hero has the ability hear it |

What an ability does counts as those of always: the improvements of the hero make it stronger and its rest shorter, enemies with a weakness against `abilities` take more, the difficulty says how much it heals, and with **Friendly fire** what hurts reaches the companions too, half as much. Where there is **No fighting** it only moves, heals and helps.

If yours has the name of one of the table above, the name means that one, and **Check** says it. If you delete or rename one, the heroes that had it have nothing on that button until you choose another, and **Check** says which ones they are. A game with abilities of its own is shared as any other, and whoever receives it needs this version or a newer one.

**Check** says when a name is there twice, when there is no such ability and when an item cannot be carried. A game of several levels has its heroes in each of them: a player goes on as the one with the same name, or as the first one where it is missing.

## Advancements

*advancement* of the *Logic* group gives one to every player when any signal of **On** goes out. It shows as those of Minecraft do, and each player keeps it on their own computer.

| Field | |
| --- | --- |
| **Title** and **Text** | Its name, up to 60 letters, and what to do for it, up to 160. A level has only one with each title |
| **Item** | The item of Minecraft on its frame |
| **Frame** | `task`, `goal` or `challenge`. The last one has its own sound |
| **After** | The title of the one before it in the tree. Empty, or with a title that is not there, it hangs from the game |
| **On** | The signals that give it. A script does it with `send "name"` |

They are in **Advancements**, in the menu and in the pause, on a page for each game, with those of all its levels that were played. While you try a level in the editor they show too, but nobody keeps them.

## Enemies and items of your own

Under **Mobs**, the palette has every mob of Minecraft. Those that fight, such as the zombie, the spider or the ravager, are enemies ready to play with, with a health, a speed and a blow that fit each one. The others, such as the cow, decorate.

Any other model can be one too: place it, and add **Enemy** or **Item**.

| Enemy | Goes from | |
| --- | --- | --- |
| **Health** | 1 to 10,000 | A blow of the player takes 20 |
| **Damage** | 0 to 1,000 | A player has 100 of health at first |
| **Speed** | 0 to 15 | Metres per second. The player runs at 5.5 |
| **Range** | 0.5 to 20 | How far it hits from, in metres |
| **Windup** | 0 to 10 | Seconds between the warning and the blow: the time to dodge |
| **Cooldown** | 0 to 10 | Seconds until the next blow. It is never shorter than the windup |
| **Coins** | 0 to 10,000 | What it drops |
| **Shoots**, **Boss** | yes or no | Throws bolts; has its health at the top of the screen |
| **Moves** | names with commas | Attacks besides its blow, for a boss: see below |
| **Ammo** | | The item of Minecraft that it shoots, such as `arrow`. Without one, a spark |
| **Holds** | | What it has in the hand, only to be seen: an item of Minecraft or of the game |
| **Drops**, **Chance** | 0 to 1 | Names of items with commas, and how many of each, such as `moon dust 3, bread`. With a **Chance** of 0.25 it leaves them one time of every four |
| **Angry** | | The signal that it sends once, when it has lost half of its health. Give it to **On** of others, and they come to help it |
| **Idle**, **Run**, **Attack**, **Death** | | Its animations. `<` and `>` choose them |
| **On**, **Signal** | | When it appears, and what it sends when it is defeated |

| Item | Goes from | |
| --- | --- | --- |
| **Coins**, **Potions**, **Health** | 0 | What it gives. Nobody carries more than 9 potions |
| **Item**, **Count** | 1 to 64 | An item of Minecraft or of the game, and how many. Click the box, write part of the name and choose it in the list. **Minecraft item** in the palette has one ready |
| **Radius** | 0.5 to 10 | How close to take it, in metres |
| **Again** | 1 to 3,600 | Seconds until it comes back. With 0 it never does |
| **On**, **Signal** | | When it appears, and what it sends when somebody takes it |

**Villagers** in the palette are one of each profession, and the **enchanting table** is among the pieces. `E` opens their windows once no enemy is left in their room.

| Merchant, Enchanter | Goes from | |
| --- | --- | --- |
| **Profession** | | What the villager trades with. Click the box to choose it |
| **Level** | 1 to 5 | A novice has little, and a master the best |
| **Sells** | | Items of the game that this villager sells too, with commas, each for its own **Price** |
| **Power** | 1 to 5 | How good the enchantments are, and how dear |
| **Seed** | | Another number, other offers |

The players see each of the **Moves** on the floor before it hits:

| | |
| --- | --- |
| `slam` | A circle around it |
| `sonic` | A line that goes through walls |
| `beam` | A line that follows the player until half a second before. Columns stop it |
| `charge` | It runs along a line, and is stunned when it ends, for longer against a wall |
| `fangs` | Fangs out of the floor, in a line or in rings around it |
| `volley` | Five shots at once, seven when it is angry |
| `breath` | Clouds that stay for some seconds |
| `darkness` | The players do not see far for a while |

Below half of its health, one with moves is faster. When a **Boss** with moves falls, the enemies in its room fall with it.

The front of a model has to look toward +Z. If yours does not, hang it from an empty enemy and turn it.

### How enemies move

An enemy has four values for the ways that are not flat. They are in **Enemy** and in the enemies of the game, and what you place from **Mobs** already has those of its mob.

| | Goes from | |
| --- | --- | --- |
| **Jump** | 0 to 4 | How high it jumps, in metres, up a ledge or over a gap. With 0 it never does |
| **Drop** | 0 to 12 | From how high it lets itself fall to follow somebody. With 0, only from where its feet take it |
| **Climbs** | | **Ladders**, also vines and scaffolding, **Walls**, which is any wall, or **Never** |
| **Water** | | It **Floats** at the surface, **Swims** after whoever dives, **Sinks** and walks on the bottom, or **Avoids** it |

Zombies jump a block and take ladders, spiders go up walls, drowned swim, slimes jump high, and golems neither jump nor climb. Those that fly do as always.

- With **Jump** and **Drop** at 0, **Ladders** and **Floats**, an enemy moves as all did before these values. Levels and games from before have that, and so do the dungeons that the game makes, the waves that call a mob by its name and **Summon**. So nothing that was already made gets harder. To use them in an old level, change the values, or place the enemy again.
- Before a jump it stops and bends for a third of a second, and after it, it stands for a moment. That is when to hit it.
- One with any of these values never walks into a hole or into lava, and only jumps where it comes down on something. A blow or a wind can still throw it there.
- They take turns at a ladder and at a gap. One that finds no way waits, and after some seconds it goes back to where it was. Those that shoot do so from wherever they see somebody.
- They neither jump nor step onto a **platform** that moves, but one that is already on it rides. When a gate opens or a bridge appears they find the new way within a moment. A box that somebody pushed is one more thing to jump on, or in the way. They know nothing of winds and jump pads.

**Check** says when an enemy that jumps, climbs or lets itself fall still never gets to where the players come into its room. It says nothing of one that shoots, which may be out of reach on purpose, nor of one that only walks.

## Bosses and enemies of your own

An **Enemy** of a level has one blow, and only that level has it. For one with several attacks, or that is in more than one level, press **Levels** and then, under **The game**, **Enemies**. The editor then shows the enemies in the place of the level, as it does with the [items](#weapons-and-items-of-your-own). Take one from the list on the left, such as `fighter`, `summoner` or `own boss`, place it anywhere and change its values. **Save** keeps them and **Back** returns to the level. What changes there changes in all the levels.

In a level, they are under **My enemies** in the palette. One that is placed only has its **Kind**, **On** and **Signal**: the rest is in its kind.

| Game enemy | Goes from | |
| --- | --- | --- |
| **Name** | 32 letters | What the players read, and how the rest of the game finds it |
| **Look**, **Size** | 0.2 to 5 | A mob of Minecraft or a model of yours |
| **Health** | 1 to 10,000 | A blow of the player takes 20 |
| **Speed** | 0 to 10 | Metres per second. The player runs at 5.5 |
| **Boss** | yes or no | Has its health at the top of the screen |
| **Width**, **Height** | 0 to 6 and 10 | The room that it takes, in metres. With 0, that of its model |
| **Holds** | | What it has in the hand, only to be seen |
| **Armor** | 0 to 30 | Each point stops 2 % of what hurts it |
| **Coins**, **Drops**, **Chance** | | What it leaves, as any other enemy. **Drops** takes your items too |
| **Jump**, **Drop**, **Climbs**, **Water** | | [How it moves](#how-enemies-move) |

**Attacks.** **+ Move** gives it one more, up to 12. Click one to see its values. Each one has only those that it uses:

| **Kind** | |
| --- | --- |
| **Blow** | At whoever is in front |
| **Slam** | A circle around it, as wide as its **Range** |
| **Leap** | It jumps to where the player was, and hits all that is in the **Radius** |
| **Charge** | It runs along a line, and is stunned when it ends, for longer against a wall |
| **Shot**, **Volley** | One shot, or several in a fan. **Ammo** is the item that flies |
| **Ring** | Shots to all sides |
| **Circles** | Circles on the floor, under the players and around them, which hit a moment later |
| **Sonic**, **Beam** | A line that goes through walls, or one that follows the player and that columns stop |
| **Fangs**, **Breath** | Fangs out of the floor, or clouds that stay for some seconds |
| **Darkness** | The players do not see far for a while |
| **Summon** | Others come: `minion`, `warrior`, `mage` or another enemy of yours, by its name in **Calls** |
| **Heal**, **Shield** | Gives **Health** back to itself and to the enemies in its **Range**, or lets only 40 % of what hurts them through for some **Seconds** |

| Of an attack | Goes from | |
| --- | --- | --- |
| **Damage** | 0 to 1,000 | A player has 100 of health at first |
| **Windup** | 0.3 to 10 | Seconds in which it is seen before it hits: the time to dodge. The large attacks take 0.5 at least |
| **Rest** | 0.3 to 60 | Seconds from there to its next attack |
| **Range** | up to 20 | From how far it uses it, in metres |
| **How many** | | Shots, circles, or enemies that come at once: up to 9 in a **Volley**, 24 in a **Ring**, 8 **Circles** and 4 that come |
| **Limit** | 1 to 8 | How many of those that it called may be there at once, or how many times it heals or shields |
| **Effect** | | Left on whoever is hit, such as `poison`, for some **Seconds** |
| **Since phase**, **Until phase** | 0 to 5 | When it has the attack. With 0 in both, always |

The enemies that come leave nothing, call nobody and send no signal. They fall with the **Boss** that called them. In a whole match there are never more than 40 of them.

**Phases.** **+ Phase** adds one, up to 5. A phase begins when the health of the enemy is **Below** that part: 0.5 is half of it. From then on its **Speed** is that many times the usual one, it says its **Text** to the players and it sends its **Signal**, which can open a door or start a script. An attack with 1 in **Since phase** is only used once the first phase begins, and one with 1 in **Until phase** is not used any more. The signals go out even when a single blow takes it through several phases.

**Weaknesses.** **+ Weakness** says how much of something it takes: 2 is twice as much, 0.5 is half, and 0 is nothing. It may be against `blows`, `shots`, `abilities` or an effect such as `fire`. Nobody is safe from `blows`: they always take 0.1 at least.

**A first boss.**

1. Press **Levels** and then **Enemies**, choose `own boss` and place it. It has two phases already.
2. Call it `Iron Widow` and choose a spider as its **Look**.
3. Press **+ Move**, choose **Summon**, write `minion` in **Calls** and 2 in **Since phase**.
4. Open the first phase, write what it says in **Text** and `the widow is angry` in **Signal**.
5. Press **Check**, **Save** and **Back**. Look for `Iron Widow` in the palette, place it and press **Play**.

**Names.** Capitals and signs do not count, as with the items. Another name for an enemy does not change where the old one is written, and an enemy of a level whose kind is no longer there is not in the match: **Check** finds those places. It also finds attacks and phases that never come, names that are there twice, numbers that are not possible and models that are missing. A [script](SCRIPTING.md) makes them by name with `spawn`, and a [task](#tasks) can ask to defeat them.

## Weapons and items of your own

Press **Levels** and then, under **The game**, **Items**. The editor then shows the items in the place of the level. Take one from the list on the left, such as `sword` or `food`, place it anywhere and change its values. **Save** keeps them and **Back** returns to the level. They are of the game and not of a level: what changes there changes in all its levels.

In a level, your items are under **My items** in the palette, ready to leave on the floor.

| Game item | Goes from | |
| --- | --- | --- |
| **Name**, **Text** | 32 and 160 letters | What the players read, in the language in which you write it. The rest of the game finds the item by its name |
| **Kind** | | `melee`, `ranged`, `thrown`, `food`, `drink`, `worn` or `key`. Only the values of its kind are shown |
| **Look** | | The item of Minecraft that is its picture, and how it looks |
| **Model**, **Size** | 0.1 to 4 | One of your [models](#your-own-models) for the hand, the floor and the air, with the front toward +Z, and the metres of its longest side. The picture in the bag is always the one of **Look** |
| **Rarity**, **Price** | 0 to 10,000 | The colour of its name, and the coins that a villager asks. It is sold for less |
| **Stack** | 1 to 64 | How many fit in one slot. Weapons and clothes go one by one |

| For weapons, and for what is thrown | Goes from | |
| --- | --- | --- |
| **Damage**, **Push** | 0 to 1,000 and 0 to 30 | What it takes, and how hard it pushes who is hit |
| **Speed** | 0.2 to 5 | Blows, shots or throws in each second |
| **Reach**, **Arc** | 0.5 to 8 and 10 to 360 | For `melee`: metres, and degrees of what is in front. With 360 it hits all around |
| **Projectile** | | For `ranged`: what flies, an item of Minecraft or a model of yours |
| **Flies**, **Radius** | 2 to 30 and 0 to 8 | Metres in each second, and how far around it hits where it falls. With 0, only what it touches |
| **Spread** | 0 to 90 | For `ranged`: degrees that a shot may go to a side |
| **Ammo**, **Cost** | 0 to 1,000 | For `ranged`: the item that each shot takes from the bag, and the mana. Without them it shoots without end |
| **Effect**, **Level**, **Seconds** | 1 to 5, and 0.5 to 600 | What it leaves on who is hit: fire, freezing, slowness, weakness, poison or wither |

| For the others | Goes from | |
| --- | --- | --- |
| **Health**, **Mana** | -1,000 to 1,000 and 0 to 1,000 | What `food` and `drink` give. For `worn`, the health that is added while it is on |
| **Effect** | | For `food` and `drink`, any effect that a potion may have |
| **Slot**, **Armor**, **Pace** | 0 to 30, and 0.5 to 2 | For `worn`: where it goes, how much it protects, and how fast its owner walks next to the usual |
| **Signal**, **Near**, **Spent** | | For `key`: the signal that it sends when it is used. With the name of an object in **Near** it only works next to it, and with **Spent** it is used up |

What an item says is what it does: the improvements of the hero, the effects and the enchantments count on top, as with the others.

**Where they work.** Write the name of the item:

- in **Item** of something on the floor, and in **Holds**, **Drops** and **Ammo** of an enemy;
- in **Gives** of the chest, with commas and how many of each, next to what it always has;
- in **Carries** of a kind of hero, and in **Sells** of a villager;
- in a [script](SCRIPTING.md): `give`, `drop`, `has` and `take`.

A key sends its **Signal** as a button would, so a gate or a **Goal** can wait for it.

**Names.** Capitals and signs do not count: `Moon Hammer` and `moon_hammer` are the same one. If yours has the name of an item of Minecraft, the name means yours, and `minecraft:bread` the other. Another name for an item does not change where the old one is written: **Check** finds those places, and also names that are there twice, numbers that are not possible and models that are missing. An item that somebody has in the bag of a save and that is no longer in the game disappears from the bag, and comes back if the item does.

**Enchanting.** With **Enchants**, the table takes `melee` weapons for the enchantments of swords, `ranged` ones for those of bows, and what is `worn` and protects for those of armour. It takes nothing else.

The collection of the players has a tab for the items of each game, which only that game fills. The statistics and the collection of Crystal Depths do not count them.

## Your own models

Put `.blocks`, `.glb`, `.gltf`, `.obj`, `.bbmodel`, `.mimodel` or `.miobject` files in the folder `models` of the game. [Models and animations from your tools](IMPORTING.md) says how to bring them from Blockbench, Blender and Mine-imator. They show up under **My models**. The names may have letters, digits, `_`, `-` and `.`, without spaces. A model that the level already uses changes when you start Minecraft again.

The folder of a new game is `blockgine/games/<name>`, inside the Minecraft folder. The one of the first game is `blockgine/project`.

**+ Collider** makes a solid box of the size of the model, so that nobody walks through it.

### What a model may bring

A `.glb` or `.gltf` file may have a skeleton, animations, shape keys and materials with these images, in PNG or JPEG. Each pixel counts, with ray tracing and without it:

| Image | What it does |
| --- | --- |
| Base colour | The colour, times the one of the material |
| Metallic-roughness | How rough it is in the green, and how much of it is metal in the blue, times the numbers of the material |
| Occlusion | How much light from everywhere reaches it, in the red, with the strength of the material. Lamps and the sun do not look at it. Only glTF has it. It may be the same image as the one above, which is the cheapest |
| Normal | Bumps that are not in the shape, with the *Scale* of the material. If the file brings no tangents, the engine works them out |
| Emissive | Light of its own, times the emissive colour of the material. It is seen in the dark, but it does not light what is around it: put a light there |

A normal map has its green up, as glTF and Blender do. If the bumps look sunk, it is one for DirectX: turn its green around. Only the colour can be of 8192 pixels on a side. The others reach 4096, and all of those of a model together, four of that size. One that is larger, or that cannot be read, is left out with a warning, and the rest of the model is seen. *Roughness* and *Metallic* of the object in the editor win over the image.

In a `.bbmodel` file, put the textures in a material of Blockbench, with their channels *Color*, *Normal* and *MER*. Height images are not used.

**Heavy models.** From 2,000 triangles on, the engine makes coarser versions of a model while it loads, and shows the one whose difference is less than a pixel. So a statue of 100,000 triangles costs little from far away, and you do not have to make those versions. Models of pixel art stay as they are. Heavy models still take memory and time to load: 20,000 triangles are plenty for almost anything.

## Blocks of Minecraft

The group **Blocks** at the end of the palette has every block of Minecraft, with its name in the language of the game: write part of it in the search. One block is one metre. Those to stand on come with their solid box; plants, carpets and torches do not. They look as in the Minecraft of each player, with its resource packs.

## Building with blocks

**Build**, or the key `B`, turns the editor into a builder. All the blocks of Minecraft are on the left, with **Search**, and the nine at hand are at the bottom: `1` to `9` choose one, and a click on the left puts another block in its place. The first block makes an object with the name `Blocks`, which holds all of them. It moves like any other object, but it neither turns nor grows.

| | |
| --- | --- |
| Click | Place a block against the side under the pointer. Hold and drag for several |
| Right click, or `Shift` and click | Break. With `Shift` you can drag too |
| Middle click | Take the block under the pointer |
| Drag with the right or the middle button | Turn or move the camera, as always |

Stairs, doors, trunks and torches take the state that Minecraft would give them, by the side that you touch and the way that you look. Fences, walls and panes join by themselves. Where there is no block yet you build on a flat layer: **Layer**, or the keys `Q` and `E`, puts it lower or higher, and with **Only this layer** you build in it even behind other blocks.

The tools are on the right:

- **Place blocks** builds with the **Brush**, which is how many blocks wide it is. **Line** goes straight from one end to the other.
- **Box** fills from corner to corner, and **Height** says how many layers. With `Shift` it digs.
- **Paint** changes the blocks that you drag over for the chosen one, such as the floor of a room. **Replace** changes all those like the one that you click. Stairs become other stairs and keep their side.
- **Region** marks from corner to corner, and **Top** and **Bottom** make it higher or lower. Then you can copy it with `Ctrl+C`, empty it with `Delete`, fill it, turn it with `R` or see it in a mirror with `M`. **Replace** then stays inside it. `Ctrl+V` puts the copy under the pointer until `Esc`, and it can be turned before each click.

Everything from the press of the button to its release is one step of **Undo**. `Esc` leaves the region, and then the building.

**Your own buildings.** Drop a file on the window of the editor and it goes with the pointer like a copy. Structure blocks save `.nbt` files, in the folder `generated` of the world, and building mods save `.schem` ones. Chests come empty, and mobs and pictures stay behind. The editor says which blocks your Minecraft does not have; they stay in the level with their name.

Blocks are solid as in Minecraft: heroes walk up slabs and stairs but not whole blocks, plants and carpets do not stop them, and steps sound like the block under the feet. A grid reaches 512 blocks from its object to each side. A click changes a grid of 100,000 blocks at once, and only what is close to the camera is drawn.

## Models made of blocks

A `.blocks` file is a text that says which blocks and items make a model. Nothing of Minecraft goes in it, so it can be shared:

```json
{
  "parts": [
    {"name": "wall", "blocks": [
      {"mix": [{"id": "stone_bricks", "weight": 5}, {"id": "cracked_stone_bricks"}], "at": [-2, 0, -0.5], "size": [1, 3, 1]},
      {"id": "deepslate_tiles", "at": [-2, 3, -0.5], "size": [4, 1, 1]}
    ]},
    {"name": "door", "parent": "wall", "pivot": [-1, 0, 0], "blocks": [
      {"id": "oak_door", "state": "half=lower,facing=south", "at": [-1, 0, -0.1]},
      {"id": "oak_door", "state": "half=upper,facing=south", "at": [-1, 1, -0.1]}
    ]}
  ],
  "clips": [{"name": "swing", "part": "door", "seconds": 4, "turn": 90}]
}
```

A model of a single part can have only `"blocks"`. Each part turns around its `pivot`, and its `parent` comes before it. What a block can say:

| | |
| --- | --- |
| `id`, `state` | The block and its properties, as in Minecraft |
| `item` | An item instead of a block, such as `"trial_key"` |
| `mix` | Several of them, with a `weight` each. The place of each block decides which one it is |
| `at` | The corner with the lowest X, Y and Z, in metres |
| `size` | How many along X, Y and Z |
| `scale`, `turn` | The size of each one, and its degrees around X, Y and Z |
| `glow`, `tint` | From 0 to 1, and a colour such as `"F82423"` |
| `piece` | `"lid"` or `"base"` of a chest |
| `hide` | Faces that nobody sees, such as `["down"]` |

A clip turns a part `turn` degrees around the vertical, and lifts it `rise` metres and back.

## Scenes

A scene takes the camera for some seconds: it shows a gate that opens, or somebody who has something to say.

1. In **Pieces**, click **scene** and place it near what it shows. It comes with two camera points. Then press **Edit scene**.
2. The lower part is the time line, with a line for each kind of step. Drag over the numbers to see the scene at any moment, and press **Play scene** or `Space` to see all of it.
3. Look at your level from where you want the camera, as always in the editor, and press **+ Camera**: that view is a new point of the way. Another one at the same moment goes two seconds after the last. **Take this view** changes the point that is chosen, and **See from here** takes you to it.
4. Add the other steps with their buttons, at the time of the line. Drag them along it, and drag the end of a text or a fade to make it longer. **Earlier** and **Later** change a step with the one next to it.

| Step | What it does |
| --- | --- |
| **Camera** | The camera is there at that time, and goes from one point to the next on a smooth way. **Field of view** is how much it sees. **It comes** says how: **Evenly**, **Smoothly**, **Slow start**, **Slow end**, or **At once**, which cuts. Two points in the same place are a stop |
| **Text** | Somebody speaks, letter by letter, for some **Seconds**. **Said by** is a name, or the one of a mob of Minecraft, such as `iron_golem`, which then is in the language of each player. **Picture** is any item. Both may be empty |
| **Fade** | It gets black, or can be seen again, in some **Seconds** |
| **Sound** | A sound of the game or of Minecraft |
| **Signal** | Sends its signals at that moment |

**The scene itself**, at the top of the list, has the signals. Any of **On** starts it: `start` for the beginning of the level, or the signal of a trigger. **At end** goes out when it is over. A scene without **On** waits for a [script](SCRIPTING.md). The points belong to the object: when it moves or turns, its scene goes with it. Without camera points the camera of the game stays, and there are only the words.

While a scene is on:

- Everybody sees the same at the same time, also who comes in the middle. The heroes stand still and nothing can hurt them. Enemies, arrows, traps, timers and scripts wait, and so does the time of the match. Platforms and gates go on, so a scene can show a gate that opens.
- Signals of the scene go out on time. What a script does when it hears them comes after the end. A second scene that begins meanwhile comes next.
- `E` skips it. With several players, more than half of them have to press it: both of two, two of three, three of four. Who has lost the connection does not count.
- A scene that is skipped still sends each of its signals once, in their order, and then the ones of **At end**. So a gate can always wait for a scene.
- Walls and roofs do not open, with rays or without them. What is in front of the camera is seen, so choose points with nothing before them. **Check** says when a point is inside something.
- With **Once**, each saved game sees it one time. When the players lose and begin again, it only sends its signals. The game remembers it by the name of its object.

## People and tasks

Somebody of your level can speak with the player and ask for something. What they ask for is a task, and it goes on from one level to the next of the same game.

### A whole example

Old Tom has something in his cellar. In a level with two rooms:

1. In **Logic**, click **somebody to talk to** and place him in the first room. Call the object `Old Tom`. He is a villager, and any other model does too. Then place three silverfish of **Mobs** in the second room.
2. Press **Levels**, and there **Tasks**. Press **+ Task** and give it the **Name** `cellar`, the **Title** `Noises in the cellar` and 20 **Coins**. Choose its first step: the **Kind** is **Defeat enemies**, the **Enemy** `silverfish`, **How many** 3, and the **Text** is what the player reads: `Clear the cellar of Old Tom`.
3. Press **+ Step**. This one is **Talk to somebody**, the **Person** is `Old Tom`, and the text `Go back to Old Tom`. Press **Save** and **Back**.
4. Select Old Tom and press **Edit conversation**. Write his **Name**, and choose the first line. It has **Begins** on. The text is `Something is moving in my cellar. Would you have a look?`, with two answers: `I will` and `Not now`. The second one ends the conversation.
5. The first answer goes to another line: press **New line** under it, and write `Take care. They bite.` There press **+ Deed**, choose **Begin a task** and the task `cellar`.
6. **+ New line**: `They are still there. I can hear them.` Turn on **Begins**, press **+ Condition** and choose **Task begun** and `cellar`.
7. **+ New line**: `So quiet! Here, you have earned it.` It begins too, and its condition is **Task at a step**, `cellar`, step 2.
8. **+ New line**: `I sleep like a stone now.` It begins, if **Task done**, `cellar`.
9. A conversation begins with the first line of the list that has **Begins** and whose conditions hold. The first line of Old Tom has none, so it has to be the last one of those: choose the other three and press **Earlier** until the order is step 2, done, begun, and then the first one.
10. Press **Check**, and **Play**. Old Tom has a `!` over the head. Walk up to him and press `E`.

### Conversations

The boxes are the lines, from the first words on the left to the last ones on the right, and a string goes from each answer to what comes then. In red are the lines that nobody gets to and the answers that go nowhere. Drag to move the drawing, click a box to change it. All of it can be undone, with `Ctrl+Z` as always.

- A line has up to four answers. One without text shows as *Go on*, or *Goodbye* when it ends. A line without answers ends the conversation.
- An answer to a line whose conditions do not hold is not offered. So a line with the condition **Has an item** is one that only who has it can choose.
- Items are those of Minecraft and the [ones of your own](#weapons-and-items-of-your-own), by their name. What a player wears is not counted nor taken.
- **Not so** turns a condition round. All the conditions of a line have to hold.
- What happens in a line happens when it is said. **Send a signal** opens gates and starts scripts, as any other signal. **Give coins** with a number below 0 takes them.
- A line that takes something is only offered to who has all of it, and gives and takes once for each player. With **Each time** it does so always: that is a little shop.
- **Already heard** is about the lines of the same person, by their number.

### Tasks

| Step | It is done when |
| --- | --- |
| **Wait for a signal** | the signal went out so many times |
| **Defeat enemies** | so many of that kind fell: a mob of Minecraft, `minion`, `warrior`, `mage`, `golem`, or the name of an enemy of yours. Without a name any of them counts |
| **Bring items** | a player talks to the person in **To** with so many of them, who keeps them. Without a person it is enough that one player has them |
| **Reach a place** | a player is in the zone or the room with that name, or three metres from any other object |
| **Talk to somebody** | a player talks to them |

A task begins with a conversation, with a [script](SCRIPTING.md) or with any of the signals in **Begins on**. When its last step is done, each player who is there gets the coins and the item, and its **Signal** goes out. The person of a step may be in another level. The one of now is under the map, and `J` or the pause open the window with all of them.

A `!` over somebody says that there is something new to hear, and a `?` that a task asks for them. The map has them too.

### With several players

- The computer that opened the match decides everything: what is offered, who is near enough and what is given.
- A conversation is of one player and stops nobody. The others go on, enemies too, and several may talk to the same person at once. It ends when the player walks away or falls. Alone, the match waits while you talk, as it does in the pause.
- What was heard, given and got is of each player. The tasks are of the whole team: any of them can do a step, and all get the reward.
- Who comes later finds the tasks as they are. A match that is saved keeps the tasks and what each player heard, but not a conversation in the middle: it begins again.

## Pieces

Select several objects with `Shift`, press `Ctrl+G` to group them, and then **Save as piece**. The piece stays under **My pieces**, for all the levels of the game. Signals that only talk inside the piece get a new name in each copy, so two doors with a button do not open each other.

**Hangs from** ties an object to another, by its name or its number. It then goes wherever the other one goes.

A piece is a copy: once it is placed, it has nothing to do with the others. For something that you may want to change later in all the places where it is, make a blueprint.

## Blueprints

Select several objects, or a group, write a name next to **Blueprint** and press **Make blueprint**. What was selected becomes the first one of it, and it stays under **My blueprints** in the palette, for all the levels of the game. Place it as many times as you want.

**Edit blueprint**, with a placed one selected, opens the blueprint in the place of the level. **Save** there changes all of them, in every level of the game, and **Back** returns to the level. Whatever you add there becomes part of it.

A placed one is a single object in the level. The first click takes all of it, and another click takes the part under the pointer. A placed one, and each of its parts, may have its own place, turn and values, and those stay when the blueprint changes. All the rest follows the blueprint.

- **As in the blueprint** takes away what is different in a part, or in the whole placed one. The button is only there when something is.
- **Cut loose** leaves only its objects, which no longer follow the blueprint. The blueprints that were placed inside of it still follow theirs.
- Components are added and taken out in the blueprint, and so are parts. The blocks of a blueprint are built in it too.
- A blueprint may have others in it, up to 8 deep, but never itself.
- `Ctrl+Z` in the level undoes what you did in the level. It does not bring back an older blueprint: that has its own undo while it is open.

**Signals are private.** Each placed one has its own, so a button opens the gate of its own copy and no other. In the level they are seen with the number of the placed one, such as `open @41`, and an object of the level can use that name to talk with that copy only. The same goes for its scripts and its scenes, and a teleporter or a script that looks for a name finds first the object of its own copy.

A signal that something else in the level already used when you made the blueprint is shared: it has the same name everywhere. To change that, edit the blueprint and select its first object, the one from which the others hang. It lists the signals with **Yes** for the shared ones. Those of the game, `start` and `room 0 cleared`, are always shared.

A script that puts the name of a signal together while it runs, as in `send "door " + number`, sends just that name, which is not private. **Check** tells you.

The files are in the folder `blueprints` of the game. To remove one, delete its file. A level that still has it opens in the editor, keeps its place and says so in **Check**, but it cannot be played until the file is back or the object is deleted. The name of the file is the name of the blueprint, so do not change it once it is placed.

## Ramps

Place a **ramp** from the palette: it goes up three metres in four. **Turn** it, or change its **Tilt X** to make it steeper or flatter.

Any solid box can lean. Switch on **Lean** in its **Collider**, and the box turns with its object in every direction. **+ Collider** on an object that is tilted has it on already.

- Up to 45 degrees heroes and enemies walk up and down and stand still. On anything steeper they slide down.
- Enemies and **Check** know the way over ramps.
- What moves, with a **Mover** or on something that has one, leans too, also while it turns, and carries who stands on it. Zones and blocks do not lean.

## Water, wind and boxes

The palette has them ready under **Logic**. Each one shows its box when it is selected, with a green arrow towards where it takes whoever is in it. They work for enemies, items and what is thrown as they do for heroes.

**Water and lava.** Place **water** or **lava** and give its **Width**, **Height** and **Depth**. An object without a floor at its place, such as a pit, holds it as well as any.

- Heroes swim at the surface and are slower. They get out on an edge that is up to 65 centimetres over it. While they hold `B` they dive, and with a gamepad, while they hold the button of the dodge.
- Under water there is air for 15 seconds, with the bubbles of Minecraft over the bar. After that it hurts.
- Water puts out the fire of whoever gets in. Lava burns, and takes **Damage** each half second: 15 when nothing else is written.
- **Current x**, **Current y** and **Current z** are metres per second. A hero swims at 3.3, so nobody gets anywhere against more than that.
- Items and boxes float, unless a box **Sinks**. Enemies swim after the players unless [their **Water**](#how-enemies-move) says something else, and do not walk into lava.
- **On** and **Off** are signals that fill and empty it, all at once. With a **Mover**, or on something that has one, it goes up and down like the sea.

**Blocks.** Water, lava, ladders, vines and scaffolding of [the builder](#building-with-blocks) work as they look when the object with the blocks has **Swim and climb**. New ones have it. In levels from before they are only a picture until you switch it on, and **Check** tells you. Walk against a ladder to climb it, and away from it to come down. The **ladder** of the palette is one of these.

**Wind.** Place **wind** and write **Push x**, **Push y** and **Push z** in metres per second. Any **Push y** over 0 carries heroes up to the top of the box, that fast. **Sprite** is the particle that shows it, and without a name nobody sees it.

**Jump pads.** A **jump pad** has **Pad**: it throws whoever steps on it once, at that speed. A **Push y** of 13 is a jump of 3.4 metres, and 18 one of 6.5. **Push x** and **Push z** throw to a side, until the floor, water or a wall stops them.

**Boxes.** A **box to push** moves when somebody walks against it, at its **Speed**.

- It falls, stops at walls, at other boxes and at whoever is behind it, and it is carried by platforms. Its **Width** is also its depth. It never turns.
- It holds a button down. Any **Trigger** without **Use** hears a box as it hears a player, so with **Leave** a gate closes when the box goes.
- **Reset** is a signal that takes it back to where it was, for when a player leaves it in a corner. While somebody is in its place it waits. **Then** is sent when it is back. One that falls out of the level comes back by itself.
- Models, lights and particles that hang from it go with it. Zones and solid boxes do not, and **Check** says so.

Recipes:

- **A box on a button.** Place a **button**, and write **Leave** of its trigger in **Off** of the gate too. Place a box, and a second button with **Use** whose signal is in **Reset** of the box.
- **A room that fills.** Place **water** as large as the room, hang it from an object with a **Mover**, and move it up from under the floor. The players rise with it to a ledge.
- **A bridge of wind.** Two walls, a **wind** between them that a lever turns on, and lava below.

**Check** knows how to swim, climb and fly over pads and winds, always in favour of the players: lava does not stop them. It also says when:

- the only way to something is under water for longer than the 15 seconds of air, even swimming and dodging without a rest;
- no box can be pushed onto a button that has to stay down, or neither a player nor a box gets onto it;
- a box that a button needs can be pushed into a corner from where it never gets there again, and has no signal in **Reset**.

It only says so when it is sure. Boxes that winds, pads or slopes move, that lie on each other or that a script touches it does not follow: if something is out of reach there, it says that you should play the level.

## The sky

A level has the light that it always had until you place **sky**, of the group **Effects**. Where it is does not matter, and one is enough: **Check** says when there are more.

| Sky | |
| --- | --- |
| **Hour** | From 0 to 24. The sun comes up at 6, is at its highest at 12 and goes down at 18. Drag it and the view of the editor follows |
| **Day minutes** | How long a whole day takes. With 0 the hour stays |
| **Weather** | `clear`, `rain`, `storm` or `snow` |
| **Wind** | How much leaves, grass, flowers and crops move, and how much the rain leans, from 0 to 1 |
| **Clouds** | Without them the sky is bare |
| **Dawn** and **Dusk** | Signals that go out when the sun comes up and when it goes down |

- The sun, the moon with its phases, the stars, the shadows, the fog and what water and metal reflect follow the hour.
- Nothing falls under a roof, whatever it is made of. A roof that moves takes the dry place with it.
- **At night** of a **Light** lights it by itself when it gets dark, also under a storm. In a level without a sky it is always on.
- Lightning gives light and thunder, and hurts nobody.
- **sky change** waits for the signal of **On** and goes to another **Weather**, to the hour of **To hour**, or both, in as many **Seconds** as you say. Time only goes forward: from 20 to 7 the night passes. An empty weather, or an hour below 0, stays as it is.
- A script does the same with `sethour` and `setweather`.
- All the players of a match see the same sky, also who comes in late, and a saved level keeps it.
- Each player can turn off the wind in the plants and the flashes of lightning, in **Options** and **Accessibility**.

With ray tracing the plants stand still. Where the graphics card cannot keep up, less rain and snow is drawn, and the clouds stop darkening the floor.

Recipes:

- **Lamps of a street.** Place a **sky** with 20 in **Day minutes**, and switch on **At night** in each light.
- **They come at night.** Write `night` in **Dusk** of the sky and the same name in **On** of the enemies.
- **The storm ends with the boss.** Place a **sky** with `storm`, and a **sky change** with the signal of the boss in **On** and `clear` in **Weather**.

## Several levels

**Levels** has the list of the levels of the game at the top, and the camera goes to the start of the one that you open. **New level** makes one with as many empty rooms as **Rooms** says, from 1 to 20, and **Copy level** starts from the one that is open. Players go through them one after another, `dungeon` first and then by name, and keep their coins, their sword and their upgrades.

To remove a level, delete its file in the folder `scenes` of the game.

You can move, add and delete doors: each one divides the row of rooms where it stands. Doors have to be at least 4 metres apart.

### Levels of any shape

A level does not have to be a row. **New free level** starts one with a room to begin, a room with the altar and a door between them. The coloured boxes are the rooms, each one with its number.

1. In **Pieces**, click **room** and place it. It is a box, and the object is in the middle of its floor: **Width**, **Height** and **Depth** give it its size, and **Position Y** puts it on another floor.
2. **Order** is its number. The players start in 0, and the goal is in the highest one. The others are in any order. Several boxes with the same number are one room, so it can have the shape of an L.
3. Build its floor and its walls. The box is only a mark: it stops nobody.
4. Place a **door** where two rooms meet, and turn it across the way with **Turn**. It joins the two rooms at its sides, wherever they are.

A door opens when one of its two rooms is empty of enemies and somebody has been there. So a room may have several doors, and one that leads to a treasure is optional: the level can be finished without it. The signals are the same, `room 3 cleared` for the room of number 3.

What is outside all the boxes belongs to the closest room. Whoever falls 12 metres under the floor of a room comes back at the door of the newest room. Make each box as high as its room, because the camera leaves out what is over it to show the hero inside.

As soon as a level has one of these boxes, it has only the rooms that they say. **Check** says when a number is missing, when two rooms are in the same place, when a door joins nothing and when an enemy is outside.

### Examples of other games

A level does not have to be a dungeon either. In **Levels**, under **Start from**, the arrows of **Example** choose one of five small levels that are complete, and **Start from this example** makes a new level like it, to play it and to change it:

- **Last stand**: four waves in a court at dusk, seen from above. The players carry a bow, and the waves call more of the two enemies that are there, by their name.
- **The long run**: a race with four checkpoints against the clock, with the camera behind the hero. The players jump, and nobody fights.
- **Up the cliff**: ledges, gaps and a raft that moves, seen from the side.
- **Two banners**: two teams, two camps and a flag in each one. It is for two players or more, and the first team with three flags wins.
- **Nowhere to hide**: an island with a tower, a gap and water around it, and enemies that [get everywhere](#how-enemies-move): husks that jump, drowned that swim and spiders that climb the walls. The players hold out for 40 seconds.
- **Stars above the clouds**: islands around nothing, with long and slow jumps and ten stars to gather. There are three hearts and nothing to fight or to carry, because it brings [rules](#rules-of-the-game) of its own. They are for the whole game, so it asks first: press the button again.

Each one has a sky and a [goal](#goal) that you can look at to see how it is done. When you build walls for a level with a [jump](#jumping), make them higher than the jump, or the players walk over them.

### Levels that the game makes

**Generate level** makes a whole dungeon to start from, with rooms on several floors, keys, traps, treasures and a boss. The button over it chooses what kind of place it is: lush caves, ice caves, a desert temple, an ocean monument, a nether fortress, a bastion, an ancient city or the End. **Seed** may be a number or any text, and the same one always gives the same dungeon. Without one, each is another. All of it can be changed, like any other level: the blocks are one object, **Blocks**, with the component **Scenery**, whose **Theme** decides the light, the fog, the doors and the music. They are too large for **Check** to look at all the ways on foot, so walk through yours after you change it.

The dungeons under the first one of Crystal Depths are made in the same way, from the seed of the game and the depth.

## Other languages

What you write is shown as you wrote it, unless the game has a translation.

1. Choose the language to translate to, with the button of the globe in the main menu.
2. Press **My games**, choose the game and press **Translate**. It writes the file `lang/<code>.json` of your game, such as `lang/es.json`, with each of its texts: levels, people, tasks, scenes, messages, items, advancements, kinds of hero, bosses with what they say, and what a script shows between quotes.
3. Open the file with any text editor and write each translation between the empty quotes, after the text it belongs to.

```json
{
  "The gate is open": "La reja está abierta",
  "Find {0} keys": "Encuentra {0} llaves"
}
```

A text that is still empty is shown as you wrote it. What is between braces has to stay the same. Pressing **Translate** again adds the texts that are new and keeps the rest. The translations travel in the shared file and to those who join a match, and everybody reads the game in their own language. The codes are `de`, `es`, `fr`, `ja`, `pt_br` and `zh_cn`, and `en` for a game that is not written in English: write that file by hand, with the same form.

A text that the engine has too, such as `Goodbye`, always has the translation of the engine.

## Look of the game

The HUD is what the players see over a level: the health, the coins, the slots at hand. The title is what opens with the button **Play** of your game. To have your own, press **Own look** in **My games**, or **Screens of the game** in the tab **Levels** of the editor.

1. Choose **HUD** or **Title** and press **Start from the normal one**.
2. Click something in the window to choose it, and drag it to move it. The yellow squares change its size, and the panel at the right has its text, its colours and its picture of Minecraft.
3. Under **Add** there are texts, buttons, bars and pictures. For a bar, choose in **Shows** what fills it. For a button, choose in **When pressed** what it does.
4. Go through the windows and the moments of the match with the arrows at the top, and read the **Warnings**: a player with a small window has less room than you.
5. Press **Try it** to play with it, and **Save**.

[SCREENS.md](SCREENS.md) has all the rest: the keys, the values that a screen can show and the form of the files, which Lienzo UI can open too.

## Check

**Check** first lists what stops the level from starting or being won, under **The level does not work:**, and then what may be a mistake, under **Perhaps a mistake:**. It also walks the level from the start and says what the players cannot reach. It knows the [kinds of goal](#other-kinds-of-goal) too: waves without a place to come from, more to collect than there is, or a race that nobody can run in its time. For a signal that nobody sends or nobody waits for, it says which one was probably meant.

It assumes that they get through when it is not sure, and on very large levels it gives up and tells you so. So play it to the end before sharing it.

## Playing with others

**Play co-op** in the editor, or **Host co-op** in the levels of **My games**, opens your computer to others. Press Escape and **Copy invitation**, and send it to them: it is the address of your computer and a secret, in one line. They press **Co-op** in the main menu, paste it and press **Join**. The level and your models reach them by themselves. What travels is encrypted, and nobody gets in without the invitation. [CO-OP.md](CO-OP.md) explains how to play from outside your home, and what is protected and what is not.

## Sharing

**Share** writes one file with the levels, pieces, blueprints, items, enemies, tasks, rules, translations, models and look of the game. Your saves are not in it. Sharing again replaces the file. A game that somebody installs is always a new copy: it never writes over another.

| A `.mygame` file takes up to | |
| --- | --- |
| Everything | 256 MB and 4,000 files |
| Each model or texture | 32 MB |
| Each level | 16 MB |
| Each piece and each blueprint | 4 MB |
| The items of the game, its enemies, and each translation | 1 MB each |
| Each design of `ui`, and each of its pictures | 1 MB and 4 MB |

A game with items of its own needs Blockgine 0.18 or newer, and one with enemies of its own or with translations needs 0.19. One with [rules](#rules-of-the-game), with [abilities](#abilities-of-your-own) of its own or with a HUD started from the normal one of 0.21 needs 0.21. One with [teams](#teams), or with enemies that [jump, climb or swim](#how-enemies-move), needs 0.22. Models have to be in the folder `models`. One that a plugin reads cannot be shared. A level with components of a plugin can, but whoever plays it needs the plugin too.

Before you share the models of somebody else, make sure that their licence allows it.

## Limits of a level

| | |
| --- | --- |
| Rooms | 20 in a row, 60 in a level of any shape |
| Boxes of rooms, and doors, in a level of any shape | 500 and 100 |
| Enemies, items and barrels | 200 of each |
| Waves of a goal | 100, in 60 groups of up to 50 enemies. No more than 40 are there at once |
| Checkpoints, places for waves and things to defend | 200, 50 and 4 |
| Teams, their places, and places to hold | 4, 32 and 4 |
| Villagers and enchanting tables | 64 and 16 |
| Moving parts | 500 |
| Boxes to push | 200 |
| Liquids and zones that push, without those made of blocks | 500 |
| Parts of a blueprint, with those of the ones inside | 4,000 |
| Advancements | 32 |
| Kinds of hero | 8 |
| Abilities of the game | 60, with 6 effects each |
| Items of the game | 200 |
| Enemies of the game | 100, with 12 attacks and 5 phases each |
| Effects | 500 |
| Scenes | 64, with 100 steps each. The last step begins before 5 minutes, and a text or a fade takes up to 60 seconds |
| A text of a scene | 200 letters |
| People to talk to | 64, with 100 lines each. A line has up to 300 letters, 4 answers of 80, 6 conditions and 8 things that happen |
| Tasks of a game | 64, with 20 steps each |
| Start, chest, altar, goal and shrine of each kind | 1 |

The [goal](#goal) of a level chooses what it is about, its camera, and whether the players jump and fight. The [rules](#rules-of-the-game) say what the heroes of the whole game have and how they move. The rest is the same in all games: heroes that walk, rooms that open when they are empty, and two abilities for each hero. Another kind of game needs a [plugin](PLUGINS.md#whole-games).

## Keys of the editor

| Key | |
| --- | --- |
| `Ctrl+Z`, `Ctrl+Y` | Undo and redo. `Ctrl+Shift+Z` also redoes |
| `Ctrl+S` | Save |
| `Ctrl+C`, `Ctrl+V` | Copy, and place the copy, in this level or in another |
| `Ctrl+D` | Duplicate. The copy keeps the signals, but for the private ones of a blueprint |
| `Ctrl+G` | Group |
| `Delete` | Delete |
| `R`, `Shift+R` | Turn 15 degrees to one side or to the other |
| `G` | Change the snap: 0.5, 0.25, 1 metre or none |
| `F` | Take the camera to what is selected |
| `B` | [Build with blocks](#building-with-blocks), or stop |
| `Shift` and click | Select several, or place several |
| `Shift` and drag | Select with a rectangle |
| `Esc` | Stop placing, or select nothing |
| Up and down, `Enter` | In the list of a value that is being written: go through it and choose |
| `Shift` and click | In the list of signals: add one, or take it out |
| `Space`, left and right | In a scene: play it, and go through its time |
| `Ctrl+C`, `Ctrl+V`, `Delete` | In a scene: for the step that is chosen |
| Up and down, `Ctrl+D`, `Delete` | In a conversation: go through its lines, copy one and delete it |

In a box, `Enter` accepts, `Esc` cancels and `Tab` goes to the next one.

## Keys of the game

`W` `A` `S` `D` or the arrows walk, the left button attacks and the right one or `Q` does the first ability, which is a spin unless the hero has another, `V` the second one, `U` opens the improvements, `Space` or `Shift` dodges, `B` dives in water, `F` drinks a potion, `E` opens, buys, talks and skips a scene, `1` to `4` answer, `J` shows the tasks, and `Esc` pauses. `Z` and `X` turn the camera, except [from the side](#cameras), `C` brings it closer or further, `M` shows or hides the map of a level of any shape, and `L` opens the advancements. Where the goal of the level has a [jump](#jumping), `Space` jumps and only `Shift` dodges.

All of them can be changed in *Options*, *Controls*, as the key binds of Minecraft, and there is a button of a gamepad next to each one. With a gamepad the left stick walks, the right one aims, the right trigger attacks and the left one does the first ability, `A` dodges, and dives in water while it is held, `B` does the second ability and closes a window, `X` opens, `Y` drinks a potion, `LB` and `RB` choose what is in the hand, the button on the left of the middle opens the bag and the one on the right pauses. Every window works with it, and with the arrows and `Tab` too. The scene editor needs a mouse.

So do not write a key in a message of your level: the player may have another one. In a design of the HUD write `{key.attack}` and it shows the one of now: see [the look of your game](SCREENS.md).

*Options* also has *Sounds*, with a volume for each kind of sound, and *Accessibility*: high contrast, colours that do not depend on red and green, larger texts, less shake and flashes, and keys to press once instead of holding them. They are of each player, and nothing in a level changes them.
