package dev.deritu.blockgine.fabric;

import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Platform;
import org.lwjgl.system.windows.Kernel32;

/**
 * Works around JDK-8394484, which closes the game at random on Windows while it compiles shaders.
 *
 * <p>The shader compiler uses a lot of stack and then calls back into Java. There Java may take more stack without telling
 * Windows, and from then on native code that asks for stack writes zeros over what is in use. Making the stack grow in order
 * before entering the compiler, as Windows expects, leaves Java nothing to take on its own.
 */
public final class NativeStack {
    /** The compiler and its callbacks use about 140 KB. */
    private static final int WANTED = 512 << 10, UNTOUCHED = 256 << 10, PAGE = 4096;
    private static final long LIMITS = Platform.get() == Platform.WINDOWS ? Kernel32.getLibrary().getFunctionAddress("GetCurrentThreadStackLimits") : 0;
    private static final ThreadLocal<Boolean> GROWN = new ThreadLocal<>();
    /** Keeps the reads from being optimized away. */
    private static volatile int sink;

    private NativeStack() {}

    /** Call it before a native function that is deep and calls back into Java. Only the first time in each thread costs anything. */
    public static void grow() {
        if (LIMITS == 0 || GROWN.get() != null || Thread.currentThread().isVirtual()) return;
        GROWN.set(true);
        long low, high;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            long limits = stack.nmalloc(8, 16);
            JNI.invokePPV(limits, limits + 8, LIMITS);
            low = MemoryUtil.memGetLong(limits);
            high = MemoryUtil.memGetLong(limits + 8);
        }
        // One page after another: each read of the guard page makes Windows move it down. The end of the stack belongs to Java.
        int read = 0;
        for (long page = high - PAGE; page >= Math.max(high - WANTED, low + UNTOUCHED); page -= PAGE) read += MemoryUtil.memGetByte(page);
        sink = read;
    }
}
