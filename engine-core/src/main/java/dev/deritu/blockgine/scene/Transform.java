package dev.deritu.blockgine.scene;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class Transform {
    public final Vector3f position = new Vector3f();
    public final Quaternionf rotation = new Quaternionf();
    public final Vector3f scale = new Vector3f(1);

    public Matrix4f matrix(Matrix4f out) {
        return out.translationRotateScale(position, rotation, scale);
    }

    /** Turns around the vertical axis. Zero faces +Z, which is where glTF models look. */
    public void yaw(float radians) {
        rotation.rotationY(radians);
    }
}
