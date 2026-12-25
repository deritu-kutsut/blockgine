# Surprise walls

An example plugin: a wall for the scene editor that turns when nobody expects it, made with a component of its own. The wall is made of blocks of Minecraft: the jar only names its model, `crystal-depths:models/wall.blocks`.

1. Build it: `gradlew :plugin-spinner:jar`. The jar is in `examples/plugin-spinner/build/libs`.
2. Copy the jar to `<minecraft>/blockgine/plugins`.
3. In the menu of the game, open **Plugins**, read what it asks for and press **Accept**. The editor now has "surprise wall" in a group called "Surprise walls", and "spinner:spinner" among the components.

`blockgine-plugin.json` says who it is and what it asks for, and `SpinnerPlugin` is where it starts. A level that uses it needs the plugin on every computer of the match.
