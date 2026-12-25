layout(local_size_x = 8, local_size_y = 8) in;

// 0 colour and glow, 1 normal and distance, 2 and 3 direct light and metal, 4 and 5 bounced light and how much of it an image of occlusion lets through, 6 and 7 reflections and roughness.
layout(set = 0, binding = 1, rgba16f) uniform image2D images[8];
#include scene.glsl
layout(push_constant) uniform Push {
    mat4 inverseViewProj;
    int stepSize;
    int from;
};

vec3 direction(ivec2 pixel) {
    // Row 0 is the lowest one: Minecraft turns the picture over when it draws it.
    vec2 at = (vec2(pixel) + 0.5) / vec2(imageSize(images[0])) * 2.0 - 1.0;
    vec4 far = inverseViewProj * vec4(at, 0.5, 1.0);
    return normalize(far.xyz / far.w - Eye.xyz);
}
