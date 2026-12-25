package dev.deritu.blockgine.fabric;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Finds the frames that a player would notice and what they were doing, for the self test. Another thread looks at the one that draws
 * every two milliseconds, so nothing in the engine has to know about it.
 */
final class SlowFrames {
    /** Milliseconds from which a frame is noticed, when the others are faster. */
    private static final double SLOW = 25;
    private static final String PICTURES = "own pictures";
    /** What a call is for. The first line that is anywhere in the stack wins. */
    private static final String[][] WORK = {{PICTURES, "SelfTest.picture", "Screenshot."}, {"rays", "RayTracer.", "SceneRenderer.trace"},
            {"pipelines", "Pipeline", "GlslCompiler", "Shaderc", "ShaderManager"}, {"garbage", "System.gc"},
            {"making textures", "SceneRenderer.image", "SceneRenderer.texture", "Sprite.decode", "Lettering.", "NativeImage."}, {"uploading", "SceneRenderer.upload"},
            {"baking", "BakedMesh.<init>"}, {"importing", "AssetDatabase.model"}, {"reading", "AssetDatabase.", "GuiSprites."}, {"sounds", "SoundEngine", "MusicManager", "MinecraftAudio"},
            {"rules", "GameServer.tick"}, {"view", "DepthsView.", "PluginMatch.", "EditorView."}, {"drawing", "SceneRenderer.render"},
            {"waiting", "swapBuffers", "SwapBuffers", "present", "limitDisplayFPS", "waitForFence", "vkWait", "acquireNextTexture", "glClientWait", "glFenceSync", "GpuFence", "Surface"},
            {"engine", "EngineScreen."}, {"Minecraft", "net.minecraft", "com.mojang"}};

    private final Thread drawing = Thread.currentThread();
    private final List<StackTraceElement[]> samples = new ArrayList<>();
    private final com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    private final Map<String, double[]> worst = new TreeMap<>();
    private String doing = "opening";
    private long began, allocated, pictures;
    private double pauses, garbage, own, usual, longest;
    private int frames, collections;

    SlowFrames() {
        Thread.ofPlatform().daemon().name("Blockgine slow frames").start(() -> {
            while (true) {
                try {
                    Thread.sleep(2);
                } catch (InterruptedException e) {
                    return;
                }
                StackTraceElement[] stack = drawing.getStackTrace();
                synchronized (samples) {
                    // A pause for a minute is not worth a gigabyte.
                    if (samples.size() < 5000) samples.add(stack);
                }
            }
        });
    }

    /** What the self test does from now on. */
    void doing(String what) {
        doing = what;
    }

    /** Time that only the self test spends. */
    void picture(long nanos) {
        pictures += nanos;
    }

    /** The garbage collectors that stop the game. Some have another one that counts the work they do meanwhile. */
    private static final List<GarbageCollectorMXBean> COLLECTORS = ManagementFactory.getGarbageCollectorMXBeans().stream().filter(c -> !c.getName().endsWith("Cycles")).toList();

    private static double paused() {
        double all = 0;
        for (GarbageCollectorMXBean collector : COLLECTORS) all += collector.getCollectionTime();
        return all;
    }

    /** The screen of the engine is done, and the rest of the frame is of Minecraft. */
    void engine() {
        if (began != 0) own += threads.getCurrentThreadAllocatedBytes() - allocated;
    }

    /** One frame ends here and the next one begins. */
    void frame() {
        long now = System.nanoTime(), bytes = threads.getCurrentThreadAllocatedBytes();
        double millis = began == 0 ? 0 : (now - began - pictures) / 1e6, pause = paused();
        List<StackTraceElement[]> seen;
        synchronized (samples) {
            seen = List.copyOf(samples);
            samples.clear();
        }
        // Pictures are read back some frames after they were asked for.
        long own = millis < SLOW ? 0 : seen.stream().filter(stack -> kind(stack).equals(PICTURES)).count();
        if (own > 0) millis *= 1 - (double) own / seen.size();
        // A graphics card that is slow all the time is not a hitch, and would fill the log.
        usual += (Math.min(millis, 100) - usual) * 0.05;
        boolean slow = millis > SLOW && millis > usual * 1.6;
        if (pause > pauses) {
            collections++;
            longest = Math.max(longest, pause - pauses);
        }
        // The other thread was stopped too, so the time went neither to the engine nor to waiting for the graphics card.
        String stopped = millis > SLOW * 4 && seen.size() * 20 < millis ? " (the whole process was stopped)" : "";
        if (slow) BlockgineClient.LOG.info("Slow frame: {} ms while {}: {}{}", Math.round(millis), doing, reasons(seen, pause - pauses), stopped);
        if (began != 0) {
            double[] most = worst.computeIfAbsent(doing, k -> new double[2]);
            most[0] = Math.max(most[0], millis);
            if (slow) most[1]++;
            garbage += bytes - allocated;
            frames++;
        }
        pictures = 0;
        pauses = paused();
        allocated = threads.getCurrentThreadAllocatedBytes();
        began = System.nanoTime();
    }

    /** Milliseconds by kind of work, and the most seen place of our own code or, without any, of Minecraft. */
    private static String reasons(List<StackTraceElement[]> seen, double pause) {
        Map<String, Integer> kinds = new TreeMap<>(), places = new TreeMap<>();
        for (StackTraceElement[] stack : seen) {
            String kind = kind(stack), place = stack.length == 0 ? "?" : name(stack[0]);
            if (kind.equals(PICTURES)) continue;
            kinds.merge(kind, 1, Integer::sum);
            StringBuilder way = new StringBuilder(place);
            int ours = 0;
            for (StackTraceElement each : stack) if (each.getClassName().startsWith("dev.deritu") && !name(each).equals(place) && ours++ < 3) way.append(" < ").append(name(each));
            for (StackTraceElement each : stack) if (ours == 0 && each.getClassName().startsWith("net.minecraft") && !name(each).equals(place)) {
                way.append(" < ").append(name(each));
                break;
            }
            places.merge(way.toString(), 1, Integer::sum);
        }
        String text = String.join(", ", top(kinds, 6)) + " | " + String.join(" ; ", top(places, 4));
        return pause > 0 ? "garbage collection " + Math.round(pause) + " ms, " + text : text;
    }

    private static String kind(StackTraceElement[] stack) {
        for (String[] work : WORK) for (int i = 1; i < work.length; i++) for (StackTraceElement each : stack) {
            if ((each.getClassName() + "." + each.getMethodName()).contains(work[i])) return work[0];
        }
        return "other";
    }

    private static String name(StackTraceElement call) {
        return call.getClassName().substring(call.getClassName().lastIndexOf('.') + 1) + "." + call.getMethodName() + ":" + call.getLineNumber();
    }

    private static List<String> top(Map<String, Integer> counts, int most) {
        return counts.entrySet().stream().sorted(Comparator.comparingInt(e -> -e.getValue())).limit(most).map(e -> e.getKey() + " x" + e.getValue()).toList();
    }

    /** What the frames since the last call left for the garbage collector. */
    String garbage() {
        String text = String.format(Locale.ROOT, "%.0f KB of garbage per frame, %.0f of them in the engine", frames == 0 ? 0 : garbage / frames / 1024, frames == 0 ? 0 : own / frames / 1024);
        garbage = own = frames = 0;
        return text;
    }

    void report() {
        BlockgineClient.LOG.info("Garbage collector {}: {} frames with a pause, the longest of {} ms", String.join(" and ", COLLECTORS.stream().map(GarbageCollectorMXBean::getName).toList()), collections, Math.round(longest));
        worst.forEach((what, most) -> BlockgineClient.LOG.info("Worst frame while {}: {} ms, {} slow", what, Math.round(most[0]), (int) most[1]));
    }
}
