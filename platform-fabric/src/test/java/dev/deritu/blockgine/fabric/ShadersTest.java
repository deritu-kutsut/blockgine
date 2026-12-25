package dev.deritu.blockgine.fabric;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.lwjgl.util.shaderc.Shaderc;

/** The shaders compile, with everything that they may be asked for. Without a window only this can be known of them. */
class ShadersTest {
    private static String read(String path) throws IOException {
        try (InputStream in = ShadersTest.class.getResourceAsStream("/assets/blockgine/" + path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void compile(String name, String text, int kind) {
        long compiler = Shaderc.shaderc_compiler_initialize(), options = Shaderc.shaderc_compile_options_initialize();
        Shaderc.shaderc_compile_options_set_target_env(options, Shaderc.shaderc_target_env_vulkan, Shaderc.shaderc_env_version_vulkan_1_2);
        // Minecraft numbers what the drawn ones leave without a number.
        Shaderc.shaderc_compile_options_set_auto_bind_uniforms(options, true);
        Shaderc.shaderc_compile_options_set_auto_map_locations(options, true);
        long compiled = Shaderc.shaderc_compile_into_spv(compiler, text, kind, name, "main", options);
        String error = Shaderc.shaderc_result_get_error_message(compiled);
        boolean good = Shaderc.shaderc_result_get_compilation_status(compiled) == Shaderc.shaderc_compilation_status_success;
        Shaderc.shaderc_result_release(compiled);
        Shaderc.shaderc_compile_options_release(options);
        Shaderc.shaderc_compiler_release(compiler);
        assertTrue(good, name + ": " + error);
    }

    @Test
    void theDrawnOnes() throws IOException {
        String scene = read("shaders/include/scene.glsl"), box = read("shaders/include/box.glsl"), sky = read("shaders/include/sky.glsl");
        for (String define : List.of("", "#define CUT\n", "#define HOLE\n", "#define LIQUID\n", "#define SHINES\n", "#define SHINES\n#define HOLE\n", "#define MAPS\n#define SHINES\n", "#define MAPS\n#define SHINES\n#define HOLE\n", "#define MIRROR_SIDE\n", "#define MAPS\n#define MIRROR_SIDE\n")) {
            for (String name : List.of("scene.fsh", "scene.vsh")) {
                String text = read("shaders/core/" + name).replace("#include <blockgine:scene.glsl>", scene).replace("#include <blockgine:box.glsl>", box).replace("#include <blockgine:sky.glsl>", sky).replace("#version 330\n", "#version 450\n" + define).replace("#version 330\r\n", "#version 450\n" + define);
                compile(name + " " + define, text, name.endsWith(".fsh") ? Shaderc.shaderc_glsl_fragment_shader : Shaderc.shaderc_glsl_vertex_shader);
            }
        }
    }

    @Test
    void theOnesOfTheSkyAndOfTheShadows() throws IOException {
        for (String define : List.of("", "#define FALLING\n", "#define MIRROR_SIDE\n")) for (String name : List.of("heaven.vsh", "heaven.fsh", "shadow.vsh", "lamp.vsh")) {
            String text = read("shaders/core/" + name).replace("#include <blockgine:scene.glsl>", read("shaders/include/scene.glsl")).replace("#include <blockgine:sky.glsl>", read("shaders/include/sky.glsl"))
                    .replaceFirst("#version 330\r?\n", "#version 450\n" + define).replace("gl_VertexID", "gl_VertexIndex");
            compile(name + " " + define, text, name.endsWith(".fsh") ? Shaderc.shaderc_glsl_fragment_shader : Shaderc.shaderc_glsl_vertex_shader);
        }
    }

    @Test
    void theOnesOfTheMirrors() throws IOException {
        for (String define : List.of("", "#define SHRINK 4\n", "#define SHRINK 2\n")) {
            compile("mirror.fsh " + define, read("shaders/core/mirror.fsh").replace("#include <blockgine:box.glsl>", read("shaders/include/box.glsl")).replaceFirst("#version 330\r?\n", "#version 450\n" + define),
                    Shaderc.shaderc_glsl_fragment_shader);
        }
    }

    @Test
    void theOnesOfTheRays() throws IOException {
        String scene = read("shaders/include/scene.glsl").replace("layout(std140)", "layout(std140, set = 0, binding = 3)");
        for (String name : List.of("trace.comp", "filter.comp", "compose.comp")) {
            compile(name, read("raytracing/" + name).replace("#include common.glsl", read("raytracing/common.glsl")).replace("#include liquid.glsl", read("raytracing/liquid.glsl")).replace("#include sky.glsl", read("shaders/include/sky.glsl")).replace("#include scene.glsl", scene).replace("PICTURES", "128"), Shaderc.shaderc_glsl_compute_shader);
        }
    }
}
