# Playing in co-op

## Opening a match

1. Open it with **Host co-op**, **Play co-op** in the editor or **Open to others** in the games of plugins.
2. Press Escape and then **Copy invitation**. It is one line, such as `192.168.1.20:25580/7ZK3...`: the address of your computer and a secret.
3. Send it to your friends by a private way. They paste it in **Co-op**, or in **Plugin games** for the game of a plugin, and press **Join**.

Whoever has the invitation can join, so give it only to those who play. It works for every match that you open until you close the engine, also after a defeat or for the next depth. **New invitation**, in **Co-op**, makes another for the matches that you open from then on, and those from before stop working.

Everyone needs the same version of the engine.

### From outside your home

The invitation has the address of your computer in your own network. For somebody outside, open TCP port 25580 in your router and write your public address in the place of the one before the `:`. The part after the `/` stays as it is.

### Names

Two players in a match cannot have the same name. The first time that you join, the engine makes a key for this computer in `blockgine/player.key`, and a host gives what you had back only to that key. So nobody can take your place or your items with your name, and you lose them in the matches of others if you lose the file. Keep it to yourself, like a password.

## Playing together

These are the keys of the beginning. *Options*, *Controls* changes them and says the buttons of a gamepad, where the cross up opens the chat with the players.

| Key | What it does |
| --- | --- |
| `T` or Enter | writes in the chat. Enter sends, Escape closes. The wheel goes back to what was said before |
| `Y` | writes only to your team, in a level with [teams](#teams). A line of the usual chat that begins with `/tm ` does the same |
| `G`, held | shows the players: health, and how many milliseconds a message takes to them and back |
| `R` or the middle button | marks the place or the enemy under the pointer. Everybody sees it for six seconds, with your name |
| `E`, held next to a fallen companion | raises them |

Tab was already the bag, so the list has `G`. Names are over the heads, and an arrow at the edge of the screen says where a companion out of view is and how far.

**The chat.** Up to 200 letters in each line. Colour codes, control characters, invisible letters and changes of direction are taken out, and nothing in it can be clicked: an address is only text. Somebody who writes without rest is cut to a line every two seconds. With the chat open or `G` held, a button of the list mutes a player: you stop seeing what they write and mark and their skin, and nobody else knows. It lasts until you close the engine.

**What the others see of you.** Your name, your skin with the shape of the arms, what your hero wears and does, how far your computer is, what you write and what you mark. The host also has the address of your computer and the public half of your key.

Your computer sends the skin that Minecraft already has, through the encrypted connection, to the host, which passes it on. Nobody asks any website about it, and it is never written to the disk. Only a plain picture of 64 x 64 is taken: it is read with care and drawn again on the computer of the host and on yours, and its body has no holes, so that nobody is invisible. Whoever has no skin, or one that is not like that, gets one of those of Minecraft, the same on every screen, also on their own.

**Raising.** With a companion on their feet, a fallen hero waits for up to 12 seconds. The companion holds `E` beside them for two and a half, without attacking: the hero gets up in the same place with half of the health and the coins that the fall took, and the fall does not count for the lives of the level. After three seconds, which is what it always took, the fallen can press `E` to go back to the door instead. Nobody can be raised who fell out of the level. When there is nobody to help, and alone, all is as it always was.

**Difficulty.** The host chooses it when the match begins and can change it in the pause at any moment; the others see there which one it is. With more players the enemies have more health: for each one after the first, 45 % more on easy, 60 % on normal and 70 % on hard. The best times are kept for each difficulty, and a level where it was changed counts for the easiest one that it had.

**Removing somebody.** The host has another button in the list, which asks for a second click. The player cannot come back until the match ends, whatever name they use, because the host remembers their key. Somebody who deletes the file of the key is a stranger again and still has the invitation: for the next match make a **New invitation**. A server without Minecraft has no list, so nobody can be removed there.

**A connection that breaks.** The guest tries again by itself for 55 seconds and comes back to the same hero; **Reconnect** tries at once and **Leave** gives up. Meanwhile the hero stays where it was: enemies leave it alone, nothing hurts it, and it takes nothing. After coming back there are two seconds to look around, once in 20 seconds and only until the first attack. The host keeps the place for 60 seconds. Whoever the host says goodbye to, or removes, is not brought back.

**Scenes.** While a scene is on, the chat, the list and the marks wait, and `E` only asks to go on. What was said meanwhile can be read afterwards. The fallen have as much time left as before it, and nobody is hurt.

**Conversations and tasks.** Talking to somebody is of each player: the match goes on for all, enemies too, and nobody else hears it. Two players can talk to the same person at once. The computer of the match decides what can be answered, only to who is near, and what is given is given once to each. Tasks are of the whole team: anybody does a step, all who are there get the reward, and who comes later finds them as they are. Alone, the match waits while you talk.

The games of plugins have the chat, the list, removing and coming back. Names over the heads, arrows, marks, the map and raising are of Crystal Depths.

## Teams

Some levels are of one team against another. They begin with a window: whoever joins goes to the team with fewer players, and there everybody chooses another one, or the host moves them with `>`. **I am ready** says so, and three seconds after all are ready the match begins. The host can also begin it without waiting, and then no guest can stop it. Until then nobody moves and nothing happens.

After that nobody changes team. Somebody who joins late goes to the smallest one, and nothing hurts them for three seconds. Whoever comes back after a cut has the same team and the same numbers, like the rest of what they had.

| | Your team | The rivals |
| --- | --- | --- |
| Blows, shots, abilities and helpers | do nothing, unless the level has friendly fire | half of what they do to an enemy, and never more than 40 % of the health at once |
| Raising, healing and shields | yes | no |
| The chat | `Y` or `/tm ` | `T` is for all |
| Marks | seen | not seen |
| The map and the arrows | seen | not seen |
| Under the feet | a ring with the colour of the team | a ring with a cross |

The names, the letters and the points of all the teams are for everybody. What is written to a team and what it marks is **never sent** to the others, so not even a changed client can read it. Where the rivals are is sent, because they may come into view at any moment: the map and the arrows leave them out, but a changed client could show them. The host has everything, as in any other match.

A fallen player can be raised by a companion, or goes back to a place of the team. There nothing hurts them for three seconds, or until they attack. At the end everybody sees who won, or that it was a draw, and what each player did, and the host can start it again, with the teams to choose once more. The time of a match of teams is not kept as a record.

A level that is not for teams is played as always.

## A server without Minecraft

`gradlew :demo-crystal-depths:runServer --args="0.0.0.0 25580 saves play.example.org"`

The arguments are the address where it listens, the port, the folder of the saves and, if players use another address, that one. Without arguments it only listens to this computer.

- `secret.txt`, in the folder of the saves, has the secret: 26 letters and numbers. The first start makes it, and the next ones use the same, so the invitations go on working. To shut out those who have it, stop the server, delete the file and start again. You can also write one that you made before.
- `invitation.txt`, beside it, is what the players paste. Each start writes it.

With `-Dcrystaldepths.difficulty=easy`, `normal` or `hard` for Java the server plays on that one, and otherwise on the one of its save, which begins as normal.

The server never prints either of them, because what it prints usually ends in a log. On Linux and macOS only the user of the server can read the files; on Windows they have the permissions of their folder.

## What is protected

All that goes between the computers is encrypted, and both ends prove that they have the secret before the match hears anything. Whoever is in the middle can neither read it nor change, repeat, reorder or take out a message: the connection ends instead, and what was changed is never used. The messages of an old match stay closed even for somebody who recorded them and gets the invitation later, because each connection has its own keys that are thrown away.

It is the pattern `XNpsk0` of the [Noise Protocol Framework](https://noiseprotocol.org/noise.html), with X25519, ChaCha20-Poly1305 and SHA-256 from Java. The code is in `Handshake`, `Records`, `TcpConnection` and `TcpListener` of `engine-core`. No expert outside this project has looked at it.

Somebody without the secret has five seconds, gets no thread and leaves room for the next one when there are too many.

## What is not

- **Who plays with whom.** The addresses of the computers, when they play, and how much and how often they send can be seen.
- **The invitation itself.** If somebody else reads your chat, your screen or your clipboard, they can join, and somebody in the middle of the network who has it can pass for the host.
- **A host that cheats.** The match runs on that computer, which decides everything and sees everything of the match. It also sees the public half of your key, so two hosts can know that you are the same player.
- **A guest that you invited.** The rules check every order, but a guest can still play with help from a program, or take up places of the match.
- **Being cut off.** Somebody who controls the network, or sends more than your line can carry, can stop the match. They cannot make it look as if the host had said goodbye.
- **A computer that somebody else already controls**, with its plugins: one that is not contained can do anything that a program can.
