# Scripts for a level

A script is a page of rules that you write in the editor, for what the pieces of a level cannot do by themselves: waves of enemies, a code to guess, a boss that calls for help. You need no Java and no other program. If you have not made a level yet, begin with [MAKING_GAMES.md](MAKING_GAMES.md).

What is in bold letters is written on the screen just like that.

A script only reaches its own level. It cannot open files, use the network or change anything of the computer, so a game with scripts is as safe to open as any other, and nobody has to accept it as with a plugin.

## The first one

1. In the editor, under **Logic**, click **script** and place it anywhere.
2. On the right, press **Edit script**. It already says this:

```
on start
  wait 1 second
  show("Hello, " + players()[1])
end
```

3. Change the text inside the quotes and press **Done**. **Play** starts the level at once, also with the script open.

Inside the editor of the script:

| Keys | |
| --- | --- |
| Arrows, `Home`, `End`, `Page Up`, `Page Down` | Move the cursor. With `Shift` they select, and with `Ctrl` they go further |
| `Ctrl+A`, `Ctrl+C`, `Ctrl+X`, `Ctrl+V` | Select all, copy, cut and paste, also from other programs |
| `Ctrl+Z`, `Ctrl+Y` | Undo and redo |
| `Tab`, `Shift+Tab` | Move the selected lines to the right or to the left |
| `Ctrl+S` | Save the level |
| `Esc` | Close it, as **Done** does |

A line that is not well written turns red while you type, and the reason is below. **Check** looks at the rest, such as a name that no object has.

## When something happens

A script is made of parts, and each one says when it runs. All of them close with `end`.

```
# What comes after this sign is only for whoever reads.
let pressed = 0

on start
  show("Find the two buttons")
end

on signal "button 12, button 13"
  pressed += 1
  if pressed == 2
    send "gate open"
  end
end

every 30 seconds
  show("Pressed: " + pressed + " of 2")
end
```

- `on start` runs when the level begins.
- `on signal "name"` runs when that signal goes out. Several names go with commas, as in the fields of the editor. The signals of the game are heard too, such as `room 0 cleared`.
- `every 2 seconds` runs again and again, from 0.1 to 3600 seconds. While one is still busy it does not begin on top of itself.
- `send "name"` sends a signal, for any object or script that waits for it. An [advancement](MAKING_GAMES.md#advancements) with that name in **On** is given to all the players.
- `let`, outside of the parts, makes a variable for the whole script. It keeps its value between one part and the next.

## The language

| | |
| --- | --- |
| Numbers | `3`, `0.5`, `-2` |
| Texts | `"Hello"`. Inside, `\"` is a quote |
| Yes and no | `true`, `false` |
| Nothing | `nothing`, what is not there |
| Lists | `[1, 2, 3]`. The first value is `list[1]` |
| Count | `+` `-` `*` `/`, and `%` for what is left of a division |
| Compare | `==` `!=` `<` `<=` `>` `>=` |
| Join conditions | `and`, `or`, `not` |

`+` also joins a text with anything, and two lists. `if`, `while` and `not` need `true` or `false`: write `count > 0` and not only `count`.

```
let numbers = [4, 8, 15]

# A function gives back what comes after return.
function total(list)
  let sum = 0
  for one in list
    sum += one
  end
  return sum
end

on signal "count"
  numbers += [16]
  numbers[1] = 5
  if total(numbers) > 40
    show("Many")
  else if total(numbers) == 40
    show("Just right")
  else
    show("Few")
  end

  for i from 1 to length(numbers)
    if numbers[i] == 8
      continue
    end
    show("Number " + i + " is " + numbers[i])
    wait 1 second
  end

  let left = 3
  while left > 0
    left -= 1
    if random() < 0.1
      break
    end
  end
end
```

A new variable needs `let`, and after that it changes without it. The words of the language and the names of the functions below are taken, so a variable cannot be called `time` or `step`. One made inside of an `if`, a loop or a part ends there. `for i from 10 to 0 step -1` counts down. Lists are values: `let copy = list` makes another one, and a function that changes its list does not change yours.

### Waiting

`wait 2 seconds` stops only that part of the script. The match and the other parts go on, and other parts may change the variables in the meantime. It works inside of loops and functions too. A match that is saved in the middle of a wait goes on from there.

## People, enemies and places

`players()` is the list of the players, and `enemies()` the one of the enemies that are alive. With the name of an object, `players("trap")`, they give only those who are inside. The object needs a zone, such as the one of a **Trigger** or a **Hazard**, or has to be a room.

Many functions ask *who*. That is a value of those lists, or the name of an enemy of the level between quotes: `health("boss")`.

Others ask for a *place*, which is one of these:

- a list with three numbers, `[12, 0, 8]`: X, height and Z;
- a player or an enemy;
- the name of an object of the level. A **script** has no picture, and neither has an empty object, so they are good marks for places.

Names are the ones of the list **Objects**. When several objects have the same name, those of the group of the script go first. That is why a script inside a piece works in each copy.

## What a script can do

Values between `[` and `]` may be left out.

| In the level | |
| --- | --- |
| `show(text, [seconds])` | Shows a text to everybody, from 0.5 to 60 seconds. Without them, 4 |
| `sound(name, [place])` | Plays a sound of Minecraft, such as `"block.bell.use"`. Without a place everybody hears it the same |
| `particles(name, place, [count])` | Particles of Minecraft, up to 100: the names that **Sprite** of **Particles** offers |
| `spawn(kind, place)` | Makes an enemy and gives it back: `"minion"`, `"warrior"`, `"mage"`, `"golem"`, one of the [enemies of the game](MAKING_GAMES.md#bosses-and-enemies-of-your-own) by its name, or the name of an enemy of the level to have another like it. It is `nothing` when it does not fit there or there are too many |
| `drop(what, place, [count])` | Leaves on the floor `"coins"`, `"potion"` or any item of Minecraft or [of the game](MAKING_GAMES.md#weapons-and-items-of-your-own), such as `"diamond_sword"`. Says if it could |
| `give(player, what, [count])` | Puts the same in the bag of a player. Says how many it could take |
| `has(player, what, [count])` | If that many are in the bag, or worn. Without a count, one |
| `take(player, what, [count])` | Takes them away. When there are fewer it takes none and says `false` |
| `heal(who, points)`, `hurt(who, points)` | Say if they did something. Armour and dodging protect as always |
| `move(name, x, y, z, [seconds])` | Takes an object to that distance from its place in the level. `move("lift", 0, 0, 0)` brings it back |
| `turn(name, degrees, [seconds])` | Turns it, counted in the same way |
| `cutscene(name)` | Shows the [scene](MAKING_GAMES.md#scenes) of that object to everybody. The script goes on until its next `wait`, and there it waits for the end of the scene, as all scripts do. Gives `false` when it has **Once** and this game has seen it: then only its signals go out |

| `sethour(hour, [seconds])` | Takes the [sky](MAKING_GAMES.md#the-sky) to that hour, from 0 to 24, always forward. Without seconds it is there at once |
| `setweather(name, [seconds])` | `"clear"`, `"rain"`, `"storm"` or `"snow"`, little by little |
| `talk(player, name)` | Begins the [conversation](MAKING_GAMES.md#people-and-tasks) of that object with a player, wherever they are. Gives `false` when the player is talking already or there is nothing to say |
| `starttask(name)` | Begins a [task](MAKING_GAMES.md#tasks) of the game. `false` when it had begun |
| `nexttask(name)` | Goes on to its next step, or ends it after the last one. `false` when it was done |
| `endtask(name)` | Ends it, with its reward. `false` when it was done |
| `score(team, points)` | Gives points to a [team](MAKING_GAMES.md#teams), or takes them away with a number below 0. Teams have numbers from 1 |

An object needs a **Mover** for `move` and `turn`. It may have all its fields at 0 and a name in **On** that nobody sends.

Water, winds, pads and boxes to push obey signals, so a script turns them on and off with `send`: write a name in **On** and another in **Off** of the [water or the wind](MAKING_GAMES.md#water-wind-and-boxes), or in **Reset** of the box. An area with a box in it does not list the box in `players`.

| To know | |
| --- | --- |
| `players([area])`, `enemies([area])` | Who there is |
| `position(who or name)` | A list with X, height and Z, or `nothing` when they are gone |
| `distance(place, place)` | In metres. A very large number when one of them is gone |
| `health(who)`, `alive(who)` | `0` and `false` for whoever fell |
| `team(who)` | The number of the team of a player, or `0` for an enemy and in a level without teams |
| `points(team)` | The points of a team |
| `time()` | Seconds since the level began |
| `hour()`, `weather()` | Those of the [sky](MAKING_GAMES.md#the-sky): `21.5` is half past nine at night |
| `task(name)` | How far a task is: `0` before it begins, the number of its step, and `-1` when it is done |

| To count | |
| --- | --- |
| `random()` | From 0 to 1 |
| `random(6)`, `random(5, 10)` | A whole number from 1 to 6, or from 5 to 10 |
| `pick(list)` | One of its values, by chance |
| `length(x)` | Of a list or of a text |
| `contains(x, value)` | If a list has it, or a text has another inside |
| `remove(list, number)` | The list without that place |
| `round(x, [places])`, `floor(x)`, `ceil(x)`, `abs(x)`, `sqrt(x)`, `min(a, b)`, `max(a, b)` | |
| `sin(degrees)`, `cos(degrees)` | |
| `text(x)`, `number(text)` | From one to the other. `number` gives `nothing` when the text is not one |

## Recipes

### Three waves

A **Trigger** with the signal `arena`, two objects called `mark 1` and `mark 2`, and a **Goal** with `arena won` in **Win**.

```
let waves = [["minion", "minion"], ["minion", "warrior"], ["mage", "warrior"]]
let begun = false

function anybody(list)
  for one in list
    if alive(one)
      return true
    end
  end
  return false
end

on signal "arena"
  if begun
    return
  end
  begun = true
  for i from 1 to length(waves)
    show("Wave " + i + " of " + length(waves), 2)
    sound("block.bell.use")
    wait 2 seconds
    let wave = []
    for kind in waves[i]
      let enemy = spawn(kind, "mark " + random(2))
      if enemy != nothing
        wave += [enemy]
      end
      wait 0.5 seconds
    end
    while anybody(wave)
      wait 0.5 seconds
    end
  end
  for player in players()
    give(player, "coins", 25)
  end
  send "arena won"
end
```

### Buttons in the right order

Three buttons with the signals `red`, `green` and `blue`, and a gate with `code` in **On**. The buttons need **Repeat**.

```
let code = ["green", "red", "blue"]
let found = 1

function press(colour)
  if found > length(code)
    return
  end
  if code[found] != colour
    found = 1
    show("Something clicks back")
    sound("block.note_block.bass")
    return
  end
  found += 1
  sound("block.note_block.chime")
  if found > length(code)
    send "code"
  end
end

on signal "red"
  press("red")
end

on signal "green"
  press("green")
end

on signal "blue"
  press("blue")
end
```

### A boss that calls for help

An enemy called `boss`. It heals next to the object `crystal`, and at half of its health it calls two more, once.

```
let called = false

every 1 second
  if not alive("boss")
    return
  end
  if distance("boss", "crystal") < 4
    if heal("boss", 5)
      particles("heart", "boss", 5)
    end
  end
  if health("boss") < 150 and not called
    called = true
    show("The boss calls for help")
    let place = position("boss")
    spawn("minion", [place[1] + 2, place[2], place[3]])
    spawn("minion", [place[1] - 2, place[2], place[3]])
  end
end
```

### A lift that waits for everybody

An object `lift` with a **Mover**, and a **Trigger** called `on the lift` over it.

```
let up = false

every 0.5 seconds
  let inside = players("on the lift")
  if length(inside) == length(players()) and not up
    up = true
    wait 1 second
    move("lift", 0, 4, 0, 3)
    wait 10 seconds
    move("lift", 0, 0, 0, 3)
    wait 3 seconds
    up = false
  end
end
```

### A tide

Water with `flood` in **On** and `ebb` in **Off**, in a pit with a way out only at the top.

```
every 20 seconds
  send "flood"
  show("The water comes", 3)
  wait 10 seconds
  send "ebb"
end
```

### A guard who asks for the password

A **Trigger** called `gate`, with the signal `gate`, a **gate** called `gate door`, and an object `guard` with a conversation. Who comes close is spoken to. One line of the guard sends `password`, which opens the gate and ends the task `get in`.

```
on signal "gate"
  if task("get in") == -1
    return
  end
  starttask("get in")
  for player in players("gate")
    talk(player, "guard")
  end
end

on signal "password"
  endtask("get in")
  move("gate door", 0, -4, 0, 2)
  sound("block.iron_door.open", "gate door")
end
```

## When it goes wrong

A script that asks for something impossible, such as a list value that is not there, stops alone. The match goes on, and the screen says which script it was, the line and the reason. The editor shows the same text when you go back to it.

There are limits, so that no level can stop the game of others:

| | At most |
| --- | --- |
| Scripts in a level | 64 |
| Letters in a script | 16,000 |
| Variables of the whole script, and of each part | 100 and 50 |
| Functions, and parts with `on` or `every` | 64 each |
| Letters in a text, values in a list | 2,000 and 1,000 |
| Steps without a `wait` | 20,000: about a thousand turns of a small loop |
| Parts that wait at the same time | 32 |

A loop that looks at something again and again needs a `wait` inside, as in the waves above. Texts, sounds and particles that are too many at once are left out without a word. Too many of the others, more than 200 at once or 300 each second, stop the script.

## Playing with others and saving

Only the computer that opens the match runs the scripts, and the others see what they do. What `move` and `turn` begin next to a guest who is far away waits until they can know, at most half a second, so that it begins at the same time for everybody who stands on it. If something has to happen when it arrives, look at where it is instead of only counting the seconds. Alone nothing waits, and neither does what gets another place all the time. A match that is saved keeps the variables and the waits. If you change the text of a script, it begins again in the matches that were saved before.

**Check** reads the scripts too: how they are written, signals that nobody sends, names of objects, tasks, sounds, items and enemies. It cannot know a name that is put together while the script runs, such as `"mark " + random(2)`. When a script moves an object by numbers that are not written there, **Check** cannot say what the players reach, and tells you so.
