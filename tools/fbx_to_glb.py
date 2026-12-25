"""Converts FBX files to GLB with Blender (the engine reads GLB, glTF, OBJ and BBModel, not FBX).

blender -b --factory-startup -P tools/fbx_to_glb.py -- <source folder> <output folder> name1 name2 ...
"""
import os
import sys

import bpy

source, output, *names = sys.argv[sys.argv.index("--") + 1:]
os.makedirs(output, exist_ok=True)
for name in names:
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.fbx(filepath=os.path.join(source, name + ".fbx"))
    for image in bpy.data.images:
        if not image.has_data:
            # Packs keep the texture next to the model; the FBX often stores the author's path.
            image.filepath = os.path.join(source, os.path.basename(image.filepath.replace("\\", "/")))
            image.reload()
    bpy.ops.export_scene.gltf(filepath=os.path.join(output, name + ".glb"), export_format="GLB",
                              export_animations=False, export_yup=True)
    print("CONVERTED", name, [(o.name, tuple(round(v, 2) for v in o.dimensions)) for o in bpy.data.objects])
