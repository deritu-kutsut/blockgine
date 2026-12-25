# Gem Rush

An example plugin: a whole game with rules of its own, for 1 to 8 players. It only uses `engine-core`, and everything seen and heard is of Minecraft.

You are a sheep, with wool of a colour of your own. Collect gems and take them to the golden base before the 90 seconds are over. The more you carry, the slower you walk, but gems that arrive together are worth much more: 1 is 1 point, 4 are 10 and 8 are 36. The sweeper, the boulders and the dash of the other players make you drop everything. The best score of those who play alone is kept.

| Key | |
| --- | --- |
| WASD or arrows | Move |
| Space or left click | Dash, and push whoever is in front |
| E | Next round without waiting, after the results |

## Build and play

1. `gradlew :plugin-gem-rush:jar`. The jar is in `examples/plugin-gem-rush/build/libs`.
2. Copy it to `<minecraft>/blockgine/plugins`.
3. In the menu of the game, open **Plugins**, read what it asks for and press **Accept**.
4. Choose **Gem Rush** among the games. Everyone in a match needs the same version of the plugin.

`gradlew :plugin-gem-rush:test` plays whole rounds with bots, alone and over the network, and also loads the finished jar.

## The files, to make your own

| File | |
| --- | --- |
| `blockgine-plugin.json` | Who it is, where it starts and the permission it asks for: `GAMES` |
| `GemRushPlugin` | Adds the game, and makes the rules and the view of each match |
| `Rules` | The game itself. Only the server runs it. It says what there is (`entities`), the numbers of each player (`stats`) and what has just happened (`drainEvents`) |
| `Motion` | How a character moves. The server and the prediction share it |
| `Prediction` | Moves the own character at once, without waiting for the server |
| `Arena` | Sizes, walls and the ways of the boulders, for the rules and the picture |
| `ArenaView` | Keys, camera, lights, sounds and everything drawn in 3D |
| `Hud` | Everything drawn over it, for any size of screen |
| `assets/models` | `.blocks` files, that say which blocks and items make the arena, the base, the obstacles, the arms, the boulder and the gems |

What is good to know:

- The jar has no picture, model or sound of Minecraft, only names. `ArenaView` asks for `minecraft:mob/sheep_orange.mob`, and the sheep, with the clips `idle`, `run`, `attack` and `hit`, comes from the Minecraft of each player with its resource packs. The [format of `.blocks`](../../docs/MAKING_GAMES.md#models-made-of-blocks) is in the guide of the editor.
- The rules only know the boxes of `Arena`. The models are as large as them: an obstacle is two bales of hay that `ArenaView` stretches to its box.
- `files.particles()` gives sparks with the pictures of Minecraft, and `Skin` its slots, windows and bars.
- The rules and the view may be in different computers. They share nothing but what the network carries, so neither may keep a reference to the other.
- Whatever changes the movement belongs in `Motion` and has to travel in `Motion.write`, or the character shakes when the server corrects it. `PredictionTest` finds that.
- Change `version` in `blockgine-plugin.json` with the rules or with what they send. The engine keeps apart those who have another one.
- Sounds are names of the engine, such as `coin`, or any of Minecraft, such as `minecraft:block.grindstone.use`.
- Only these keys reach a game: WASD, the arrows, space, shift, Q, E, F and the mouse buttons. Escape is the menu of the engine.
