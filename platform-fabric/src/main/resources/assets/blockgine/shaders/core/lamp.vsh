#version 330
#extension GL_ARB_separate_shader_objects : require

#include <blockgine:scene.glsl>

// One side of the box of shadows around a lamp.
layout(std140) uniform Face {
    mat4 FaceMatrix;
};

layout(location = 0) in vec3 Position;
layout(location = 3) in vec4 Normal;
layout(location = 4) in vec4 Material;

void main() {
    gl_Position = FaceMatrix * vec4(swayed(Position, floor(Material.w * 255.0 + 0.5)), 1.0);
    // Sparks shine: next to a lamp they would throw huge shadows.
    if (Normal.w > 0.5) gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
}
