# Models and animations from your tools

Put the files in the folder `models` of your game. They show up under **My models** in the editor. Names have letters, digits, `_`, `-` and `.`, **without spaces**. Changed files are read again when you start Minecraft again. When something cannot be read, the editor says why as you place the model.

16 units (pixels) are one metre. The front of a model looks toward +Z.

## Blockbench

1. **File > Save Model** and copy the `.bbmodel` to `models`. No export is needed.
2. Textures travel inside the project. One that does not is looked for next to the file.

Read: cubes, meshes, groups (as bones), textures, texture materials (*Color*, *Normal*, *MER*) and animations (position, rotation, scale; linear, smooth, Bezier and step).

Not read: Molang formulas (they count as 0), texture meshes, height images, particle and sound keyframes.

## Blender

1. **File > Export > glTF 2.0**, format **glTF Binary (.glb)**. One file holds everything.
2. Leave **Compression** off, and images as PNG or JPEG (not WebP).
3. To keep several animations, make each one an action of its own.

Read: meshes, skeletons, animations, shape keys, materials with their images, and the move, turn and size of a Mapping node (`KHR_texture_transform`).

Not read: vertex colours (bake them into a texture), a second UV map, cameras and lights. A `.blend` file cannot be read: export it.

## Mine-imator

| File | What it is |
| --- | --- |
| `hero.mimodel` | A model, made with Modelbench or by hand |
| `hero.png` | Its texture, with the name that the model gives in `texture` |
| `hero.walk.miframes` | The animation `walk` of `hero.mimodel` |
| `hero.miframes` | An animation called `animation` |

For an animation, select the keyframes in Mine-imator, save them as a keyframes file, and name it after the model, a dot and the name of the animation. All of them are then in the list of clips of the model, for example in the fields **Idle**, **Run** and **Attack** of an enemy.

A texture that the model names as Minecraft does, such as `entity/pig/pig`, and that is not next to it, is taken from your Minecraft.

A `.miobject` is read when it uses a `.mimodel` of its own: keep both, and the textures, in `models`. Its keyframes are the animation `animation`.

Limits:

* A part that bends is cut in two with a sharp edge. Mine-imator rounds it.
* Characters and blocks that are built into Mine-imator are not in your files, so a `.miobject` that only has those cannot be read.
* Cameras, lights, particles, scenery, colour and visibility keyframes are left out. `.miproject` files are not read.
* The format has no official description. If something looks turned the wrong way, please report it with the file.
