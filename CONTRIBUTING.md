# Helping with Blockgine

Thank you for having a look. The engine is young, and a good report helps as much as code.

## Without code

- **Try it** with [the guide](docs/TRIAL.md) and send the report that it makes. Computers with AMD or Intel graphics, real gamepads and co-op between two homes are what has been tried least.
- **Read a translation** of a language that you speak: [Translating](docs/TRANSLATING.md). They were made by a machine, and no native speaker has read them yet.
- **Tell what went wrong** in an [issue](../../issues/new/choose).

## With code

You need a JDK 25. Gradle downloads the rest, Minecraft included.

| | |
| --- | --- |
| Start the game | `gradlew :platform-fabric:runClient` |
| Build the jar | `gradlew :platform-fabric:jar` |
| All the tests | `gradlew test --continue` |
| Check the jar | `node tools/check_release.mjs` |

1. For something large, open an issue first, so that nobody works for nothing. [What is missing](docs/ROADMAP.md) has the plan.
2. Read [AGENTS.md](AGENTS.md): it says how the parts work together, and what breaks without a sound.
3. Send a pull request to `main` with a test that fails without your change. Say what you could not try, such as a card or a system that you do not have.

What has to stay true:

- `engine-core` and `demo-crystal-depths` know nothing of Minecraft or Fabric. What needs them goes in `platform-fabric`.
- **No file of Mojang** goes in this repository: models, pictures, sounds and texts are read from the Minecraft of each player while the game runs.
- Files and messages come from strangers: check their size before reading them, and give limits to anything new.
- What people read is in English in the code, and has its translation in each language.

## Licence of what you send

What you send for the engine, the examples, the tools and the guides is under the [MIT licence](LICENSE-MIT.txt), like the rest. Crystal Depths, in `demo-crystal-depths`, is [not under it](LICENSE.md): for that folder, please open an issue instead of a pull request, unless the change of the engine needs it.

## Being with others

Be kind, talk about the work and not about the person, and suppose that others mean well. Whoever insults or harasses somebody will be asked to stop, and blocked if it goes on.
