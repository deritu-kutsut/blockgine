package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import dev.deritu.crystaldepths.DepthsApp;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.scene.BlockGrid;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.joml.Vector3f;

/** The part of {@link SelfTest} that builds with blocks, in a new level of its own, and walks over them. */
final class BuildingTour extends Tour {
    /** The mouse and the keyboard. Places are pixels of the screen, and keys those of {@link InputConstants}. */
    interface Hands {
        DepthsApp app();

        float width();

        float height();

        void move(float x, float y);

        void button(int button, boolean down);

        void key(int key, int modifiers, boolean down);

        void type(String text);

        void drop(Path file);

        void picture(String name);

        void doing(String what);

        /** Something is not as it should. */
        void wrong(String what);
    }

    private final Path folder;
    private int step;
    private float highest;

    /** {@code folder} is where it writes the building that it drops on the window. */
    BuildingTour(Hands hands, Path folder) {
        super(hands);
        this.folder = folder;
    }

    @Override
    boolean next() {
        EditorView editor = hands.app().editor();
        switch (step++) {
            case 0 -> {
                hands.doing("building with blocks");
                press("Levels");
            }
            case 4 -> press("New free level");
            case 10 -> {
                editor.camera().target.set(6, 0, 6);
                editor.camera().yaw = 0.3f;
                editor.camera().pitch = 0.95f;
                editor.camera().distance = 20;
                key(InputConstants.KEY_B);
            }
            // The pictures of the blocks take a while.
            case 40 -> hands.picture("build-open");
            case 42 -> {
                press("Search");
                hands.type("bricks");
            }
            case 50 -> hands.picture("build-search");
            case 52 -> press("minecraft:bricks");
            case 54 -> {
                press("Search");
                for (int i = 0; i < 10; i++) key(InputConstants.KEY_BACKSPACE);
                key(InputConstants.KEY_RETURN);
                point(2.5f, 0, 2.5f);
            }
            case 74 -> {
                hands.picture("build-ghost");
                count("before the first click", 0);
            }
            case 76 -> click(LEFT);
            case 78 -> {
                is("the block that was placed", 2, 0, 2, "minecraft:bricks");
                count("after the first click", 1);
                point(2.5f, 1, 2.5f);
            }
            case 80 -> click(LEFT);
            case 82 -> {
                is("the block on top of another", 2, 1, 2, "minecraft:bricks");
                point(2.5f, 2, 2.5f);
            }
            case 84 -> click(RIGHT);
            case 86 -> count("after breaking one", 1);
            // Half a metre and then a whole one: the hero walks up both.
            case 88 -> {
                key(InputConstants.KEY_8);
                press("Line");
            }
            case 90 -> {
                point(4.5f, 0, 6.5f);
                hands.button(LEFT, true);
            }
            case 92 -> point(7.5f, 0, 6.5f);
            case 96 -> hands.picture("build-line");
            case 98 -> {
                hands.button(LEFT, false);
                count("after the line", 5);
                is("the line", 6, 0, 6, "minecraft:oak_slab[type=bottom]");
            }
            case 100 -> {
                key(InputConstants.KEY_4);
                press("Box");
            }
            case 102 -> {
                point(4.5f, 0, 3.5f);
                hands.button(LEFT, true);
            }
            case 104 -> point(7.5f, 0, 5.5f);
            case 108 -> hands.picture("build-box");
            case 110 -> {
                hands.button(LEFT, false);
                count("after the box", 17);
                is("the box", 7, 0, 5, "minecraft:cobblestone");
                press("Region");
            }
            case 112 -> {
                point(4.5f, 1, 3.5f);
                hands.button(LEFT, true);
            }
            case 114 -> point(7.5f, 1, 5.5f);
            case 116 -> {
                hands.button(LEFT, false);
                key(InputConstants.KEY_C, InputConstants.MOD_CONTROL);
            }
            case 120 -> hands.picture("build-region");
            case 122 -> {
                key(InputConstants.KEY_V, InputConstants.MOD_CONTROL);
                key(InputConstants.KEY_R);
                point(1.5f, 0, 8.5f);
            }
            case 142 -> hands.picture("build-copy");
            case 144 -> click(LEFT);
            // Four by three, a quarter later.
            case 146 -> {
                turned("after placing the copy");
                key(InputConstants.KEY_ESCAPE);
                key(InputConstants.KEY_Z, InputConstants.MOD_CONTROL);
            }
            case 148 -> {
                count("after undoing the copy", 17);
                key(InputConstants.KEY_Y, InputConstants.MOD_CONTROL);
            }
            case 150 -> turned("after doing the copy again");
            case 160 -> hands.picture("build-turned");
            case 162 -> {
                try {
                    hands.drop(building());
                } catch (IOException e) {
                    hands.wrong("the building could not be written: " + e);
                }
                point(9.5f, 0, 9.5f);
            }
            case 200 -> hands.picture("build-dropped");
            case 202 -> click(LEFT);
            case 204 -> {
                count("after placing the building", 33);
                is("the building", 8, 0, 9, "minecraft:mossy_cobblestone");
                is("the building", 9, 1, 9, "minecraft:lantern");
                key(InputConstants.KEY_ESCAPE);
                key(InputConstants.KEY_B);
            }
            case 214 -> hands.picture("build-done");
            case 216 -> {
                hands.doing("playing over blocks");
                press("Play");
            }
            case 250 -> {
                hands.picture("build-play");
                if (hands.app().session() == null) hands.wrong("the level with blocks does not start");
                hands.key(InputConstants.KEY_W, 0, true);
            }
            case 330 -> {
                hands.key(InputConstants.KEY_W, 0, false);
                hands.picture("build-walked");
                // The slabs are at 0.5 and the box at 1.
                if (!(highest > 0.9f)) hands.wrong("the hero did not walk up the blocks: the highest place was " + highest);
            }
            case 336 -> hands.app().action("leave");
            case 350 -> {
                return false;
            }
            default -> {
                if (step == 263 || step == 270 || step == 277) hands.picture("build-walk-" + step);
                var session = hands.app().session();
                EntityState hero = step < 250 || session == null ? null : session.client().entities().get(session.client().player());
                if (hero != null) highest = Math.max(highest, hero.y());
            }
        }
        return true;
    }

    private BlockGrid grid() {
        List<BlockGrid> all = hands.app().editor().editor().scene().all(BlockGrid.class);
        return all.isEmpty() ? new BlockGrid() : all.getFirst();
    }

    private void count(String when, int wanted) {
        int blocks = grid().freeze().blocks();
        if (blocks != wanted) hands.wrong("there are " + blocks + " blocks " + when + ", and not " + wanted);
    }

    private void is(String what, int x, int y, int z, String wanted) {
        String there = grid().get(x, y, z);
        if (!wanted.equals(there)) hands.wrong(what + " is " + there + " at " + x + " " + y + " " + z + ", and not " + wanted);
    }

    private void turned(String when) {
        count(when, 29);
        is("a corner of the copy", 0, 0, 6, "minecraft:cobblestone");
        is("the other corner of the copy", 2, 0, 9, "minecraft:cobblestone");
    }

    /** A wall of three blocks with a lantern on it, as a structure block saves it. */
    private Path building() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        name(out, 10, "");
        name(out, 9, "size");
        numbers(out, 3, 2, 1);
        name(out, 9, "palette");
        out.writeByte(10);
        out.writeInt(2);
        for (String block : List.of("minecraft:mossy_cobblestone", "minecraft:lantern")) {
            name(out, 8, "id");
            out.writeUTF(block);
            out.writeByte(0);
        }
        name(out, 9, "blocks");
        out.writeByte(10);
        Map<int[], Integer> blocks = Map.of(new int[] {0, 0, 0}, 0, new int[] {1, 0, 0}, 0, new int[] {2, 0, 0}, 0, new int[] {1, 1, 0}, 1);
        out.writeInt(blocks.size());
        for (var block : blocks.entrySet()) {
            name(out, 9, "pos");
            numbers(out, block.getKey());
            name(out, 3, "state");
            out.writeInt(block.getValue());
            out.writeByte(0);
        }
        out.writeByte(0);
        Files.createDirectories(folder);
        return Files.write(folder.resolve("wall.nbt"), bytes.toByteArray());
    }

    private static void name(DataOutputStream out, int type, String name) throws IOException {
        out.writeByte(type);
        out.writeUTF(name);
    }

    private static void numbers(DataOutputStream out, int... numbers) throws IOException {
        out.writeByte(3);
        out.writeInt(numbers.length);
        for (int number : numbers) out.writeInt(number);
    }
}
