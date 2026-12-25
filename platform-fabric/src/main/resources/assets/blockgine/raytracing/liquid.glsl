// Water and lava, over a picture that is finished. Nothing else of the rays meets them: they have a bit of their own.
layout(set = 0, binding = 0) uniform accelerationStructureEXT liquids;
layout(set = 0, binding = 2) uniform sampler2D liquidPictures[PICTURES];
#include sky.glsl

// The same as in trace.comp.
struct Liquid {
    uvec2 vertices;
    uvec2 indices;
    uvec2 details;
    uvec2 nothing;
    uvec4 picture;
};
layout(std430, set = 0, binding = 4) readonly buffer Liquids { Liquid surfaces[]; };
layout(buffer_reference, std430, buffer_reference_align = 4) readonly buffer Numbers { uint at[]; };

const uint LIQUID = 16u;
// Surfaces that a pixel sees one behind another.
const int DEEPEST = 6;

float arrives(vec3 origin, vec3 way, float reach) {
    if (reach <= 0.0) return 1.0;
    rayQueryEXT ray;
    rayQueryInitializeEXT(ray, liquids, gl_RayFlagsOpaqueEXT | gl_RayFlagsTerminateOnFirstHitEXT, 1u, origin, 0.0, way, reach);
    while (rayQueryProceedEXT(ray)) { }
    return rayQueryGetIntersectionTypeEXT(ray, true) == gl_RayQueryCommittedIntersectionNoneEXT ? 1.0 : 0.0;
}

// The colour of a pixel, as it is on the screen, with the liquids that are closer than what it shows. The light is that of scene.fsh.
vec3 under(vec3 color, vec3 way, float reach) {
    float from = 0.0, left = 1.0;
    // Nothing is seen over this height.
    if (Eye.y > Ceiling.x) from = way.y < 0.0 ? (Eye.y - Ceiling.x) / -way.y : reach;
    vec3 over = vec3(0.0);
    for (int i = 0; i < DEEPEST && left > 0.02 && from < reach * 0.9999; i++) {
        rayQueryEXT ray;
        rayQueryInitializeEXT(ray, liquids, gl_RayFlagsOpaqueEXT, LIQUID, Eye.xyz, from, way, reach * 0.9999);
        while (rayQueryProceedEXT(ray)) { }
        if (rayQueryGetIntersectionTypeEXT(ray, true) == gl_RayQueryCommittedIntersectionNoneEXT) break;
        float distance = rayQueryGetIntersectionTEXT(ray, true);
        from = distance * 1.0001 + 0.0005;
        Liquid surface = surfaces[rayQueryGetIntersectionInstanceCustomIndexEXT(ray, true) + rayQueryGetIntersectionGeometryIndexEXT(ray, true)];
        int triangle = rayQueryGetIntersectionPrimitiveIndexEXT(ray, true);
        vec2 corner = rayQueryGetIntersectionBarycentricsEXT(ray, true), uv = vec2(0.0);
        float weight[3] = float[](1.0 - corner.x - corner.y, corner.x, corner.y);
        Numbers vertices = Numbers(surface.vertices), indices = Numbers(surface.indices);
        vec4 base = vec4(1.0), packed = vec4(0.0);
        float roughness = 1.0;
        for (int k = 0; k < 3; k++) {
            uint v = indices.at[triangle * 3 + k] * 8u;
            uv += weight[k] * uintBitsToFloat(uvec2(vertices.at[v + 3u], vertices.at[v + 4u]));
            base = unpackUnorm4x8(vertices.at[v + 5u]);
            packed = unpackSnorm4x8(vertices.at[v + 6u]);
            roughness = unpackUnorm4x8(vertices.at[v + 7u]).x;
        }
        base *= textureLod(liquidPictures[nonuniformEXT(surface.picture.x)], uv, 0.0);
        vec3 position = Eye.xyz + way * distance, normal = normalize(packed.xyz), albedo = pow(base.rgb, vec3(2.2)), shown = albedo;
        if (packed.w < 0.5) {
            vec3 origin = position + normal * 0.06, shine = vec3(0.0), light = mix(GroundColor.rgb, SkyColor.rgb, normal.y * 0.5 + 0.5);
            float facing = max(dot(normal, -SunDirection.xyz), 0.0);
            if (facing > 0.0) {
                vec3 sun = SunColor.rgb * facing * arrives(origin, -SunDirection.xyz, 200.0);
                if (Clouds.w > 0.0) sun *= clouded(position, liquidPictures[3]);
                light += sun;
                shine += sun * highlight(normal, -SunDirection.xyz, -way, roughness);
            }
            int count = int(Settings.z);
            for (int l = 0; l < count; l++) {
                vec3 to = LightPosition[l].xyz - origin;
                float away = length(to), close = clamp(1.0 - away / LightPosition[l].w, 0.0, 1.0);
                if (close <= 0.0) continue;
                to /= max(away, 0.001);
                float front = max(dot(normal, to), 0.0);
                vec3 strength = LightColor[l].rgb * close * close * 2.0 * arrives(origin, to, away - 0.95);
                light += strength * (front * 0.85 + 0.15);
                shine += strength * front * highlight(normal, to, -way, roughness);
            }
            vec3 mirror = reflect(way, normal), seen = mix(GroundColor.rgb, SkyColor.rgb, mirror.y * 0.5 + 0.5);
            if (Heaven.w > 0.0 && normal.y > 0.5 && roof(position.xz, liquidPictures[4]) < position.y + 1.0) seen = heaven(mirror, liquidPictures[3]);
            shine += mix(seen, light, roughness);
            shown = lit(albedo, normal, -way, light, shine, roughness, 0.0);
        }
        shown = mix(shown, FogColor.rgb, smoothstep(Settings.x, Settings.y, length(way.xz * distance)));
        over += left * base.a * pow(shown, vec3(1.0 / 2.2));
        left *= 1.0 - base.a;
    }
    return over + left * color;
}
