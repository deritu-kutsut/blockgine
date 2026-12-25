# Security

Blockgine opens files and connections of other people: `.mygame` files, plugins, scripts and co-op matches. A fault there may matter.

**Please do not open a public issue for it.** Use *Report a vulnerability* in the **Security** tab of this repository, which only its author can read. Say the version, what an attacker could do, and how to see it, with a file or a test if you have one.

Only the last version gets corrections. This is the work of one person, so an answer may take some days.

What matters most:

- A `.mygame` file, a level, a script or a message of the network that writes outside its folder, runs code, or stops the computer.
- A plugin that gets out of its containment, or runs before the player accepts it.
- Reading or changing a co-op match without its invitation.
- Private data in the report that the engine makes.

Nobody from outside has reviewed the encryption and the containment of plugins yet. Accept only plugins from people that you trust.
