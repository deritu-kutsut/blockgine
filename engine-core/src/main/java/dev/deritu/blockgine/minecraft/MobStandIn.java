package dev.deritu.blockgine.minecraft;

import dev.deritu.blockgine.minecraft.MinecraftModels.Face;
import dev.deritu.blockgine.minecraft.MinecraftModels.Part;
import dev.deritu.blockgine.minecraft.Mobs.Mob;
import java.util.ArrayList;
import java.util.List;

/** Plain boxes about as large as a mob, with the names of its main parts, for where there is no Minecraft: the tests and a server alone. */
final class MobStandIn {
    private MobStandIn() {}

    static Part of(Mob mob) {
        float w = mob.width() / mob.scale() * 16, h = mob.height() / mob.scale() * 16;
        List<Part> parts = new ArrayList<>();
        switch (mob.body()) {
            case HUMANOID, ZOMBIE, CASTER, GOLEM, WARDEN, VILLAGER, BIPED -> {
                // The figure of a person, stretched to the height.
                float s = h / 32;
                parts.add(part("head", 0, 24 - h, 0, -4 * s, 0, -4 * s, 8 * s, 8 * s, 8 * s));
                parts.add(part("body", 0, 24 - 24 * s, 0, -4 * s, 0, -2 * s, 8 * s, 12 * s, 4 * s));
                parts.add(part("right_leg", -2 * s, 24 - 12 * s, 0, -2 * s, 0, -2 * s, 4 * s, 12 * s, 4 * s));
                parts.add(part("left_leg", 2 * s, 24 - 12 * s, 0, -2 * s, 0, -2 * s, 4 * s, 12 * s, 4 * s));
                parts.add(part("right_arm", -5 * s, 24 - 22 * s, 0, -3 * s, -2 * s, -2 * s, 4 * s, 12 * s, 4 * s));
                parts.add(part("left_arm", 5 * s, 24 - 22 * s, 0, -s, -2 * s, -2 * s, 4 * s, 12 * s, 4 * s));
            }
            case QUADRUPED, SPIDER -> {
                float leg = h * 0.45f, thick = w / 4;
                parts.add(part("head", 0, 24 - h * 0.8f, -w / 2, -w / 4, -h * 0.2f, -w / 2, w / 2, h * 0.5f, w / 2));
                parts.add(part("body", 0, 24 - h, 0, -w / 2, 0, -w / 2, w, h * 0.55f, w * 1.2f));
                for (String side : List.of("right", "left")) {
                    for (String end : List.of("front", "hind")) {
                        parts.add(part(side + "_" + end + "_leg", side.equals("right") ? -w / 3 : w / 3, 24 - leg, end.equals("front") ? -w / 3 : w / 2, -thick / 2, 0, -thick / 2, thick, leg, thick));
                    }
                }
            }
            default -> {
                parts.add(part("body", 0, 24 - h, 0, -w / 2, 0, -w / 2, w, h, w));
                parts.add(part("head", 0, 24 - h * 0.7f, -w / 2, -w / 4, -h / 8, -w / 8, w / 2, h / 4, w / 8));
            }
        }
        return new Part("root", 0, 0, 0, 0, 0, 0, 1, 1, 1, List.of(), parts);
    }

    private static Part part(String name, float px, float py, float pz, float x, float y, float z, float w, float h, float d) {
        return new Part(name, px, py, pz, 0, 0, 0, 1, 1, 1, box(x, y, z, w, h, d), List.of());
    }

    static List<Face> box(float x, float y, float z, float w, float h, float d) {
        List<Face> faces = new ArrayList<>();
        for (int side = 0; side < 6; side++) {
            int axis = side / 2, one = (axis + 1) % 3, two = (axis + 2) % 3;
            float[] from = {x, y, z}, long_ = {w, h, d}, corners = new float[20], out = new float[3];
            out[axis] = side % 2 == 0 ? -1 : 1;
            for (int i = 0; i < 4; i++) {
                int right = i == 2 || i == 3 ? 1 : 0, down = i == 1 || i == 2 ? 1 : 0;
                corners[i * 5 + axis] = from[axis] + (side % 2) * long_[axis];
                corners[i * 5 + one] = from[one] + right * long_[one];
                corners[i * 5 + two] = from[two] + down * long_[two];
                corners[i * 5 + 3] = right;
                corners[i * 5 + 4] = down;
            }
            faces.add(new Face(corners, out[0], out[1], out[2]));
        }
        return faces;
    }
}
