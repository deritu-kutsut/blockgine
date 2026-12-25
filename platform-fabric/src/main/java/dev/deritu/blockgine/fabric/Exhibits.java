package dev.deritu.blockgine.fabric;

import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.asset.GltfImporter;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.render.LightRig;
import dev.deritu.blockgine.render.ModelInstance;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.RenderView;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.function.IntBinaryOperator;
import javax.imageio.ImageIO;
import org.joml.Matrix4f;

/** Models made by code, as glTF files that go through the importer like the ones of anybody else, and a place to see them. For the tests and the {@link SelfTest}. */
public final class Exhibits implements RenderView {
    /** Writes a glTF file with everything inside. */
    private static final class File {
        private final ByteArrayOutputStream data = new ByteArrayOutputStream();
        private final List<String> views = new ArrayList<>(), accessors = new ArrayList<>(), images = new ArrayList<>(), materials = new ArrayList<>(), primitives = new ArrayList<>();
        String nodes = "{\"mesh\":0}", rest = "";

        private int bytes(ByteBuffer from) {
            views.add("{\"buffer\":0,\"byteOffset\":" + data.size() + ",\"byteLength\":" + from.capacity() + "}");
            data.writeBytes(from.array());
            return views.size() - 1;
        }

        int floats(String type, int width, float... values) {
            ByteBuffer out = ByteBuffer.allocate(values.length * 4).order(ByteOrder.LITTLE_ENDIAN);
            out.asFloatBuffer().put(values);
            accessors.add("{\"bufferView\":" + bytes(out) + ",\"componentType\":5126,\"type\":\"" + type + "\",\"count\":" + values.length / width + "}");
            return accessors.size() - 1;
        }

        int whole(String type, int width, int... values) {
            // Four small numbers for joints and large ones for triangles.
            ByteBuffer out = ByteBuffer.allocate(values.length * (width == 4 ? 1 : 4)).order(ByteOrder.LITTLE_ENDIAN);
            for (int value : values) if (width == 4) out.put((byte) value); else out.putInt(value);
            accessors.add("{\"bufferView\":" + bytes(out) + ",\"componentType\":" + (width == 4 ? 5121 : 5125) + ",\"type\":\"" + type + "\",\"count\":" + values.length / width + "}");
            return accessors.size() - 1;
        }

        int image(int side, IntBinaryOperator color) {
            BufferedImage image = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < side; y++) for (int x = 0; x < side; x++) image.setRGB(x, y, color.applyAsInt(x, y));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try {
                ImageIO.write(image, "png", out);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            images.add("{\"uri\":\"data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray()) + "\"}");
            return images.size() - 1;
        }

        void material(String text) {
            materials.add(text);
        }

        void primitive(Shape shape, int material, String more) {
            primitives.add("{\"attributes\":{\"POSITION\":" + floats("VEC3", 3, shape.positions) + ",\"NORMAL\":" + floats("VEC3", 3, shape.normals) + ",\"TEXCOORD_0\":" + floats("VEC2", 2, shape.uvs) + more
                    + "},\"indices\":" + whole("SCALAR", 1, shape.indices) + ",\"material\":" + material + "}");
        }

        byte[] made() {
            StringBuilder textures = new StringBuilder();
            for (int i = 0; i < images.size(); i++) textures.append(i == 0 ? "" : ",").append("{\"source\":").append(i).append('}');
            return ("{\"asset\":{\"version\":\"2.0\"},\"scene\":0,\"scenes\":[{\"nodes\":[0]}],\"nodes\":[" + nodes + "],\"meshes\":[{\"primitives\":[" + String.join(",", primitives) + "]}],\"materials\":["
                    + String.join(",", materials) + "],\"textures\":[" + textures + "],\"images\":[" + String.join(",", images) + "],\"accessors\":[" + String.join(",", accessors) + "],\"bufferViews\":["
                    + String.join(",", views) + "]" + rest + ",\"buffers\":[{\"byteLength\":" + data.size() + ",\"uri\":\"data:application/octet-stream;base64," + Base64.getEncoder().encodeToString(data.toByteArray()) + "\"}]}")
                    .getBytes(StandardCharsets.UTF_8);
        }
    }

    private record Shape(float[] positions, float[] normals, float[] uvs, int[] indices) {}

    private interface Surface {
        /** Position for two numbers from 0 to 1: how far around from left to right, and how far down. */
        float[] at(double across, double down);
    }

    /** A net of squares. {@code from} and {@code to} are the rows, and the image is seen {@code times} times along each side. */
    private static Shape net(Surface surface, int columns, int rows, int from, int to, float timesAcross, float timesDown) {
        int width = columns + 1, count = width * (to - from + 1);
        float[] positions = new float[count * 3], normals = new float[count * 3], uvs = new float[count * 2];
        int[] indices = new int[columns * (to - from) * 6];
        for (int v = 0; v < count; v++) {
            double a = (double) (v % width) / columns, b = (double) (v / width + from) / rows, step = 1e-4;
            // The seam is in the same place at both sides.
            float[] p = surface.at(v % width == columns ? 0 : a, b), l = surface.at(a - step, b), r = surface.at(a + step, b), t = surface.at(a, Math.max(0, b - step)), u = surface.at(a, Math.min(1, b + step));
            if (surface.at(0, b)[0] != surface.at(1, b)[0] && Math.abs(surface.at(0, b)[0] - surface.at(1, b)[0]) > 1e-3) p = surface.at(a, b);
            float x1 = r[0] - l[0], y1 = r[1] - l[1], z1 = r[2] - l[2], x2 = t[0] - u[0], y2 = t[1] - u[1], z2 = t[2] - u[2];
            float x = y1 * z2 - z1 * y2, y = z1 * x2 - x1 * z2, z = x1 * y2 - y1 * x2, length = (float) Math.sqrt(x * x + y * y + z * z);
            if (length < 1e-12f) {
                y = b < 0.5 ? 1 : -1;
                length = 1;
                x = z = 0;
            }
            for (int k = 0; k < 3; k++) positions[v * 3 + k] = p[k];
            normals[v * 3] = x / length;
            normals[v * 3 + 1] = y / length;
            normals[v * 3 + 2] = z / length;
            uvs[v * 2] = (float) a * timesAcross;
            uvs[v * 2 + 1] = (float) b * timesDown;
        }
        for (int row = 0, i = 0; row < to - from; row++) for (int column = 0; column < columns; column++) {
            int a = row * width + column, b = a + width;
            for (int v : new int[] {a, b, a + 1, a + 1, b, b + 1}) indices[i++] = v;
        }
        return new Shape(positions, normals, uvs, indices);
    }

    private static Shape ball(float x) {
        return ball(x, 0.75f, 0);
    }

    private static Shape ball(float x, float y, float z) {
        return net((a, b) -> new float[] {x + 0.6f * (float) (Math.sin(a * 2 * Math.PI) * Math.sin(b * Math.PI)), y + 0.6f * (float) Math.cos(b * Math.PI),
                z + 0.6f * (float) (Math.cos(a * 2 * Math.PI) * Math.sin(b * Math.PI))}, 40, 20, 0, 20, 4, 2);
    }

    /** Round studs that come out of the surface, 4 along each side, as a normal map whose green goes up. */
    private static int stud(int x, int y, int side) {
        double cell = side / 4.0, dx = (x + 0.5) % cell / cell * 2 - 1, dy = (y + 0.5) % cell / cell * 2 - 1, far = Math.sqrt(dx * dx + dy * dy) / 0.8;
        double nx = far < 1 ? dx / 0.8 * 0.75 : 0, ny = far < 1 ? -dy / 0.8 * 0.75 : 0, nz = Math.sqrt(1 - nx * nx - ny * ny);
        return 0xFF000000 | (int) Math.round(128 + nx * 127) << 16 | (int) Math.round(128 + ny * 127) << 8 | (int) Math.round(128 + nz * 127);
    }

    /**
     * From left to right: a ball with studs, one with squares of rough and polished gold, one with lines of light, one with all of it, and one without images.
     * Behind them, a wall with the same studs whose right half has the image mirrored: all of its studs must come out.
     */
    public static byte[] materials() {
        File file = new File();
        int side = 128;
        int normal = file.image(side, (x, y) -> stud(x, y, side));
        // Red says nothing in this image. A model that reads it by mistake is seen at once.
        int surface = file.image(side, (x, y) -> 0xFF0000 | (((x * 8 / side + y * 8 / side) % 2 == 0 ? 0x18 : 0xD0) << 8) | (y * 4 / side % 2 == 0 ? 0xFF : 0));
        int light = file.image(side, (x, y) -> y * 16 / side % 4 == 0 ? x * 2 / side == 0 ? 0x30E0FF : 0xFF9030 : 0);
        String bumps = "\"normalTexture\":{\"index\":" + normal + "}", shine = "\"metallicRoughnessTexture\":{\"index\":" + surface + "}", own = "\"emissiveFactor\":[1,1,1],\"emissiveTexture\":{\"index\":" + light + "}";
        file.material("{\"name\":\"studs\"," + bumps + ",\"pbrMetallicRoughness\":{\"baseColorFactor\":[0.75,0.25,0.2,1],\"metallicFactor\":0,\"roughnessFactor\":0.45}}");
        file.material("{\"name\":\"gold\",\"pbrMetallicRoughness\":{\"baseColorFactor\":[1,0.78,0.35,1]," + shine + "}}");
        file.material("{\"name\":\"light\"," + own + ",\"pbrMetallicRoughness\":{\"baseColorFactor\":[0.15,0.15,0.18,1],\"metallicFactor\":0,\"roughnessFactor\":0.9}}");
        file.material("{\"name\":\"all\"," + bumps + "," + own + ",\"pbrMetallicRoughness\":{\"baseColorFactor\":[0.8,0.8,0.85,1]," + shine + "}}");
        file.material("{\"name\":\"plain\",\"pbrMetallicRoughness\":{\"baseColorFactor\":[0.75,0.25,0.2,1],\"metallicFactor\":0,\"roughnessFactor\":0.45}}");
        for (int i = 0; i < 5; i++) file.primitive(ball((i - 2) * 1.5f), i, "");
        Shape wall = net((a, b) -> new float[] {(float) a * 7.4f - 3.7f, 3.4f - (float) b * 1.6f, -1.4f}, 2, 1, 0, 1, 8, 1.6f);
        // From the middle on, the image goes back.
        for (int v = 0; v < wall.uvs.length / 2; v++) if (v % 3 == 2) wall.uvs[v * 2] = 0;
        file.primitive(wall, 0, "");
        return file.made();
    }

    /**
     * A tall vase with waves, open on top, with a seam of its image and two materials. Four bones sway it. It has {@code columns} x {@code rows} x 2 triangles.
     */
    public static byte[] vase(int columns, int rows) {
        File file = new File();
        file.image(64, (x, y) -> (x / 8 + y / 8) % 2 == 0 ? 0xC07040 : 0xE0B080);
        file.material("{\"name\":\"clay\",\"pbrMetallicRoughness\":{\"baseColorTexture\":{\"index\":0},\"metallicFactor\":0,\"roughnessFactor\":0.7}}");
        file.material("{\"name\":\"glaze\",\"pbrMetallicRoughness\":{\"baseColorFactor\":[0.2,0.45,0.65,1],\"metallicFactor\":0,\"roughnessFactor\":0.2}}");
        Surface surface = (a, b) -> {
            double turn = a * 2 * Math.PI, high = 1 - b, radius = 0.42 + 0.16 * Math.sin(high * 5.2) + 0.025 * Math.cos(turn * 9 + high * 7) + 0.004 * Math.sin(turn * 40) * Math.sin(high * 90);
            return new float[] {(float) (radius * Math.sin(turn)), (float) (high * 2), (float) (radius * Math.cos(turn))};
        };
        for (int part = 0; part < 2; part++) {
            Shape shape = net(surface, columns, rows, part == 0 ? 0 : rows / 2, part == 0 ? rows / 2 : rows, 6, 6);
            int count = shape.positions.length / 3;
            int[] joints = new int[count * 4];
            float[] weights = new float[count * 4];
            for (int v = 0; v < count; v++) {
                float along = Math.clamp(shape.positions[v * 3 + 1] / 2 * 3, 0, 2.9999f);
                joints[v * 4] = (int) along;
                joints[v * 4 + 1] = (int) along + 1;
                weights[v * 4 + 1] = along - (int) along;
                weights[v * 4] = 1 - weights[v * 4 + 1];
            }
            file.primitive(shape, part, ",\"JOINTS_0\":" + file.whole("VEC4", 4, joints) + ",\"WEIGHTS_0\":" + file.floats("VEC4", 4, weights));
        }
        file.nodes = "{\"children\":[1,2]},{\"mesh\":0,\"skin\":0},{\"name\":\"bone0\",\"children\":[3]},{\"name\":\"bone1\",\"translation\":[0,0.6666667,0],\"children\":[4]},{\"name\":\"bone2\",\"translation\":[0,0.6666667,0],\"children\":[5]},"
                + "{\"name\":\"bone3\",\"translation\":[0,0.6666667,0]}";
        float[] inverse = new float[64];
        for (int i = 0; i < 4; i++) {
            for (int k = 0; k < 4; k++) inverse[i * 16 + k * 5] = 1;
            inverse[i * 16 + 13] = -i * 2 / 3f;
        }
        int binds = file.floats("MAT4", 16, inverse), times = file.floats("SCALAR", 1, 0, 1, 2, 3, 4);
        float s = (float) Math.sin(0.12), c = (float) Math.cos(0.12);
        int turns = file.floats("VEC4", 4, 0, 0, 0, 1, 0, 0, s, c, 0, 0, 0, 1, 0, 0, -s, c, 0, 0, 0, 1);
        StringBuilder channels = new StringBuilder();
        for (int node = 3; node < 6; node++) channels.append(node == 3 ? "" : ",").append("{\"sampler\":0,\"target\":{\"node\":").append(node).append(",\"path\":\"rotation\"}}");
        file.rest = ",\"skins\":[{\"joints\":[2,3,4,5],\"inverseBindMatrices\":" + binds + "}],\"animations\":[{\"name\":\"sway\",\"channels\":[" + channels + "],\"samplers\":[{\"input\":" + times + ",\"output\":" + turns + "}]}]";
        return file.made();
    }

    /** Two rows of five balls, from a mirror on the left to a rough one on the right: metal behind and something like plastic in front. */
    public static byte[] polished() {
        File file = new File();
        for (int i = 0; i < 10; i++) {
            file.material("{\"name\":\"polished\",\"pbrMetallicRoughness\":{\"baseColorFactor\":" + (i < 5 ? "[0.95,0.93,0.88,1]" : "[0.1,0.12,0.16,1]") + ",\"metallicFactor\":" + (i < 5 ? 1 : 0)
                    + ",\"roughnessFactor\":" + i % 5 / 4f + "}}");
            file.primitive(ball((i % 5 - 2) * 1.6f, i < 5 ? 1.9f : 0.7f, i < 5 ? -1 : 0.8f), i, "");
        }
        return file.made();
    }

    /**
     * Four boards with the same grooves painted as occlusion: not used, half as strong, whole, and whole in an image of its own beside the one of roughness and metal.
     * The light of the lamps is the same on all of them, and only the light from everywhere changes.
     */
    public static byte[] occluded() {
        File file = new File();
        int side = 128;
        IntBinaryOperator grooves = (x, y) -> Math.min(x % 32, 31 - x % 32) < 4 || Math.min(y % 32, 31 - y % 32) < 4 ? 0x20 : 0xFF;
        int joined = file.image(side, (x, y) -> grooves.applyAsInt(x, y) << 16 | 0xB000), alone = file.image(side, (x, y) -> grooves.applyAsInt(x, y) * 0x010101), rough = file.image(64, (x, y) -> 0xFF00B000);
        for (int i = 0; i < 4; i++) {
            file.material("{\"name\":\"board\",\"pbrMetallicRoughness\":{\"baseColorFactor\":[0.8,0.7,0.55,1],\"metallicRoughnessTexture\":{\"index\":" + (i == 3 ? rough : joined) + "}}"
                    + (i == 0 ? "" : ",\"occlusionTexture\":{\"index\":" + (i == 3 ? alone : joined) + (i == 1 ? ",\"strength\":0.5" : "") + "}") + "}");
            float x = (i - 2) * 1.8f + 0.1f;
            file.primitive(net((a, b) -> new float[] {x + (float) a * 1.6f, 2.6f - (float) b * 2.4f, -0.8f * (float) (1 - b)}, 1, 1, 0, 1, 1, 1.5f), i, "");
        }
        return file.made();
    }

    /** A long floor with bumps of a few millimetres, painted twice in each metre. */
    public static byte[] bumps() {
        File file = new File();
        int side = 256;
        int normal = file.image(side, (x, y) -> {
            // Waves that meet at the edges.
            double a = 2 * Math.PI * x / side, b = 2 * Math.PI * y / side, nx = 0.35 * Math.sin(a * 16 + Math.sin(b * 3)) + 0.2 * Math.sin(b * 23), ny = 0.35 * Math.sin(b * 16 + Math.sin(a * 5)) + 0.2 * Math.sin(a * 19), nz = Math.sqrt(1 - nx * nx - ny * ny);
            return (int) Math.round(128 + nx * 127) << 16 | (int) Math.round(128 + ny * 127) << 8 | (int) Math.round(128 + nz * 127);
        });
        int color = file.image(side, (x, y) -> (x / 32 + y / 32) % 2 == 0 ? 0x8A8F98 : 0x59606C);
        file.material("{\"name\":\"floor\",\"normalTexture\":{\"index\":" + normal + "},\"pbrMetallicRoughness\":{\"baseColorTexture\":{\"index\":" + color + "},\"metallicFactor\":0,\"roughnessFactor\":0.25}}");
        file.primitive(net((a, b) -> new float[] {(float) a * 60 - 30, 0, (float) b * 90 - 80}, 30, 45, 0, 45, 120, 180), 0, "");
        return file.made();
    }

    public static ModelData read(byte[] file) {
        return new GltfImporter().load("exhibit", file, path -> null);
    }

    private final Camera camera = new Camera();
    private final LightRig lights = new LightRig();
    private final RenderQueue moving = new RenderQueue();
    private final List<RenderQueue> still = new ArrayList<>();
    private final ModelInstance[] alive = new ModelInstance[3];
    private final Page page;
    private float time;

    /** What there is to see. */
    public enum Page {
        /** Every image of a material. */
        MATERIALS,
        /** A heavy model near and far: the row on the left stays, and the one on the right sways. */
        DETAIL,
        /** Balls from a mirror to a rough one in a room with walls of colours, and a door that opens to a brighter one. */
        MIRRORS,
        /** What an image of occlusion does. */
        OCCLUSION,
        /** Fine bumps that go far away. */
        BUMPS,
        /** Eight lamps, each one with a post on both sides. */
        LAMPS
    }

    /** A flat piece, from one corner along two sides, that looks where those say. */
    private static void wall(RenderQueue queue, float x, float y, float z, float ax, float ay, float az, float bx, float by, float bz, int color, float glow) {
        float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx, length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        float[] normals = new float[12];
        for (int i = 0; i < 12; i += 3) {
            normals[i] = nx / length;
            normals[i + 1] = ny / length;
            normals[i + 2] = nz / length;
        }
        queue.add(null, new float[] {x, y, z, x + ax, y + ay, z + az, x + ax + bx, y + ay + by, z + az + bz, x + bx, y + by, z + bz}, normals, new float[8], new int[] {0, 1, 2, 0, 2, 3}, color, glow, 1, 0);
    }

    /** Without the side below, which stands on something. */
    private static void box(RenderQueue queue, float x, float y, float z, float width, float height, float depth, int color) {
        wall(queue, x, y, z + depth, width, 0, 0, 0, height, 0, color, 0);
        wall(queue, x + width, y, z, -width, 0, 0, 0, height, 0, color, 0);
        wall(queue, x + width, y, z + depth, 0, 0, -depth, 0, height, 0, color, 0);
        wall(queue, x, y, z, 0, 0, depth, 0, height, 0, color, 0);
        wall(queue, x, y + height, z + depth, width, 0, 0, 0, 0, -depth, color, 0);
    }

    /** Red to the left with a door in it, green to the right, blue behind and yellow at the back of whoever looks. */
    private void room(RenderQueue queue) {
        for (int i = 0; i < 10; i++) for (int j = 0; j < 14; j++) wall(queue, i - 5, 0, j - 2, 1, 0, 0, 0, 0, -1, (i + j) % 2 == 0 ? 0xC8C8C8 : 0x505050, 0);
        wall(queue, -5, 5, -3, 10, 0, 0, 0, 0, 14, 0xD8D8D8, 0);
        wall(queue, -5, 0, -3, 10, 0, 0, 0, 5, 0, 0x3060D0, 0);
        wall(queue, 5, 0, 11, -10, 0, 0, 0, 5, 0, 0xD0B030, 0);
        wall(queue, 5, 0, 11, 0, 0, -14, 0, 5, 0, 0x30A040, 0);
        wall(queue, -5, 0, -3, 0, 0, 2.5f, 0, 5, 0, 0xC03028, 0);
        wall(queue, -5, 0, 1.5f, 0, 0, 9.5f, 0, 5, 0, 0xC03028, 0);
        wall(queue, -5, 3, -0.5f, 0, 0, 2, 0, 2, 0, 0xC03028, 0);
        // The other room is only a bright wall behind the door.
        wall(queue, -5.6f, 0, -0.5f, 0, 0, 2, 0, 3, 0, 0xFFFFFF, 1);
        lights.points.add(new LightRig.Point(-2.5f, 4, 3, 11, 0.55f, 0.5f, 0.42f));
        lights.points.add(new LightRig.Point(2.5f, 4, 3, 11, 0.42f, 0.5f, 0.55f));
    }

    public Exhibits(Page page) {
        this.page = page;
        RenderQueue queue = new RenderQueue(moving);
        still.add(queue);
        float[] floor = {-40, 0, 10, 40, 0, 10, 40, 0, -80, -40, 0, -80};
        if (page != Page.MIRRORS && page != Page.BUMPS) queue.add(null, floor, new float[] {0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0}, new float[8], new int[] {0, 1, 2, 0, 2, 3}, 0x707880, 0, 1, 0);
        lights.fogColor.set(0.05f, 0.07f, 0.1f);
        lights.fogStart = 80;
        lights.fogEnd = 120;
        camera.far = 150;
        camera.pitch = 0.3f;
        camera.distance = 9;
        if (page == Page.MIRRORS) {
            room(queue);
            lights.sunColor.set(0);
            lights.skyColor.set(0.35f);
            lights.groundColor.set(0.3f);
            camera.target.set(0, 1.4f, 0.6f);
            camera.distance = 7;
            queue.add(new BakedMesh(read(polished())), new Matrix4f(), -1, -1, 0);
        } else if (page == Page.OCCLUSION) {
            camera.target.set(0, 1.3f, 0);
            camera.distance = 6;
            lights.sunColor.set(0.1f);
            lights.points.add(new LightRig.Point(0, 1.6f, 2, 5, 0.5f, 0.45f, 0.35f));
            queue.add(new BakedMesh(read(occluded())), new Matrix4f(), -1, -1, 0);
        } else if (page == Page.BUMPS) {
            camera.target.set(0, 0.5f, 0);
            camera.pitch = 0.16f;
            camera.distance = 8;
            // Low and in front, so that the bumps shine.
            lights.sunDirection.set(0.15f, -0.25f, 1).normalize();
            queue.add(new BakedMesh(read(bumps())), new Matrix4f(), -1, -1, 0);
        } else if (page == Page.LAMPS) {
            camera.target.set(0, 0.5f, -1);
            camera.pitch = 0.8f;
            camera.distance = 13;
            lights.sunColor.set(0.03f);
            lights.skyColor.set(0.08f);
            lights.groundColor.set(0.06f);
            for (int i = 0; i < 8; i++) {
                float x = (i % 4 - 1.5f) * 3.6f, z = i / 4 * -4 + 1.5f;
                lights.points.add(new LightRig.Point(x, 1.6f, z, 4.5f, i % 2 == 0 ? 0.9f : 0.4f, 0.6f, i % 2 == 0 ? 0.35f : 0.9f));
                box(queue, x - 1.5f, 0, z - 0.15f, 0.3f, 1.4f, 0.3f, 0xB0A890);
                box(queue, x + 1.1f, 0, z - 0.15f, 0.3f, 1.4f, 0.3f, 0xB0A890);
            }
        } else if (page == Page.DETAIL) {
            BakedMesh vase = new BakedMesh(read(vase(200, 250))).simplify();
            camera.target.set(0, 1.2f, -1);
            for (int i = 0; i < 6; i++) queue.add(vase, new Matrix4f().translation(-0.9f - i * 0.8f, 0, 3 - i * i * 1.8f), -1, -1, 0);
            for (int i = 0; i < alive.length; i++) alive[i] = ModelInstance.playing(vase, "sway");
        } else {
            camera.target.set(0, 1.5f, 0);
            lights.points.add(new LightRig.Point(-3, 3.2f, 2.5f, 8, 0.7f, 0.6f, 0.45f));
            lights.points.add(new LightRig.Point(3, 2.6f, 2.5f, 8, 0.35f, 0.5f, 0.7f));
            queue.add(new BakedMesh(read(materials())), new Matrix4f(), -1, -1, 0);
        }
    }

    Exhibits frame(float seconds) {
        time += seconds;
        for (ModelInstance each : alive) if (each != null) each.animator.update(seconds);
        return this;
    }

    @Override
    public Camera camera() {
        return camera;
    }

    @Override
    public LightRig lights() {
        return lights;
    }

    @Override
    public float time() {
        return time;
    }

    @Override
    public List<RenderQueue> still() {
        return still;
    }

    @Override
    public RenderQueue draw() {
        moving.clear();
        // Two seconds shut and two open.
        if (page == Page.MIRRORS) box(moving, -5.1f, 0, -0.5f + 2 * (float) Math.clamp(Math.sin(time * Math.PI / 2) * -4 + 0.5, 0, 1), 0.2f, 3, 2, 0x604020);
        for (int i = 0; i < alive.length; i++) if (alive[i] != null) alive[i].draw(moving, new Matrix4f().translation(0.9f + i * 2.6f, 0, 3 - i * i * 12), 0xFFFFFFFF, 0);
        return moving;
    }
}
