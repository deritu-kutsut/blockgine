package dev.deritu.blockgine.asset;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Wavefront OBJ with its MTL: static geometry only, which is all the format holds. */
public final class ObjImporter implements ModelImporter {
    @Override
    public List<String> extensions() {
        return List.of("obj");
    }

    private static final class Group {
        final List<Float> positions = new ArrayList<>(), normals = new ArrayList<>(), uvs = new ArrayList<>();
        final List<Integer> indices = new ArrayList<>();
        final Map<String, Integer> corners = new HashMap<>();
        boolean missingNormals;
    }

    @Override
    public ModelData load(String name, byte[] file, Siblings siblings) {
        ModelData model = new ModelData(name);
        model.nodes.add(new ModelData.Node("root", -1, new Vector3f(), new Quaternionf(), new Vector3f(1)));
        List<float[]> positions = new ArrayList<>(), normals = new ArrayList<>(), uvs = new ArrayList<>();
        Map<String, ModelData.Material> materials = new HashMap<>();
        Map<String, Group> groups = new LinkedHashMap<>();
        String current = "default";
        int number = 0;
        for (String line : new String(file, StandardCharsets.UTF_8).split("\\R")) {
            number++;
            String[] part = line.trim().split("\\s+");
            try {
                switch (part[0]) {
                    case "v" -> positions.add(numbers(part, 3));
                    case "vn" -> normals.add(numbers(part, 3));
                    case "vt" -> uvs.add(numbers(part, 2));
                    case "mtllib" -> readMaterials(model, line.trim().substring(7).trim(), siblings, materials);
                    case "usemtl" -> current = line.trim().substring(6).trim();
                    case "f" -> {
                        Group group = groups.computeIfAbsent(current, key -> new Group());
                        int first = corner(group, part[1], positions, uvs, normals);
                        int previous = corner(group, part[2], positions, uvs, normals);
                        for (int i = 3; i < part.length; i++) {
                            int next = corner(group, part[i], positions, uvs, normals);
                            group.indices.add(first);
                            group.indices.add(previous);
                            group.indices.add(next);
                            previous = next;
                        }
                    }
                    default -> { }
                }
            } catch (IndexOutOfBoundsException | NumberFormatException e) {
                throw new AssetException(name + ": invalid OBJ line " + number, e);
            }
        }
        groups.forEach((materialName, group) -> {
            float[] vertices = floats(group.positions);
            int[] indices = group.indices.stream().mapToInt(Integer::intValue).toArray();
            float[] normal = group.missingNormals ? Geometry.normals(vertices, indices) : floats(group.normals);
            model.materials.add(materials.getOrDefault(materialName, new ModelData.Material(materialName, 1, 1, 1, 1, -1, 0, false)));
            model.primitives.add(new ModelData.Primitive(0, -1, model.materials.size() - 1, vertices, normal, floats(group.uvs), indices, null, null));
        });
        if (model.primitives.isEmpty()) throw new AssetException(name + ": the OBJ file has no faces");
        return model;
    }

    private static int corner(Group group, String text, List<float[]> positions, List<float[]> uvs, List<float[]> normals) {
        Integer known = group.corners.get(text);
        if (known != null) return known;
        String[] part = text.split("/", -1);
        add(group.positions, positions.get(index(part[0], positions.size())));
        if (part.length > 1 && !part[1].isEmpty()) {
            float[] uv = uvs.get(index(part[1], uvs.size()));
            add(group.uvs, new float[] {uv[0], 1 - uv[1]});
        } else {
            add(group.uvs, new float[2]);
        }
        if (part.length > 2 && !part[2].isEmpty()) {
            add(group.normals, normals.get(index(part[2], normals.size())));
        } else {
            group.missingNormals = true;
            add(group.normals, new float[3]);
        }
        int result = group.corners.size();
        group.corners.put(text, result);
        return result;
    }

    /** OBJ counts from 1, and negative numbers count back from the last element. */
    private static int index(String text, int size) {
        int value = Integer.parseInt(text);
        return value < 0 ? size + value : value - 1;
    }

    private static void readMaterials(ModelData model, String file, Siblings siblings, Map<String, ModelData.Material> out) {
        byte[] bytes;
        try {
            bytes = siblings.read(file);
        } catch (AssetException e) {
            model.warnings.add("Missing material library " + file);
            return;
        }
        String name = null;
        for (String line : new String(bytes, StandardCharsets.UTF_8).split("\\R")) {
            String[] part = line.trim().split("\\s+");
            if (part[0].equals("newmtl")) {
                name = line.trim().substring(6).trim();
                out.put(name, new ModelData.Material(name, 1, 1, 1, 1, -1, 0, false));
            } else if (name != null && part[0].equals("Kd")) {
                float[] c = numbers(part, 3);
                ModelData.Material old = out.get(name);
                out.put(name, new ModelData.Material(name, c[0], c[1], c[2], old.alpha(), old.texture(), 0, false, old.roughness(), old.metallic()));
            } else if (name != null && part[0].equals("d")) {
                ModelData.Material old = out.get(name);
                out.put(name, new ModelData.Material(name, old.red(), old.green(), old.blue(), Float.parseFloat(part[1]), old.texture(), 0, false, old.roughness(), old.metallic()));
            } else if (name != null && part.length > 1 && (part[0].equals("Ns") || part[0].equals("Pr") || part[0].equals("Pm"))) {
                ModelData.Material old = out.get(name);
                float value = Float.parseFloat(part[1]);
                // Ns is the shine of the old format, from 0 to 1000.
                float rough = part[0].equals("Pr") ? value : part[0].equals("Ns") ? (float) Math.pow(2 / (Math.max(0, value) + 2), 0.25) : old.roughness();
                out.put(name, new ModelData.Material(name, old.red(), old.green(), old.blue(), old.alpha(), old.texture(), 0, false, rough, part[0].equals("Pm") ? value : old.metallic()));
            } else if (name != null && part[0].equals("map_Kd")) {
                String path = line.trim().substring(6).trim();
                ModelData.Material old = out.get(name);
                byte[] image;
                try {
                    image = siblings.read(path.replace('\\', '/'));
                } catch (AssetException e) {
                    model.warnings.add("Missing texture " + path);
                    continue;
                }
                model.add(new ModelData.Texture(path, image));
                out.put(name, new ModelData.Material(name, old.red(), old.green(), old.blue(), old.alpha(), model.textures.size() - 1, 0, false, old.roughness(), old.metallic()));
            }
        }
    }

    private static float[] numbers(String[] part, int count) {
        float[] result = new float[count];
        for (int i = 0; i < count; i++) result[i] = Float.parseFloat(part[i + 1]);
        return result;
    }

    private static void add(List<Float> list, float[] values) {
        for (float value : values) list.add(value);
    }

    private static float[] floats(List<Float> list) {
        float[] result = new float[list.size()];
        for (int i = 0; i < result.length; i++) result[i] = list.get(i);
        return result;
    }
}
