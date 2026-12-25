#version 330
#extension GL_ARB_separate_shader_objects : require

#include <blockgine:scene.glsl>
#include <blockgine:sky.glsl>

uniform sampler2D SkySheet;
uniform sampler2D RoofMap;
#ifdef FALLING
uniform sampler2D Depth;
#endif

layout(location = 0) in vec4 near;
layout(location = 1) flat in vec4 deeper;

layout(location = 0) out vec4 fragColor;

void main() {
    // Any depth that is not the end gives the way.
    vec4 some = near + deeper * 0.5;
    vec3 way = normalize(some.xyz / some.w - Eye.xyz);
#ifdef FALLING
    float depth = texelFetch(Depth, ivec2(gl_FragCoord.xy), 0).r, reach = 200.0;
#ifndef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    depth = depth * 2.0 - 1.0;
    bool empty = depth <= -1.0;
#else
    bool empty = depth <= 0.0;
#endif
    vec4 there = near + deeper * depth;
    if (!empty) reach = distance(there.xyz / there.w, Eye.xyz);
    fragColor = falling(way, reach, SkySheet, RoofMap);
    if (fragColor.a <= 0.0) discard;
#else
    vec3 color = heaven(way, SkySheet);
#ifdef MIRROR_SIDE
    // As far as nothing is there: Mirrors has the same number.
    fragColor = vec4(color, 20.0);
#else
    fragColor = vec4(pow(color, vec3(1.0 / 2.2)), 1.0);
#endif
#endif
}
