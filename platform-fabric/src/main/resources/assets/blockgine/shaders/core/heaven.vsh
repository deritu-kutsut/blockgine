#version 330
#extension GL_ARB_separate_shader_objects : require

#include <blockgine:scene.glsl>

// Where a pixel of the picture is in the world: this, and as many times the other one as its depth says.
layout(location = 0) out vec4 near;
layout(location = 1) flat out vec4 deeper;

void main() {
    // One triangle that covers the whole picture, as far as possible: depth is reversed.
    vec2 at = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2) * 2.0 - 1.0;
#ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    gl_Position = vec4(at, 0.0, 1.0);
#else
    gl_Position = vec4(at, -1.0, 1.0);
#endif
    mat4 back = inverse(ViewProj);
    near = back * vec4(at, 0.0, 1.0);
    deeper = back[2];
}
