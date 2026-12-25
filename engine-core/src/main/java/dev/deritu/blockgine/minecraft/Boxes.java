package dev.deritu.blockgine.minecraft;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Boxes as the creatures of Minecraft have them: measured in pixels, with Y down and the face towards -Z, and unfolded over one image.
 * Each box begins where {@code pose} says.
 */
final class Boxes {
    final Matrix4f pose = new Matrix4f();
    private final Mesh mesh;
    private final Sprite sprite;
    private final float width, height;
    private final int color;
    private final boolean cut;

    /** {@code width} and {@code height} are those that the boxes were made for; a pack may bring a larger image. Without {@code cut} the box is solid. */
    Boxes(Mesh mesh, Sprite sprite, float width, float height, int color, boolean cut) {
        this.mesh = mesh;
        this.sprite = sprite;
        this.width = width;
        this.height = height;
        this.color = color;
        this.cut = cut;
    }

    /** Moves the next boxes to a joint, and turns them in radians. */
    Boxes at(Matrix4f parent, float x, float y, float z, float turnX, float turnY, float turnZ) {
        pose.set(parent).translate(x, y, z).rotateZYX(turnZ, turnY, turnX);
        return this;
    }

    Boxes box(int u, int v, float x, float y, float z, float w, float h, float d, float grow) {
        return box(u, v, x, y, z, w, h, d, grow, false);
    }

    Boxes box(int u, int v, float x, float y, float z, float w, float h, float d, float grow, boolean mirror) {
        float x1 = x - grow, y1 = y - grow, z1 = z - grow, x2 = x + w + grow, y2 = y + h + grow, z2 = z + d + grow;
        float left = mirror ? x2 : x1, right = mirror ? x1 : x2;
        // Top left, bottom left and top right of each piece of the image.
        face(u + d, v, w, d, 0, -1, 0, left, y1, z2, left, y1, z1, right, y1, z2);
        face(u + d + w, v + d, w, -d, 0, 1, 0, left, y2, z1, left, y2, z2, right, y2, z1);
        face(u, v + d, d, h, mirror ? 1 : -1, 0, 0, left, y1, z2, left, y2, z2, left, y1, z1);
        north(u + d, v + d, left, y1, z1, right - left, y2 - y1, w, h);
        face(u + d + w, v + d, d, h, mirror ? -1 : 1, 0, 0, right, y1, z1, right, y2, z1, right, y1, z2);
        face(u + d + w + d, v + d, w, h, 0, 0, 1, right, y1, z2, right, y2, z2, left, y1, z2);
        return this;
    }

    /** Only the face that looks towards -Z. */
    Boxes north(float u, float v, float x, float y, float z, float w, float h, float imageWidth, float imageHeight) {
        face(u, v, imageWidth, imageHeight, 0, 0, -1, x, y, z, x, y + h, z, x + w, y, z);
        return this;
    }

    private void face(float u, float v, float w, float h, float nx, float ny, float nz,
                      float ax, float ay, float az, float bx, float by, float bz, float dx, float dy, float dz) {
        mesh.face(sprite, color, cut, pose.transformPosition(new Vector3f(ax, ay, az)), pose.transformPosition(new Vector3f(bx, by, bz)),
                pose.transformPosition(new Vector3f(dx, dy, dz)), u / width, v / height, (u + w) / width, (v + h) / height,
                pose.transformDirection(new Vector3f(nx, ny, nz)));
    }
}
