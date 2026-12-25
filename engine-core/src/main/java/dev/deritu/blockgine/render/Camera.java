package dev.deritu.blockgine.render;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** A perspective camera that looks at a point from a distance, which covers isometric-style and third-person views. */
public final class Camera {
    public final Vector3f target = new Vector3f();
    /** Radians. Pitch 0 looks along the floor and PI/2 straight down; yaw 0 looks towards -Z. */
    public float yaw, pitch = 0.9f, distance = 20, fov = 0.6f, near = 0.5f, far = 120;
    /** How many the picture has from top to bottom, which says how much detail can be seen. A platform keeps it up to date. */
    public float pixels = 1080;
    /** How much of each shake is seen, from 0 to 1. The player chooses it. */
    public float shakes = 1;
    private float shake;

    /** Moves the target smoothly; the result does not depend on the frame rate. */
    public void follow(float x, float y, float z, float sharpness, float seconds) {
        target.lerp(new Vector3f(x, y, z), 1 - (float) Math.exp(-sharpness * seconds));
        shake = Math.max(0, shake - seconds * 2);
    }

    /** From 0 to 1. */
    public void shake(float strength) {
        shake = Math.max(shake, strength);
    }

    public Vector3f position() {
        float flat = (float) Math.cos(pitch) * distance;
        return new Vector3f((float) Math.sin(yaw) * flat, (float) Math.sin(pitch) * distance, (float) Math.cos(yaw) * flat).add(target);
    }

    public Matrix4f view(float time) {
        float offset = shake * shake * 0.35f * shakes;
        Vector3f eye = position().add((float) Math.sin(time * 71) * offset, (float) Math.sin(time * 83 + 1) * offset, 0);
        return new Matrix4f().lookAt(eye, new Vector3f(target), new Vector3f(0, 1, 0));
    }

    /** Projection with the usual depth order. A platform that reverses depth swaps near and far. */
    public Matrix4f projection(float aspect) {
        return new Matrix4f().perspective(fov, aspect, near, far);
    }

    /** Pixel position of a world point, or null when it is behind the camera. */
    public Vector3f project(Vector3f world, float width, float height) {
        Vector4f clip = projection(width / height).mul(view(0)).transform(new Vector4f(world, 1));
        if (clip.w <= 0) return null;
        return new Vector3f((clip.x / clip.w + 1) / 2 * width, (1 - clip.y / clip.w) / 2 * height, clip.w);
    }

    /** The line behind a pixel: where it starts and its direction, of length 1. */
    public Vector3f[] ray(float x, float y, float width, float height) {
        Matrix4f inverse = projection(width / height).mul(view(0)).invert();
        Vector3f a = inverse.transformProject(new Vector3f(x / width * 2 - 1, 1 - y / height * 2, -1));
        Vector3f b = inverse.transformProject(new Vector3f(x / width * 2 - 1, 1 - y / height * 2, 1));
        return new Vector3f[] {a, b.sub(a).normalize()};
    }

    /** Where the pixel touches the horizontal plane at that height, or null if it points at the sky. */
    public Vector3f pointOnPlane(float x, float y, float width, float height, float planeY) {
        Matrix4f inverse = projection(width / height).mul(view(0)).invert();
        Vector3f a = inverse.transformProject(new Vector3f(x / width * 2 - 1, 1 - y / height * 2, -1));
        Vector3f b = inverse.transformProject(new Vector3f(x / width * 2 - 1, 1 - y / height * 2, 1));
        b.sub(a);
        if (Math.abs(b.y) < 1e-6f) return null;
        float t = (planeY - a.y) / b.y;
        if (t < 0) return null;
        b.mul(t).add(a);
        b.y = planeY;
        return b;
    }
}
