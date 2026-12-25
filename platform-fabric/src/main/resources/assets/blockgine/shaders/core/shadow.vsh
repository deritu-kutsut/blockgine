#version 330
#extension GL_ARB_separate_shader_objects : require

#include <blockgine:scene.glsl>

layout(location = 0) in vec3 Position;
layout(location = 4) in vec4 Material;

void main() {
    gl_Position = ShadowMatrix * vec4(swayed(Position, floor(Material.w * 255.0 + 0.5)), 1.0);
}
