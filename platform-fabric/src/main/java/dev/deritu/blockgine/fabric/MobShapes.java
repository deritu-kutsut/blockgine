package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.deritu.blockgine.minecraft.MinecraftModels.Face;
import dev.deritu.blockgine.minecraft.MinecraftModels.Part;
import java.util.ArrayList;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.resources.Identifier;

/** The shapes of the mobs of Minecraft, which are in its code. They are read again each time and never kept. */
public final class MobShapes {
    private MobShapes() {}

    /** A layer such as {@code zombie} or {@code sheep#wool}, or null when this Minecraft has none like that. */
    public static Part read(EntityModelSet models, String layer) {
        String[] names = layer.split("#", 2);
        Identifier mob = Identifier.tryBuild("minecraft", names[0]);
        if (mob == null) return null;
        ModelPart root;
        try {
            root = models.bakeLayer(new ModelLayerLocation(mob, names.length > 1 ? names[1] : "main"));
        } catch (IllegalArgumentException e) {
            return null;
        }
        Part shape = part("root", root);
        // A part does not say which ones it has, but it says the way to each box.
        root.visit(new PoseStack(), (pose, path, index, cube) -> {
            Part at = shape;
            ModelPart from = root;
            for (String name : path.split("/")) {
                if (name.isEmpty()) continue;
                from = from.getChild(name);
                Part next = null;
                for (Part child : at.children()) if (child.name().equals(name)) next = child;
                if (next == null) at.children().add(next = part(name, from));
                at = next;
            }
            for (ModelPart.Polygon polygon : cube.polygons) at.faces().add(face(polygon));
        });
        return shape;
    }

    private static Part part(String name, ModelPart part) {
        PartPose pose = part.getInitialPose();
        return new Part(name, pose.x(), pose.y(), pose.z(), pose.xRot(), pose.yRot(), pose.zRot(), pose.xScale(), pose.yScale(), pose.zScale(), new ArrayList<>(), new ArrayList<>());
    }

    private static Face face(ModelPart.Polygon polygon) {
        ModelPart.Vertex[] vertices = polygon.vertices();
        float[] corners = new float[vertices.length * 5];
        for (int i = 0; i < vertices.length; i++) {
            ModelPart.Vertex v = vertices[i];
            corners[i * 5] = v.x();
            corners[i * 5 + 1] = v.y();
            corners[i * 5 + 2] = v.z();
            corners[i * 5 + 3] = v.u();
            corners[i * 5 + 4] = v.v();
        }
        return new Face(corners, polygon.normal().x(), polygon.normal().y(), polygon.normal().z());
    }
}
