package dev.deritu.blockgine.fabric;

import static org.lwjgl.vulkan.KHRAccelerationStructure.*;
import static org.lwjgl.vulkan.VK12.*;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuBuffer;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import dev.deritu.blockgine.fabric.mixin.FrontendGpuDeviceAccessor;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.VertexBatch;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.IntSupplier;
import net.minecraft.util.Util;
import org.joml.Matrix4f;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.Shaderc;
import org.lwjgl.vulkan.VkAccelerationStructureBuildGeometryInfoKHR;
import org.lwjgl.vulkan.VkAccelerationStructureBuildRangeInfoKHR;
import org.lwjgl.vulkan.VkAccelerationStructureBuildSizesInfoKHR;
import org.lwjgl.vulkan.VkAccelerationStructureCreateInfoKHR;
import org.lwjgl.vulkan.VkAccelerationStructureDeviceAddressInfoKHR;
import org.lwjgl.vulkan.VkAccelerationStructureGeometryKHR;
import org.lwjgl.vulkan.VkBufferCreateInfo;
import org.lwjgl.vulkan.VkBufferDeviceAddressInfo;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkComputePipelineCreateInfo;
import org.lwjgl.vulkan.VkDescriptorBufferInfo;
import org.lwjgl.vulkan.VkDescriptorImageInfo;
import org.lwjgl.vulkan.VkDescriptorPoolCreateInfo;
import org.lwjgl.vulkan.VkDescriptorPoolSize;
import org.lwjgl.vulkan.VkDescriptorSetAllocateInfo;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBinding;
import org.lwjgl.vulkan.VkDescriptorSetLayoutCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkImageCopy;
import org.lwjgl.vulkan.VkImageCreateInfo;
import org.lwjgl.vulkan.VkImageMemoryBarrier;
import org.lwjgl.vulkan.VkImageViewCreateInfo;
import org.lwjgl.vulkan.VkMemoryAllocateFlagsInfo;
import org.lwjgl.vulkan.VkMemoryAllocateInfo;
import org.lwjgl.vulkan.VkMemoryRequirements;
import org.lwjgl.vulkan.VkPhysicalDeviceMemoryProperties;
import org.lwjgl.vulkan.VkPhysicalDeviceAccelerationStructurePropertiesKHR;
import org.lwjgl.vulkan.VkPhysicalDeviceLimits;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties2;
import org.lwjgl.vulkan.VkPipelineLayoutCreateInfo;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo;
import org.lwjgl.vulkan.VkPushConstantRange;
import org.lwjgl.vulkan.VkQueryPoolCreateInfo;
import org.lwjgl.vulkan.VkSamplerCreateInfo;
import org.lwjgl.vulkan.VkShaderModuleCreateInfo;
import org.lwjgl.vulkan.VkWriteDescriptorSet;
import org.lwjgl.vulkan.VkWriteDescriptorSetAccelerationStructureKHR;

/**
 * Draws a frame with the ray tracing cores of the graphics card: soft shadows from every light, light that bounces and reflections.
 * It records its own Vulkan commands between those of Minecraft. Render thread only.
 */
final class RayTracer implements AutoCloseable {
    /** Minecraft lets two frames wait on the card, so the memory of the third one is free. */
    private static final int SLOTS = 3;
    private static final int PICTURES = 128, MAX_INSTANCES = 1024, IMAGES = 8, SURFACE_SIZE = 48, INSTANCE_SIZE = 64, PUSH_SIZE = 72;
    /** Asking the driver for memory may take longer than a frame, so what does not move shares large blocks. The working memory of its builds is one of them too. */
    private static final long BLOCK = 8 << 20, WORK = 4 << 20;
    /** The card builds about this many triangles in a frame that nobody notices. */
    private static final int MOST_TRIANGLES = 60_000;
    private static final int GEOMETRY_USAGE = VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK_BUFFER_USAGE_ACCELERATION_STRUCTURE_BUILD_INPUT_READ_ONLY_BIT_KHR;

    /** A piece of memory of the card. {@code mapped} is 0 when Java cannot write it. */
    private record Memory(long buffer, long offset, long size, long address, long mapped, Runnable destroy) {}

    /** Memory for many things, some of which come and go. */
    private final class Pool {
        private record Block(Memory memory, Ranges ranges) {}

        private final int usage;
        private final boolean written;
        private final List<Block> blocks = new ArrayList<>();

        Pool(int usage, boolean written) {
            this.usage = usage;
            this.written = written;
            grow();
        }

        private void grow() {
            blocks.add(new Block(memory(BLOCK, usage, written), new Ranges(BLOCK)));
        }

        Memory take(long bytes) {
            long size = align(bytes);
            if (size > BLOCK / 2) return memory(bytes, usage, written);
            for (Block block : blocks) {
                long at = block.ranges.take(size);
                if (at >= 0) return part(block, at, size);
            }
            grow();
            return part(blocks.getLast(), blocks.getLast().ranges.take(size), size);
        }

        private Memory part(Block block, long at, long size) {
            living++;
            Memory all = block.memory;
            return new Memory(all.buffer, at, size, all.address + at, all.mapped == 0 ? 0 : all.mapped + at, keep(() -> give(block, at, size), 1));
        }

        /** The card has finished with it. One block stays for what comes next. */
        private void give(Block block, long at, long size) {
            block.ranges.give(at, size);
            if (!block.ranges.empty() || blocks.size() == 1) return;
            blocks.remove(block);
            if (alive.remove(block.memory.destroy)) block.memory.destroy.run();
        }
    }

    private record Picture(long image, long view, Runnable destroy) {}

    /** Triangles that share a texture, inside a {@link Memory}. */
    private record Surface(String texture, String[] images, long vertices, long indices, long details, int vertexCount, int triangles) {}

    /** What rays can hit. It grows when it needs to. */
    private final class Tree {
        private Memory storage;
        private long handle, address;
        private Runnable destroy;

        void reserve(long size, int type, boolean spare) {
            if (storage != null && storage.size >= size) return;
            drop();
            storage = spare ? memory(size + size / 2, VK_BUFFER_USAGE_ACCELERATION_STRUCTURE_STORAGE_BIT_KHR, false) : treeMemory.take(size);
            try (MemoryStack stack = MemoryStack.stackPush()) {
                LongBuffer out = stack.callocLong(1);
                long made = make("create an acceleration structure", out, () -> vkCreateAccelerationStructureKHR(device, VkAccelerationStructureCreateInfoKHR.calloc(stack).sType$Default()
                        .buffer(storage.buffer).offset(storage.offset).size(storage.size).type(type), null, out));
                destroy = keep(() -> vkDestroyAccelerationStructureKHR(device, made, null), 1);
                handle = made;
                address = vkGetAccelerationStructureDeviceAddressKHR(device, VkAccelerationStructureDeviceAddressInfoKHR.calloc(stack).sType$Default().accelerationStructure(handle));
            }
        }

        void drop() {
            if (storage == null) return;
            release(destroy);
            free(storage);
            storage = null;
            destroy = null;
            handle = address = 0;
        }
    }

    /** The geometry of one render queue. */
    final class Mesh implements AutoCloseable {
        private final boolean moving;
        private Memory data, scratch;
        private final Tree solid = new Tree(), glowing = new Tree(), wet = new Tree();
        private final List<Surface> solids = new ArrayList<>(), glows = new ArrayList<>(), liquids = new ArrayList<>();
        private RenderQueue queue;

        private Mesh(boolean moving) {
            this.moving = moving;
        }

        private void build(VkCommandBuffer commands, RenderQueue from) {
            // Whole, also what stays and has levels: a ray hardly costs more with more triangles, the trees of what stays are only built once, and with
            // another level in the picture than in the reflections both would have to be there. What moves comes with the level that the camera needs,
            // because its trees are built again in each frame.
            queue = from;
            solids.clear();
            glows.clear();
            liquids.clear();
            long bytes = 0;
            for (VertexBatch batch : from.batches().values()) bytes += (long) batch.vertexCount() * VertexBatch.VERTEX_SIZE + batch.indexCount() * 4L + (batch.details() == null ? 0 : batch.details().remaining());
            if (bytes == 0) return;
            if (data == null || data.size < bytes) {
                free(data);
                data = moving ? memory(bytes + bytes / 2, GEOMETRY_USAGE, true) : geometryMemory.take(bytes);
            }
            long at = 0;
            for (Map.Entry<String, VertexBatch> entry : from.batches().entrySet()) {
                VertexBatch batch = entry.getValue();
                if (batch.indexCount() == 0) continue;
                ByteBuffer vertices = batch.vertices(), indices = batch.indices();
                long vertexAt = at, indexAt = at + vertices.remaining();
                MemoryUtil.memCopy(MemoryUtil.memAddress(vertices), data.mapped + vertexAt, vertices.remaining());
                boolean cut = RenderQueue.cut(entry.getKey()), liquid = RenderQueue.liquid(entry.getKey());
                // The solid triangles from the front and those without a shadow, which are particles and what glows, from the back.
                int front = 0, back = batch.indexCount();
                for (int i = 0; i < batch.indexCount(); i += 3) {
                    int a = indices.getInt(i * 4);
                    boolean glow = !liquid && (cut || vertices.get(a * VertexBatch.VERTEX_SIZE + VertexBatch.GLOW) > 63);
                    int to = glow ? back -= 3 : front;
                    if (!glow) front += 3;
                    long target = data.mapped + indexAt + to * 4L;
                    MemoryUtil.memPutInt(target, a);
                    MemoryUtil.memPutInt(target + 4, indices.getInt(i * 4 + 4));
                    MemoryUtil.memPutInt(target + 8, indices.getInt(i * 4 + 8));
                }
                long vertexAddress = data.address + vertexAt, indexAddress = data.address + indexAt;
                at = indexAt + batch.indexCount() * 4L;
                ByteBuffer more = batch.details();
                String[] images = from.images(entry.getKey());
                String texture = images == null ? entry.getKey() : images[0];
                long details = more == null ? 0 : data.address + at;
                if (more != null) {
                    MemoryUtil.memCopy(MemoryUtil.memAddress(more), data.mapped + at, more.remaining());
                    at += more.remaining();
                }
                if (front > 0) (liquid ? liquids : solids).add(new Surface(texture, images, vertexAddress, indexAddress, details, batch.vertexCount(), front / 3));
                if (back < batch.indexCount()) glows.add(new Surface(texture, images, vertexAddress, indexAddress + back * 4L, details, batch.vertexCount(), (batch.indexCount() - back) / 3));
            }
            long first = tree(commands, solid, solids, 0, false), second = tree(commands, glowing, glows, 0, false), third = tree(commands, wet, liquids, 0, false);
            if (moving && (scratch == null || scratch.size < first + second + third)) {
                free(scratch);
                scratch = memory((first + second + third) * 3 / 2, VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, false);
            }
            long start = moving ? align(scratch.address) : work(commands, first + second + third);
            tree(commands, solid, solids, start, true);
            tree(commands, glowing, glows, start + first, true);
            tree(commands, wet, liquids, start + first + second, true);
        }

        /** Returns the working memory it needs, and builds only when asked to. */
        private long tree(VkCommandBuffer commands, Tree tree, List<Surface> surfaces, long scratchAddress, boolean build) {
            if (surfaces.isEmpty()) return 0;
            int n = surfaces.size();
            try (VkAccelerationStructureGeometryKHR.Buffer geometry = VkAccelerationStructureGeometryKHR.calloc(n);
                 VkAccelerationStructureBuildRangeInfoKHR.Buffer ranges = VkAccelerationStructureBuildRangeInfoKHR.calloc(n); MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer counts = stack.callocInt(n);
                for (int i = 0; i < n; i++) {
                    Surface s = surfaces.get(i);
                    geometry.get(i).sType$Default().geometryType(VK_GEOMETRY_TYPE_TRIANGLES_KHR).flags(RenderQueue.cut(s.texture) ? 0 : VK_GEOMETRY_OPAQUE_BIT_KHR);
                    var triangles = geometry.get(i).geometry().triangles().sType$Default().vertexFormat(VK_FORMAT_R32G32B32_SFLOAT)
                            .vertexStride(VertexBatch.VERTEX_SIZE).maxVertex(s.vertexCount - 1).indexType(VK_INDEX_TYPE_UINT32);
                    triangles.vertexData().deviceAddress(s.vertices);
                    triangles.indexData().deviceAddress(s.indices);
                    counts.put(i, s.triangles);
                    ranges.get(i).primitiveCount(s.triangles);
                }
                return construct(commands, tree, VK_ACCELERATION_STRUCTURE_TYPE_BOTTOM_LEVEL_KHR, moving, geometry, counts, ranges, scratchAddress, build);
            }
        }

        @Override
        public void close() {
            solid.drop();
            glowing.drop();
            wet.drop();
            free(data);
            free(scratch);
            data = scratch = null;
        }
    }

    /** What one frame writes while the card may still read the ones before. */
    private final class Slot {
        final Mesh moving = new Mesh(true);
        final Tree top = new Tree();
        final Memory instances = memory(MAX_INSTANCES * INSTANCE_SIZE, VK_BUFFER_USAGE_ACCELERATION_STRUCTURE_BUILD_INPUT_READ_ONLY_BIT_KHR, true);
        Memory surfaces = memory(256 * SURFACE_SIZE, VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, true), scratch;
        long set;
        boolean timed;
    }

    /** Where the trees and the triangles of what does not move are. */
    private final Pool treeMemory, geometryMemory;
    private Memory work;
    private long worked;
    private final VulkanDevice owner;
    private final VkDevice device;
    private final VulkanCommandEncoder encoder;
    private final long layout, sampler, sharp, queries, scratchAlignment;
    private final long trace, filter, compose;
    private final Slot[] slots = new Slot[SLOTS];
    private final Picture[] pictures = new Picture[IMAGES + 1];
    private GpuTexture result;
    private GpuTextureView resultView;
    private int width, height, frame, timedFrames;
    private double gpuMillis;
    private boolean warned;

    /** How to destroy each thing that the card holds for us, in the order in which it was made. Nothing is missed when something fails half way. */
    private final Set<Runnable> alive = new LinkedHashSet<>();
    /** Things of the card that exist now, and the creation that must fail, for the self test. */
    static volatile int living, failAt;

    /** Runs a Vulkan call that creates one thing and returns it. */
    private static long make(String action, LongBuffer out, IntSupplier call) {
        check(failAt > 0 && --failAt == 0 ? VK_ERROR_OUT_OF_DEVICE_MEMORY : call.getAsInt(), action);
        living++;
        return out.get(0);
    }

    /** Remembers how to destroy something made of {@code count} things. */
    private Runnable keep(Runnable destroy, int count) {
        Runnable counted = () -> {
            destroy.run();
            living -= count;
        };
        alive.add(counted);
        return counted;
    }

    /** Destroys it once the card has finished with it. */
    private void release(Runnable destroy) {
        if (destroy != null && alive.remove(destroy)) encoder.queueForDestroy(destroy::run);
    }

    /** What {@link #capable} said of which device. It is asked in each frame. */
    private static GpuDevice asked;
    private static VulkanDevice answer;

    /** The Vulkan device when it can trace rays, or null. */
    private static VulkanDevice capable() {
        GpuDevice device = RenderSystem.getDevice();
        if (device == asked) return answer;
        asked = device;
        return answer = device instanceof FrontendGpuDeviceAccessor front && front.blockgine$backend() instanceof VulkanDevice vulkan
                && vulkan.vkDevice().getCapabilities().VK_KHR_ray_query && vulkan.vkDevice().getCapabilities().VK_KHR_acceleration_structure && roomy(vulkan) ? vulkan : null;
    }

    /** Whether the card lets a shader see as many images as these. */
    private static boolean roomy(VulkanDevice vulkan) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPhysicalDeviceProperties properties = VkPhysicalDeviceProperties.calloc(stack);
            vkGetPhysicalDeviceProperties(vulkan.vkDevice().getPhysicalDevice(), properties);
            VkPhysicalDeviceLimits limits = properties.limits();
            int[][] needs = {{limits.maxPerStageDescriptorStorageImages(), IMAGES + 1}, {limits.maxDescriptorSetStorageImages(), IMAGES + 1},
                    {limits.maxPerStageDescriptorSamplers(), PICTURES}, {limits.maxDescriptorSetSamplers(), PICTURES}, {limits.maxPerStageDescriptorSampledImages(), PICTURES},
                    {limits.maxDescriptorSetSampledImages(), PICTURES}, {limits.maxPerStageResources(), PICTURES + IMAGES + 4}};
            for (int[] need : needs) if (Integer.compareUnsigned(need[0], need[1]) < 0) return false;
            return true;
        }
    }

    static boolean available() {
        return capable() != null;
    }

    /** Another thread makes it, because its shaders take long to compile. Whoever gets it uses it on the render thread. */
    static CompletableFuture<RayTracer> begin() {
        VulkanDevice owner = capable();
        if (owner == null) return CompletableFuture.failedFuture(new IllegalStateException("This graphics card or driver cannot trace rays"));
        VulkanCommandEncoder encoder = owner.createCommandEncoder();
        return CompletableFuture.supplyAsync(() -> new RayTracer(owner, encoder), Util.backgroundExecutor());
    }

    private RayTracer(VulkanDevice owner, VulkanCommandEncoder encoder) {
        this.owner = owner;
        this.encoder = encoder;
        device = owner.vkDevice();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPhysicalDeviceAccelerationStructurePropertiesKHR trees = VkPhysicalDeviceAccelerationStructurePropertiesKHR.calloc(stack).sType$Default();
            vkGetPhysicalDeviceProperties2(device.getPhysicalDevice(), VkPhysicalDeviceProperties2.calloc(stack).sType$Default().pNext(trees.address()));
            scratchAlignment = Math.max(256, trees.minAccelerationStructureScratchOffsetAlignment());
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            LongBuffer out = stack.callocLong(1);
            int[][] bindings = {{VK_DESCRIPTOR_TYPE_ACCELERATION_STRUCTURE_KHR, 1}, {VK_DESCRIPTOR_TYPE_STORAGE_IMAGE, IMAGES}, {VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, PICTURES},
                    {VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER, 1}, {VK_DESCRIPTOR_TYPE_STORAGE_BUFFER, 1}, {VK_DESCRIPTOR_TYPE_STORAGE_IMAGE, 1}};
            VkDescriptorSetLayoutBinding.Buffer layouts = VkDescriptorSetLayoutBinding.calloc(bindings.length, stack);
            VkDescriptorPoolSize.Buffer sizes = VkDescriptorPoolSize.calloc(bindings.length, stack);
            for (int i = 0; i < bindings.length; i++) {
                layouts.get(i).binding(i).descriptorType(bindings[i][0]).descriptorCount(bindings[i][1]).stageFlags(VK_SHADER_STAGE_COMPUTE_BIT);
                sizes.get(i).type(bindings[i][0]).descriptorCount(bindings[i][1] * SLOTS);
            }
            long set = make("create the layout", out, () -> vkCreateDescriptorSetLayout(device, VkDescriptorSetLayoutCreateInfo.calloc(stack).sType$Default().pBindings(layouts), null, out));
            keep(() -> vkDestroyDescriptorSetLayout(device, set, null), 1);
            long line = make("create the pipeline layout", out, () -> vkCreatePipelineLayout(device, VkPipelineLayoutCreateInfo.calloc(stack).sType$Default().pSetLayouts(stack.longs(set))
                    .pPushConstantRanges(VkPushConstantRange.calloc(1, stack).stageFlags(VK_SHADER_STAGE_COMPUTE_BIT).size(PUSH_SIZE)), null, out));
            keep(() -> vkDestroyPipelineLayout(device, line, null), 1);
            layout = line;
            long pool = make("create the descriptor pool", out, () -> vkCreateDescriptorPool(device, VkDescriptorPoolCreateInfo.calloc(stack).sType$Default().maxSets(SLOTS).pPoolSizes(sizes), null, out));
            keep(() -> vkDestroyDescriptorPool(device, pool, null), 1);
            sampler = sampler(VK_FILTER_LINEAR);
            sharp = sampler(VK_FILTER_NEAREST);
            queries = make("create the clock", out, () -> vkCreateQueryPool(device, VkQueryPoolCreateInfo.calloc(stack).sType$Default().queryType(VK_QUERY_TYPE_TIMESTAMP).queryCount(SLOTS * 2), null, out));
            long clock = queries;
            keep(() -> vkDestroyQueryPool(device, clock, null), 1);
            treeMemory = new Pool(VK_BUFFER_USAGE_ACCELERATION_STRUCTURE_STORAGE_BIT_KHR, false);
            geometryMemory = new Pool(GEOMETRY_USAGE, true);
            for (int i = 0; i < SLOTS; i++) {
                slots[i] = new Slot();
                check(vkAllocateDescriptorSets(device, VkDescriptorSetAllocateInfo.calloc(stack).sType$Default().descriptorPool(pool).pSetLayouts(stack.longs(set)), out), "create the descriptors");
                slots[i].set = out.get(0);
            }
            trace = pipeline("trace.comp", line);
            filter = pipeline("filter.comp", line);
            compose = pipeline("compose.comp", line);
        } catch (RuntimeException | LinkageError e) {
            // Nobody else knows about what was already made, and the card has not seen it.
            for (Runnable destroy : List.copyOf(alive).reversed()) destroy.run();
            alive.clear();
            throw e;
        }
    }

    private long sampler(int filter) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            LongBuffer out = stack.callocLong(1);
            long made = make("create the sampler", out, () -> vkCreateSampler(device, VkSamplerCreateInfo.calloc(stack).sType$Default().magFilter(filter).minFilter(filter)
                    // Pixel art has no smaller versions of its images.
                    .mipmapMode(filter == VK_FILTER_LINEAR ? VK_SAMPLER_MIPMAP_MODE_LINEAR : VK_SAMPLER_MIPMAP_MODE_NEAREST).maxLod(filter == VK_FILTER_LINEAR ? VK_LOD_CLAMP_NONE : 0)
                    .addressModeU(VK_SAMPLER_ADDRESS_MODE_REPEAT).addressModeV(VK_SAMPLER_ADDRESS_MODE_REPEAT).addressModeW(VK_SAMPLER_ADDRESS_MODE_REPEAT), null, out));
            keep(() -> vkDestroySampler(device, made, null), 1);
            return made;
        }
    }

    /** The last things first: a pool goes before the layout that it was made with. */
    private void releaseAll() {
        for (Runnable destroy : List.copyOf(alive).reversed()) release(destroy);
    }

    private static void check(int result, String action) {
        if (result < 0) throw new IllegalStateException("Vulkan could not " + action + ": error " + result);
    }

    private long align(long address) {
        return address + scratchAlignment - 1 & -scratchAlignment;
    }

    private static String source(String file) {
        try (InputStream in = RayTracer.class.getResourceAsStream(file)) {
            if (in == null) throw new IllegalStateException("Missing shader " + file);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + file, e);
        }
    }

    private long pipeline(String name, long layout) {
        NativeStack.grow();
        // The block with the camera and the lights is the one of the normal shader, so both always agree.
        String scene = source("/assets/blockgine/shaders/include/scene.glsl").replace("layout(std140)", "layout(std140, set = 0, binding = 3)");
        String text = source("/assets/blockgine/raytracing/" + name).replace("#include common.glsl", source("/assets/blockgine/raytracing/common.glsl"))
                .replace("#include liquid.glsl", source("/assets/blockgine/raytracing/liquid.glsl"))
                .replace("#include sky.glsl", source("/assets/blockgine/shaders/include/sky.glsl")).replace("#include scene.glsl", scene).replace("PICTURES", "" + PICTURES);
        long compiler = Shaderc.shaderc_compiler_initialize(), options = Shaderc.shaderc_compile_options_initialize(), compiled = 0;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            Shaderc.shaderc_compile_options_set_target_env(options, Shaderc.shaderc_target_env_vulkan, Shaderc.shaderc_env_version_vulkan_1_2);
            Shaderc.shaderc_compile_options_set_optimization_level(options, Shaderc.shaderc_optimization_level_performance);
            compiled = Shaderc.shaderc_compile_into_spv(compiler, text, Shaderc.shaderc_glsl_compute_shader, name, "main", options);
            if (Shaderc.shaderc_result_get_compilation_status(compiled) != Shaderc.shaderc_compilation_status_success) {
                throw new IllegalStateException("Shader " + name + ": " + Shaderc.shaderc_result_get_error_message(compiled));
            }
            LongBuffer out = stack.callocLong(1);
            ByteBuffer code = Shaderc.shaderc_result_get_bytes(compiled);
            long module = make("load " + name, out, () -> vkCreateShaderModule(device, VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(code), null, out));
            try {
                VkComputePipelineCreateInfo.Buffer info = VkComputePipelineCreateInfo.calloc(1, stack).sType$Default().layout(layout);
                info.stage(VkPipelineShaderStageCreateInfo.calloc(stack).sType$Default().stage(VK_SHADER_STAGE_COMPUTE_BIT).module(module).pName(stack.UTF8("main")));
                long pipeline = make("prepare " + name, out, () -> vkCreateComputePipelines(device, VK_NULL_HANDLE, info, null, out));
                keep(() -> vkDestroyPipeline(device, pipeline, null), 1);
                return pipeline;
            } finally {
                vkDestroyShaderModule(device, module, null);
                living--;
            }
        } finally {
            if (compiled != 0) Shaderc.shaderc_result_release(compiled);
            Shaderc.shaderc_compile_options_release(options);
            Shaderc.shaderc_compiler_release(compiler);
        }
    }

    private int memoryType(MemoryStack stack, int allowed, int... wishes) {
        VkPhysicalDeviceMemoryProperties properties = VkPhysicalDeviceMemoryProperties.calloc(stack);
        vkGetPhysicalDeviceMemoryProperties(device.getPhysicalDevice(), properties);
        for (int wish : wishes) {
            for (int i = 0; i < properties.memoryTypeCount(); i++) {
                if ((allowed & 1 << i) != 0 && (properties.memoryTypes(i).propertyFlags() & wish) == wish) return i;
            }
        }
        throw new IllegalStateException("The graphics card has no memory of the kind that ray tracing needs");
    }

    private Memory memory(long size, int usage, boolean written) {
        long buffer = 0, memory = 0;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            LongBuffer out = stack.callocLong(1);
            // Room to start at an aligned address.
            long bytes = Math.max(256, size) + scratchAlignment;
            buffer = make("create a buffer", out, () -> vkCreateBuffer(device, VkBufferCreateInfo.calloc(stack).sType$Default().size(bytes).usage(usage | VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT), null, out));
            VkMemoryRequirements needs = VkMemoryRequirements.calloc(stack);
            vkGetBufferMemoryRequirements(device, buffer, needs);
            int host = VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT, local = VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT;
            VkMemoryAllocateInfo info = VkMemoryAllocateInfo.calloc(stack).sType$Default().allocationSize(needs.size())
                    .pNext(VkMemoryAllocateFlagsInfo.calloc(stack).sType$Default().flags(VK_MEMORY_ALLOCATE_DEVICE_ADDRESS_BIT));
            info.memoryTypeIndex(written ? memoryType(stack, needs.memoryTypeBits(), host | local, host) : memoryType(stack, needs.memoryTypeBits(), local, 0));
            memory = make("get memory", out, () -> {
                int allocated = vkAllocateMemory(device, info, null, out);
                if (allocated >= 0 || !written) return allocated;
                // The part of the card's memory that Java can write may be small.
                info.memoryTypeIndex(memoryType(stack, needs.memoryTypeBits() & ~(1 << info.memoryTypeIndex()), host));
                return vkAllocateMemory(device, info, null, out);
            });
            long mapped = 0;
            check(vkBindBufferMemory(device, buffer, memory, 0), "use its memory");
            if (written) {
                PointerBuffer pointer = stack.callocPointer(1);
                check(vkMapMemory(device, memory, 0, VK_WHOLE_SIZE, 0, pointer), "open its memory");
                mapped = pointer.get(0);
            }
            long address = vkGetBufferDeviceAddress(device, VkBufferDeviceAddressInfo.calloc(stack).sType$Default().buffer(buffer));
            long oldBuffer = buffer, oldMemory = memory;
            return new Memory(buffer, 0, bytes - scratchAlignment, address, mapped, keep(() -> {
                vkDestroyBuffer(device, oldBuffer, null);
                vkFreeMemory(device, oldMemory, null);
            }, 2));
        } catch (RuntimeException e) {
            // The card never saw them, so there is nothing to wait for.
            vkDestroyBuffer(device, buffer, null);
            vkFreeMemory(device, memory, null);
            living -= (buffer != 0 ? 1 : 0) + (memory != 0 ? 1 : 0);
            throw e;
        }
    }

    /** Once the card has finished with it. */
    private void free(Memory old) {
        if (old != null) release(old.destroy);
    }

    /** Working memory for a build, all around the same piece. What was there before has to be finished when its turn comes again. */
    private long work(VkCommandBuffer commands, long bytes) {
        if (work == null || work.size < bytes) {
            free(work);
            work = null;
            work = memory(Math.max(WORK, bytes), VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, false);
            worked = 0;
        }
        if (worked + bytes > work.size) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                VulkanCommandEncoder.memoryBarrier(commands, stack);
            }
            worked = 0;
        }
        worked += bytes;
        return align(work.address) + worked - bytes;
    }

    private long construct(VkCommandBuffer commands, Tree tree, int type, boolean moving, VkAccelerationStructureGeometryKHR.Buffer geometry, IntBuffer counts,
                       VkAccelerationStructureBuildRangeInfoKHR.Buffer ranges, long scratchAddress, boolean build) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkAccelerationStructureBuildGeometryInfoKHR.Buffer info = VkAccelerationStructureBuildGeometryInfoKHR.calloc(1, stack).sType$Default().type(type)
                    .flags(moving ? VK_BUILD_ACCELERATION_STRUCTURE_PREFER_FAST_BUILD_BIT_KHR : VK_BUILD_ACCELERATION_STRUCTURE_PREFER_FAST_TRACE_BIT_KHR)
                    .mode(VK_BUILD_ACCELERATION_STRUCTURE_MODE_BUILD_KHR).geometryCount(geometry.remaining()).pGeometries(geometry);
            if (!build) {
                VkAccelerationStructureBuildSizesInfoKHR sizes = VkAccelerationStructureBuildSizesInfoKHR.calloc(stack).sType$Default();
                vkGetAccelerationStructureBuildSizesKHR(device, VK_ACCELERATION_STRUCTURE_BUILD_TYPE_DEVICE_KHR, info.get(0), counts, sizes);
                tree.reserve(sizes.accelerationStructureSize(), type, moving);
                return align(sizes.buildScratchSize());
            }
            info.dstAccelerationStructure(tree.handle);
            info.scratchData().deviceAddress(scratchAddress);
            vkCmdBuildAccelerationStructuresKHR(commands, info, stack.pointers(ranges.address()));
            return 0;
        }
    }

    private Picture picture(VkCommandBuffer commands, int format, int usage) {
        long image = 0, memory = 0;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            LongBuffer out = stack.callocLong(1);
            VkImageCreateInfo info = VkImageCreateInfo.calloc(stack).sType$Default().imageType(VK_IMAGE_TYPE_2D).format(format).mipLevels(1).arrayLayers(1)
                    .samples(VK_SAMPLE_COUNT_1_BIT).tiling(VK_IMAGE_TILING_OPTIMAL).usage(usage).initialLayout(VK_IMAGE_LAYOUT_UNDEFINED);
            info.extent().set(width, height, 1);
            image = make("create an image", out, () -> vkCreateImage(device, info, null, out));
            VkMemoryRequirements needs = VkMemoryRequirements.calloc(stack);
            vkGetImageMemoryRequirements(device, image, needs);
            memory = make("get memory for an image", out, () -> vkAllocateMemory(device, VkMemoryAllocateInfo.calloc(stack).sType$Default().allocationSize(needs.size())
                    .memoryTypeIndex(memoryType(stack, needs.memoryTypeBits(), VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT, 0)), null, out));
            check(vkBindImageMemory(device, image, memory, 0), "use the memory of an image");
            VkImageViewCreateInfo view = VkImageViewCreateInfo.calloc(stack).sType$Default().image(image).viewType(VK_IMAGE_VIEW_TYPE_2D).format(format);
            view.subresourceRange().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).levelCount(1).layerCount(1);
            long seen = make("look at an image", out, () -> vkCreateImageView(device, view, null, out));
            VkImageMemoryBarrier.Buffer ready = VkImageMemoryBarrier.calloc(1, stack).sType$Default().oldLayout(VK_IMAGE_LAYOUT_UNDEFINED).newLayout(VK_IMAGE_LAYOUT_GENERAL)
                    .dstAccessMask(VK_ACCESS_SHADER_READ_BIT | VK_ACCESS_SHADER_WRITE_BIT).srcQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).dstQueueFamilyIndex(VK_QUEUE_FAMILY_IGNORED).image(image);
            ready.subresourceRange().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).levelCount(1).layerCount(1);
            vkCmdPipelineBarrier(commands, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT, 0, null, null, ready);
            long oldImage = image, oldMemory = memory;
            return new Picture(image, seen, keep(() -> {
                vkDestroyImageView(device, seen, null);
                vkDestroyImage(device, oldImage, null);
                vkFreeMemory(device, oldMemory, null);
            }, 3));
        } catch (RuntimeException e) {
            vkDestroyImage(device, image, null);
            vkFreeMemory(device, memory, null);
            living -= (image != 0 ? 1 : 0) + (memory != 0 ? 1 : 0);
            throw e;
        }
    }

    private void dropPictures() {
        for (int i = 0; i < pictures.length; i++) {
            Picture old = pictures[i];
            pictures[i] = null;
            if (old != null) release(old.destroy);
        }
        if (result != null) {
            if (resultView != null) resultView.close();
            result.close();
            resultView = null;
            result = null;
        }
    }

    Mesh mesh() {
        return new Mesh(false);
    }

    /** Builds what has no geometry yet, for about {@code nanos} and at least one piece. Returns whether there is nothing left. */
    boolean prepare(List<Mesh> still, List<RenderQueue> queues, long nanos) {
        long end = System.nanoTime() + nanos;
        int next = 0;
        while (next < still.size() && still.get(next).queue == queues.get(next)) next++;
        if (next == still.size()) return true;
        VkCommandBuffer commands = encoder.allocateAndBeginTransientCommandBuffer();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            int triangles = 0;
            do {
                if (still.get(next).queue == queues.get(next)) continue;
                still.get(next).build(commands, queues.get(next));
                for (VertexBatch batch : queues.get(next).batches().values()) triangles += batch.indexCount() / 3;
            } while (++next < still.size() && System.nanoTime() < end && triangles < MOST_TRIANGLES);
            VulkanCommandEncoder.memoryBarrier(commands, stack);
        } finally {
            check(vkEndCommandBuffer(commands), "finish the commands");
        }
        encoder.execute(commands);
        return next == still.size();
    }

    /** {@code uniforms} is the block of the normal shader and {@code textures} gives the image of a batch. The picture is upside down, like the normal one. */
    GpuTextureView render(int newWidth, int newHeight, GpuBuffer uniforms, Matrix4f viewProjection, List<Mesh> still, List<RenderQueue> queues, RenderQueue moving,
                          Function<String, GpuTextureView> textures) {
        int largest = owner.getDeviceInfo().limits().maxTextureSize();
        newWidth = Math.clamp(newWidth, 1, largest);
        newHeight = Math.clamp(newHeight, 1, largest);
        Slot slot = slots[frame % SLOTS];
        int clock = frame++ % SLOTS * 2;
        readClock(slot, clock);
        VkCommandBuffer commands = encoder.allocateAndBeginTransientCommandBuffer();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            vkCmdResetQueryPool(commands, queries, clock, 2);
            vkCmdWriteTimestamp(commands, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, queries, clock);
            if (result == null || width != newWidth || height != newHeight) {
                dropPictures();
                width = newWidth;
                height = newHeight;
                for (int i = 0; i < IMAGES; i++) pictures[i] = picture(commands, VK_FORMAT_R16G16B16A16_SFLOAT, VK_IMAGE_USAGE_STORAGE_BIT);
                pictures[IMAGES] = picture(commands, VK_FORMAT_R8G8B8A8_UNORM, VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT);
                result = owner.createTexture("Blockgine rays", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
                resultView = owner.createTextureView(result, 0, 1);
            }
            List<Mesh> meshes = new ArrayList<>(still);
            for (int i = 0; i < still.size(); i++) if (still.get(i).queue != queues.get(i)) still.get(i).build(commands, queues.get(i));
            slot.moving.build(commands, moving);
            meshes.add(slot.moving);
            VulkanCommandEncoder.memoryBarrier(commands, stack);
            top(commands, slot, meshes, textures);
            VulkanCommandEncoder.memoryBarrier(commands, stack);
            describe(slot, uniforms);

            vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_COMPUTE, layout, 0, stack.longs(slot.set), null);
            ByteBuffer push = stack.calloc(PUSH_SIZE);
            new Matrix4f(viewProjection).invert().get(push);
            run(commands, stack, trace, push);
            int from = 0;
            for (int step = 1; step <= 16; step *= 2) {
                push.putInt(64, step).putInt(68, from);
                run(commands, stack, filter, push);
                from = 1 - from;
            }
            push.putInt(68, from);
            run(commands, stack, compose, push);

            VkImageCopy.Buffer copy = VkImageCopy.calloc(1, stack);
            copy.srcSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).layerCount(1);
            copy.dstSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).layerCount(1);
            copy.extent().set(width, height, 1);
            vkCmdCopyImage(commands, pictures[IMAGES].image, VK_IMAGE_LAYOUT_GENERAL, ((VulkanGpuTexture) result).vkImage(), VK_IMAGE_LAYOUT_GENERAL, copy);
            VulkanCommandEncoder.memoryBarrier(commands, stack);
            vkCmdWriteTimestamp(commands, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, queries, clock + 1);
            slot.timed = true;
        } finally {
            check(vkEndCommandBuffer(commands), "finish the commands");
        }
        encoder.execute(commands);
        return resultView;
    }

    private void run(VkCommandBuffer commands, MemoryStack stack, long pipeline, ByteBuffer push) {
        vkCmdBindPipeline(commands, VK_PIPELINE_BIND_POINT_COMPUTE, pipeline);
        vkCmdPushConstants(commands, layout, VK_SHADER_STAGE_COMPUTE_BIT, 0, push);
        vkCmdDispatch(commands, (width + 7) / 8, (height + 7) / 8, 1);
        VulkanCommandEncoder.memoryBarrier(commands, stack);
    }

    private final List<GpuTextureView> bound = new ArrayList<>();
    /** The sampler of each of them. */
    private final long[] samplers = new long[PICTURES];
    private final Map<String, Integer> places = new HashMap<>();

    private void top(VkCommandBuffer commands, Slot slot, List<Mesh> meshes, Function<String, GpuTextureView> textures) {
        int total = 0;
        for (Mesh mesh : meshes) total += mesh.solids.size() + mesh.glows.size() + mesh.liquids.size();
        if (slot.surfaces.size < (long) total * SURFACE_SIZE) {
            free(slot.surfaces);
            slot.surfaces = memory(total * 2L * SURFACE_SIZE, VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, true);
        }
        bound.clear();
        bound.add(textures.apply(RenderQueue.PLAIN));
        samplers[0] = sampler;
        // In these places trace.comp looks for them.
        for (String glint : SceneRenderer.GLINTS) {
            samplers[bound.size()] = sampler;
            bound.add(textures.apply(glint));
        }
        for (String sky : List.of(SceneRenderer.SHEET, SceneRenderer.ROOFS)) {
            samplers[bound.size()] = sharp;
            bound.add(textures.apply(sky));
        }
        places.clear();
        places.put(RenderQueue.PLAIN, 0);
        int surface = 0, instances = 0;
        // The colours come first: if there is no place for all, the others are missed less.
        for (Mesh mesh : meshes) {
            for (Surface s : mesh.solids) place(s.texture, textures);
            for (Surface s : mesh.glows) place(s.texture, textures);
            for (Surface s : mesh.liquids) place(s.texture, textures);
        }
        for (Mesh mesh : meshes) {
            // The last one is what moves, which is seen inside the hole in front of the hero too.
            int where = mesh == meshes.getLast() ? 8 : 4;
            for (int part = 0; part < 3; part++) {
                List<Surface> surfaces = part == 0 ? mesh.solids : part == 1 ? mesh.glows : mesh.liquids;
                if (surfaces.isEmpty() || instances == MAX_INSTANCES) continue;
                long at = slot.instances.mapped + (long) instances++ * INSTANCE_SIZE;
                MemoryUtil.memSet(at, 0, INSTANCE_SIZE);
                for (int i = 0; i < 3; i++) MemoryUtil.memPutFloat(at + i * 20L, 1);
                MemoryUtil.memPutInt(at + 48, surface | (part == 2 ? 16 : part + 1 + where) << 24);
                MemoryUtil.memPutLong(at + 56, (part == 0 ? mesh.solid : part == 1 ? mesh.glowing : mesh.wet).address);
                for (Surface s : surfaces) {
                    long to = slot.surfaces.mapped + (long) surface++ * SURFACE_SIZE;
                    MemoryUtil.memPutLong(to, s.vertices);
                    MemoryUtil.memPutLong(to + 8, s.indices);
                    MemoryUtil.memPutLong(to + 16, s.details);
                    MemoryUtil.memPutLong(to + 24, 0);
                    MemoryUtil.memPutInt(to + 32, place(s.texture, textures));
                    // Without its image, 0 is no bumps, no light, and the surface that the material says.
                    for (int i = 1; i < 4; i++) {
                        int place = s.details == 0 || s.images[i] == null ? 0 : place(s.images[i], textures);
                        // Files say that all is metal and leave the rest to the image, so without a place for it nothing is.
                        MemoryUtil.memPutInt(to + 32 + i * 4L, place == 0 && i == 2 && s.details != 0 && s.images[i] != null ? -1 : place);
                    }
                }
            }
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkAccelerationStructureGeometryKHR.Buffer geometry = VkAccelerationStructureGeometryKHR.calloc(1, stack).sType$Default().geometryType(VK_GEOMETRY_TYPE_INSTANCES_KHR);
            geometry.geometry().instances().sType$Default().data().deviceAddress(slot.instances.address);
            VkAccelerationStructureBuildRangeInfoKHR.Buffer ranges = VkAccelerationStructureBuildRangeInfoKHR.calloc(1, stack).primitiveCount(instances);
            IntBuffer counts = stack.ints(instances);
            long scratch = construct(commands, slot.top, VK_ACCELERATION_STRUCTURE_TYPE_TOP_LEVEL_KHR, true, geometry, counts, ranges, 0, false);
            if (slot.scratch == null || slot.scratch.size < scratch) {
                free(slot.scratch);
                slot.scratch = memory(scratch * 2, VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, false);
            }
            construct(commands, slot.top, VK_ACCELERATION_STRUCTURE_TYPE_TOP_LEVEL_KHR, true, geometry, counts, ranges, align(slot.scratch.address), true);
        }
    }

    /** The place of a picture in the shader, or 0 when all are taken. */
    private int place(String key, Function<String, GpuTextureView> textures) {
        Integer known = places.get(key);
        if (known != null) return known;
        int place = bound.size() < PICTURES ? bound.size() : 0;
        if (place > 0) {
            bound.add(textures.apply(key));
            samplers[place] = RenderQueue.crisp(key) ? sharp : sampler;
        } else {
            if (!warned) BlockgineClient.LOG.warn("Ray tracing draws at most {} textures at once. The rest are white", PICTURES);
            warned = true;
        }
        places.put(key, place);
        return place;
    }

    private void describe(Slot slot, GpuBuffer uniforms) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkWriteDescriptorSet.Buffer writes = VkWriteDescriptorSet.calloc(6, stack);
            for (int i = 0; i < 6; i++) writes.get(i).sType$Default().dstSet(slot.set).dstBinding(i).descriptorCount(1);
            writes.get(0).descriptorType(VK_DESCRIPTOR_TYPE_ACCELERATION_STRUCTURE_KHR)
                    .pNext(VkWriteDescriptorSetAccelerationStructureKHR.calloc(stack).sType$Default().pAccelerationStructures(stack.longs(slot.top.handle)));
            VkDescriptorImageInfo.Buffer images = VkDescriptorImageInfo.calloc(IMAGES, stack);
            for (int i = 0; i < IMAGES; i++) images.get(i).imageView(pictures[i].view).imageLayout(VK_IMAGE_LAYOUT_GENERAL);
            writes.get(1).descriptorType(VK_DESCRIPTOR_TYPE_STORAGE_IMAGE).descriptorCount(IMAGES).pImageInfo(images);
            VkDescriptorImageInfo.Buffer textures = VkDescriptorImageInfo.calloc(PICTURES, stack);
            for (int i = 0; i < PICTURES; i++) {
                int picture = i < bound.size() ? i : 0;
                textures.get(i).sampler(samplers[picture]).imageLayout(VK_IMAGE_LAYOUT_GENERAL).imageView(((VulkanGpuTextureView) bound.get(picture)).vkImageView());
            }
            writes.get(2).descriptorType(VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER).descriptorCount(PICTURES).pImageInfo(textures);
            writes.get(3).descriptorType(VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER)
                    .pBufferInfo(VkDescriptorBufferInfo.calloc(1, stack).buffer(((VulkanGpuBuffer) uniforms).vkBuffer()).range(VK_WHOLE_SIZE));
            writes.get(4).descriptorType(VK_DESCRIPTOR_TYPE_STORAGE_BUFFER).pBufferInfo(VkDescriptorBufferInfo.calloc(1, stack).buffer(slot.surfaces.buffer).range(VK_WHOLE_SIZE));
            writes.get(5).descriptorType(VK_DESCRIPTOR_TYPE_STORAGE_IMAGE)
                    .pImageInfo(VkDescriptorImageInfo.calloc(1, stack).imageView(pictures[IMAGES].view).imageLayout(VK_IMAGE_LAYOUT_GENERAL));
            vkUpdateDescriptorSets(device, writes, null);
        }
    }

    private void readClock(Slot slot, int clock) {
        if (!slot.timed) return;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            LongBuffer times = stack.callocLong(2);
            if (vkGetQueryPoolResults(device, queries, clock, 2, times, 8, VK_QUERY_RESULT_64_BIT) != VK_SUCCESS) return;
            // Some cards start counting again every few seconds.
            if (times.get(1) < times.get(0)) return;
            gpuMillis += (times.get(1) - times.get(0)) * (double) owner.getDeviceInfo().timestampPeriod() / 1e6;
            timedFrames++;
        }
    }

    /** Average milliseconds of the graphics card per frame since the last call. */
    String timing() {
        String text = String.format(java.util.Locale.ROOT, "rays at %dx%d, %.2f ms on the graphics card", width, height, timedFrames == 0 ? 0 : gpuMillis / timedFrames);
        gpuMillis = timedFrames = 0;
        return text;
    }

    @Override
    public void close() {
        dropPictures();
        releaseAll();
    }
}
