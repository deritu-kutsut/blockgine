#version 330
#extension GL_ARB_separate_shader_objects : require

#include <blockgine:scene.glsl>
#include <blockgine:box.glsl>
#include <blockgine:sky.glsl>

uniform sampler2D Sampler0;
uniform sampler2D ShadowMap;
uniform sampler2D LampShadows;
uniform sampler2D ItemGlint;
uniform sampler2D ArmourGlint;
uniform sampler2D SkySheet;
uniform sampler2D RoofMap;
#ifdef SHINES
uniform sampler2D Around;
#endif

layout(location = 0) in vec3 worldPosition;
layout(location = 1) in vec2 texCoord;
layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec4 normalGlow;
layout(location = 4) in vec2 surface;
layout(location = 5) in vec3 glint;

#ifdef MIRROR_SIDE
layout(location = 8) in float moves;
#endif

#ifdef MAPS
uniform sampler2D NormalMap;
uniform sampler2D SurfaceMap;
uniform sampler2D LightMap;
layout(location = 6) in vec4 tangent;
// The last number has a bit for the roughness of the image, another for its metal, and how strong its occlusion is.
layout(location = 7) in vec4 ownLight;
#endif

layout(location = 0) out vec4 fragColor;

float sunlight(vec3 normal, float facing) {
    vec4 clip = ShadowMatrix * vec4(worldPosition + normal * 0.06, 1.0);
    vec3 at = clip.xyz;
    at.xy = at.xy * 0.5 + 0.5;
#ifndef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    at.z = at.z * 0.5 + 0.5;
#endif
    if (any(lessThan(at.xy, vec2(0.0))) || any(greaterThan(at.xy, vec2(1.0)))) {
        return 1.0;
    }
    // Depth is reversed: larger means closer to the light.
    float bias = 0.0008 + 0.002 * (1.0 - facing), lit = 0.0;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            lit += texture(ShadowMap, at.xy + vec2(x, y) * Settings.w).r > at.z + bias ? 0.0 : 1.0;
        }
    }
    return lit / 9.0;
}

// The same numbers as in SceneRenderer: pixels of a side, and where it begins.
const float SIDE = 512.0, NEAR = 0.9;

// How much light of a lamp arrives. The picture has four lamps in each column.
float lamplight(int place, vec3 from, vec3 normal, float facing) {
    from += normal * (0.05 + 0.1 * (1.0 - facing));
    vec2 corner;
    float away;
    vec2 at = boxed(from, corner, away), size = vec2(textureSize(LampShadows, 0)) / SIDE;
    if (away <= NEAR) return 1.0;
    corner += vec2(place / 4, place % 4) * vec2(3.0, 2.0);
    // Depth is reversed: larger means closer to the lamp, and it ends nowhere, so that it does not depend on how far the lamp reaches now.
    float depth = NEAR / (away - 0.03 - 0.01 * away), lit = 0.0;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            vec2 inside = clamp(at + vec2(x, y) * 1.25 / SIDE, 0.5 / SIDE, 1.0 - 0.5 / SIDE);
            lit += texture(LampShadows, (corner + inside) / size).r > depth ? 0.0 : 1.0;
        }
    }
    return lit / 9.0;
}

#ifdef SHINES
vec4 around(float map, vec3 way, float level) {
    float size = MIRROR * exp2(-level);
    vec2 at = tile(level) + 1.0 + (opened(way) * 0.5 + 0.5) * (size - 2.0);
    return textureLod(Around, (at + vec2(map * MIRROR, 0.0)) / vec2(textureSize(Around, 0)), 0.0);
}

// What one of the pictures of the surroundings shows to a surface that looks that way, and in the last number how much it can be trusted there.
// It was made from another place, but it knows how far away everything is, so what the surface sees is looked for in it in a few steps.
vec4 reflected(vec4 place, float map, vec3 way, float roughness) {
    if (place.w <= 0.0) return vec4(0.0);
    vec3 from = worldPosition - place.xyz, to = way;
    float apart = length(from), along = dot(from, way);
    // Behind a wall it saw another room.
    float trusted = 1.0 - smoothstep(1.0, 2.5, apart - around(map, from / max(apart, 0.001), 0.0).a);
    if (trusted <= 0.0) return vec4(0.0);
    for (int i = 0; i < 4; i++) {
        // The soft picture: with the sharp one the search jumps from one side of an edge to the other and tears what is seen.
        float far = around(map, to, 2.0).a;
        to = normalize(from + way * max(0.05, sqrt(max(0.0, along * along - apart * apart + far * far)) - along));
    }
    float level = clamp(roughness * 4.0, 0.0, 4.0), low = min(floor(level), 3.0);
    return vec4(mix(around(map, to, low).rgb, around(map, to, low + 1.0).rgb, level - low), trusted * place.w);
}
#endif

void main() {
#ifdef MIRROR_SIDE
    // Whoever is where the picture is made from would cover all of it.
    if (moves > 0.5 && distance(worldPosition, Eye.xyz) < 0.9) discard;
#endif
    vec4 base = texture(Sampler0, texCoord) * vertexColor;
#ifdef CUT
    if (base.a < 0.1) discard;
#endif
#ifdef HOLE
    if (distance(worldPosition, Eye.xyz) < opening(normalize(worldPosition - Eye.xyz), gl_FragCoord.xy)) discard;
#endif
#ifdef LIQUID
    // Only the height counts here: the hole in front of the hero would be a hole in the water where he swims.
    if (Eye.y > Ceiling.x && worldPosition.y > Ceiling.x) discard;
#endif
    vec3 albedo = pow(base.rgb, vec3(2.2));
    vec3 normal = normalize(normalGlow.xyz);
    vec3 view = normalize(Eye.xyz - worldPosition);

    float roughness = surface.x, metallic = surface.y;
#ifdef MAPS
    // The shadows go on asking for the way that the triangle looks, or the bumps would have some of their own.
    vec3 smoothed = normal;
    vec4 bumps = texture(NormalMap, texCoord);
    normal = bumped(normal, tangent, bumps.rgb);
    vec3 image = texture(SurfaceMap, texCoord).rgb;
    int uses = int(ownLight.w * 255.0 + 0.5);
    if ((uses & 1) != 0) roughness *= image.g;
    if ((uses & 2) != 0) metallic *= image.b;
    roughness = roughened(roughness, tangent, bumps.a);
    // Only the light from everywhere: that of the sun and the lamps has its own shadows.
    float open = uncovered(image.r, uses);
#else
#define smoothed normal
    const float open = 1.0;
#endif
    vec3 shine = vec3(0.0);
    vec3 light = mix(GroundColor.rgb, SkyColor.rgb, normal.y * 0.5 + 0.5) * open;
    float facing = max(dot(normal, -SunDirection.xyz), 0.0);
    if (facing > 0.0) {
        vec3 sun = SunColor.rgb * facing * sunlight(smoothed, facing);
        if (Clouds.w > 0.0) sun *= clouded(worldPosition, SkySheet);
        light += sun;
        shine += sun * highlight(normal, -SunDirection.xyz, view, roughness);
    }
    int count = int(Settings.z);
    for (int i = 0; i < count; i++) {
        vec3 to = LightPosition[i].xyz - worldPosition;
        float distance = length(to), reach = clamp(1.0 - distance / LightPosition[i].w, 0.0, 1.0);
        // Most of the lamps are too far to add anything to a pixel.
        if (reach <= 0.0) continue;
        to /= max(distance, 0.001);
        float front = max(dot(normal, to), 0.0);
        float arrives = 1.0;
        if (LightColor[i].w > 0.0) {
            int place = int(LightColor[i].w * 0.5);
            arrives = mix(1.0, lamplight(place, -to * distance, smoothed, front), LightColor[i].w - float(place) * 2.0);
        }
        light += LightColor[i].rgb * reach * reach * (front * 0.85 + 0.15) * 2.0 * arrives;
        shine += LightColor[i].rgb * reach * reach * front * 2.0 * arrives * highlight(normal, to, view, roughness);
    }
#ifdef MIRROR_SIDE
    // Seen in a mirror, a metal is the colour that it has in the light, or each mirror would need its own pictures.
    vec3 color = mix(min(albedo * exposed(light), vec3(1.0)) * shaded(normal), albedo, clamp(normalGlow.w, 0.0, 1.0));
#ifdef MAPS
    color = min(color + pow(texture(LightMap, texCoord).rgb, vec3(2.2)) * ownLight.rgb, vec3(1.0));
#endif
    // Farther than this it no longer matters from where it is seen, and a gap that shows it must not pull the wall around it. Mirrors has the same number.
    fragColor = vec4(color, min(distance(worldPosition, Eye.xyz), 20.0));
#else
    // Where nobody made a picture of what is around, a polished surface shows the sky and a rough one the light around it.
    vec3 mirror = reflect(-view, normal), seen = mix(mix(GroundColor.rgb, SkyColor.rgb, mirror.y * 0.5 + 0.5), light, roughness);
#ifdef LIQUID
    // Water shows the sky, but not the one under a roof.
    if (Heaven.w > 0.0 && normal.y > 0.5 && roof(worldPosition.xz, RoofMap) < worldPosition.y + 1.0) seen = mix(heaven(mirror, SkySheet), light, roughness);
#endif
#ifdef SHINES
    if (MirrorTo.w > 0.0 && (roughness < 0.99 || metallic > 0.0)) {
        // It looks along the triangle at least, because a bump cannot see through its own surface.
        mirror = normalize(mirror + smoothed * max(0.0, -dot(mirror, smoothed)));
        vec4 last = reflected(MirrorTo, Mirrored.y, mirror, roughness);
        vec3 newest = mix(seen, last.rgb, last.a);
        if (Mirrored.x < 0.99) {
            vec4 before = reflected(MirrorFrom, 1.0 - Mirrored.y, mirror, roughness);
            newest = mix(mix(seen, before.rgb, before.a), newest, Mirrored.x);
        }
        seen = newest;
    }
#endif
#ifdef MAPS
    seen *= uncovered(open, normal, view, roughness);
#endif
    shine += seen;
    vec3 color = mix(lit(albedo, normal, view, light, shine, roughness, metallic), albedo, clamp(normalGlow.w, 0.0, 1.0));
#ifdef MAPS
    color = min(color + pow(texture(LightMap, texCoord).rgb, vec3(2.2)) * ownLight.rgb, vec3(1.0));
#endif
    if (glint.z > 0.5) color = glinted(color, glint.z > 2.5 ? textureLod(ArmourGlint, glint.xy, 0.0).rgb : textureLod(ItemGlint, glint.xy, 0.0).rgb);

    float fog = smoothstep(Settings.x, Settings.y, distance(worldPosition.xz, Eye.xz));
    color = mix(color, FogColor.rgb, fog);
#ifdef LIQUID
    fragColor = vec4(pow(color, vec3(1.0 / 2.2)), base.a);
#else
    fragColor = vec4(pow(color, vec3(1.0 / 2.2)), 1.0);
#endif
#endif
}
