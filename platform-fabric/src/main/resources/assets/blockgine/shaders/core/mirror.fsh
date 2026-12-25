#version 330
#extension GL_ARB_separate_shader_objects : require

#include <blockgine:box.glsl>

// The six sides around a place, and the same with a quarter and an eighth of the pixels. The last number is how far away it is.
uniform sampler2D Sides;
#ifndef SHRINK
uniform sampler2D FewerSides;
uniform sampler2D FewestSides;
#endif

layout(location = 0) out vec4 fragColor;

vec4 look(sampler2D sides, vec3 way) {
    vec2 corner;
    float away;
    vec2 half_ = 0.5 * vec2(3.0, 2.0) / vec2(textureSize(sides, 0)), at = clamp(boxed(way, corner, away), half_, 1.0 - half_);
    return textureLod(sides, (corner + at) / vec2(3.0, 2.0), 0.0);
}

#ifdef SHRINK
void main() {
    // The size of this picture is told by how many pixels of the other one go in each of its own.
    vec2 size = vec2(textureSize(Sides, 0)), at = gl_FragCoord.xy * float(SHRINK), side = size / vec2(3.0, 2.0), corner = floor(at / side) * side;
    vec4 all = vec4(0.0);
    for (int i = 0; i < 4; i++) {
        vec2 near = at + (vec2(i & 1, i >> 1) - 0.5) * float(SHRINK) * 0.5;
        all += textureLod(Sides, clamp(near, corner + 0.5, corner + side - 0.5) / size, 0.0) * 0.25;
    }
    fragColor = all;
}
#else
void main() {
    vec2 at = vec2(mod(gl_FragCoord.x, MIRROR), gl_FragCoord.y);
    float level = 0.0, size = MIRROR;
    if (at.y >= MIRROR) {
        level = 1.0;
        size *= 0.5;
        while (level < 4.0 && at.x >= tile(level).x + size) {
            level += 1.0;
            size *= 0.5;
        }
        at -= tile(level);
        if (at.x >= size || at.y >= size) discard;
    }
    // A pixel more on each side for the edges.
    vec3 normal = closed((at - 1.0) / (size - 2.0) * 2.0 - 1.0);
    if (level < 0.5) {
        fragColor = look(Sides, normal);
        return;
    }
    // What a surface as rough as this one gathers when it is seen from the front, as if from every side it were the same.
    float alpha = level * level / 16.0;
    vec3 right = normalize(cross(abs(normal.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0), normal)), up = cross(normal, right);
    vec4 all = vec4(0.0);
    float weights = 0.0;
    int many = level < 1.5 ? 32 : 64;
    for (int i = 0; i < many; i++) {
        float share = (float(i) + 0.5) / float(many), turn = float(i) * 2.39996323;
        float cosine = sqrt((1.0 - share) / (1.0 + (alpha * alpha - 1.0) * share)), sine = sqrt(max(0.0, 1.0 - cosine * cosine));
        vec3 between = right * (cos(turn) * sine) + up * (sin(turn) * sine) + normal * cosine;
        vec3 way = between * 2.0 * cosine - normal;
        float weight = dot(way, normal);
        if (weight <= 0.0) continue;
        all += (level < 1.5 ? look(FewerSides, way) : look(FewestSides, way)) * weight;
        weights += weight;
    }
    fragColor = all / weights;
}
#endif
