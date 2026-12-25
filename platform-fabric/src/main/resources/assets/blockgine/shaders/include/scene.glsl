layout(std140) uniform Scene {
    mat4 ViewProj;
    mat4 ShadowMatrix;
    vec4 Eye;
    vec4 SunDirection;
    vec4 SunColor;
    vec4 SkyColor;
    vec4 GroundColor;
    vec4 FogColor;
    // Start, end, number of lights and size of a shadow texel.
    vec4 Settings;
    // Position and radius.
    vec4 LightPosition[16];
    // The last number says how much of its shadow is seen, over twice the place that it has in the picture of the shadows.
    vec4 LightColor[16];
    // The middle of the hero and the radius of the hole in front of him, or 0.
    vec4 Hole;
    // The height over which nothing is seen.
    vec4 Ceiling;
    // How far the texture of what is enchanted has moved, and how strong it is.
    vec4 Glint;
    // Without rays, where the two last pictures of what is around were made, and how much each of them counts, or 0.
    vec4 MirrorFrom;
    vec4 MirrorTo;
    // How much of the second is seen over the first, and which half of the picture has the second.
    vec4 Mirrored;
    // What follows is all 0 in a level without a sky of its own. The colour over the head, and how much of the sky is seen, which is less under water.
    vec4 Heaven;
    // Where the sun is seen, and how many stars there are.
    vec4 SunPlace;
    // Where the moon is seen, and which of its eight faces.
    vec4 MoonPlace;
    // How much rain and how much snow, how many sheets of it are drawn, and how many metres ahead of the eye they begin.
    vec4 Falling;
    // How far to the east and to the south the wind moves the top of a flower, its waves, and how far it has taken the clouds.
    vec4 Wind;
    // Whether there are clouds, how high they are, how much of the sky is covered, and how dark their shadow is.
    vec4 Clouds;
    // The corner of the map of the roofs, and its size.
    vec4 Roofed;
    // The seconds of what falls, how red the sky is around a low sun, and how bright clouds are.
    vec4 Moves;
};

// Where the wind takes a point. {sway} is the last byte of its vertex: over the two bits of the glint, how far it moves. See Sway in Java.
vec3 swayed(vec3 position, float sway) {
    float far = floor(sway / 4.0) / 28.0;
    if (far <= 0.0 || Wind.xy == vec2(0.0)) return position;
    // Whole numbers of turns, so that nothing jumps when the waves begin again. The first one is a gust that goes over the field.
    float gust = sin(Wind.z * 13.0 - dot(position.xz, vec2(0.23, 0.17))) * 0.5 + 0.5;
    float shiver = sin(Wind.z * 47.0 + dot(position, vec3(1.7, 0.9, 2.3))), other = sin(Wind.z * 37.0 + dot(position, vec3(-2.1, 0.7, 1.3)));
    position.xz += Wind.xy * far * (gust * 0.75 + shiver * 0.35) + vec2(-Wind.y, Wind.x) * far * other * 0.3;
    return position;
}

// Where the texture of the glint is touched, as in Minecraft: larger on a trident than on a picture of an item, which is a small part of a page there.
// The kinds are those of Glint in Java, and so are the numbers.
vec2 glinting(vec2 uv, float kind) {
    uv *= kind > 2.5 ? 0.16 : kind > 1.5 ? 0.5 : 0.125;
    return Glint.xy + vec2(uv.x * 0.98480775 - uv.y * 0.17364818, uv.x * 0.17364818 + uv.y * 0.98480775);
}

// The glint is added to what is seen, whatever the light is, and multiplied by itself so that only its brightest lines count.
vec3 glinted(vec3 color, vec3 glint) {
    glint *= Glint.z;
    return pow(min(pow(color, vec3(1.0 / 2.2)) + glint * glint, vec3(1.0)), vec3(2.2));
}

// How much closer to the eye a face counts, as a share of its distance, so that two on the same plane do not flicker: the one with the higher layer
// is seen, and never the back of one instead of the front of another. RenderQueue gives the layers.
float ahead(vec3 position, vec3 normal, float layer) {
    return (dot(normal, Eye.xyz - position) < 0.0 ? layer - 192.0 : layer) * 0.000008;
}

// The metres from the eye where what does not move is not seen, so that nothing hides the hero. The same as in Cutaway, but with a rough edge.
float opening(vec3 way, vec2 pixel) {
    float from = 0.0;
    if (Eye.y > Ceiling.x) from = way.y < 0.0 ? (Eye.y - Ceiling.x) / -way.y : 200.0;
    vec3 axis = Hole.xyz - Eye.xyz;
    float along = dot(way, axis), radius = Hole.w * (1.0 - 0.3 * fract(52.9829189 * fract(dot(pixel, vec2(0.06711056, 0.00583715)))));
    if (Hole.w > 0.0 && along > 0.0 && distance(way * dot(axis, axis) / along, axis) < radius) {
        float flatly = length(axis.xz), nearer = max(dot(way.xz, axis.xz) / max(flatly, 0.001), 0.001);
        float low = way.y < 0.0 ? (axis.y - 0.7) / way.y : 200.0;
        from = max(from, min((flatly - 0.2) / nearer, low));
    }
    return from;
}

// The way a pixel looks with its normal map. The tangent says where the right of the image is, and its last number how strong the map is, in 127 parts of 32,
// negative where the image is mirrored. The middle of a colour is 128, which is flat.
vec3 bumped(vec3 normal, vec4 tangent, vec3 picture) {
    vec3 right = tangent.xyz - normal * dot(normal, tangent.xyz);
    if (dot(right, right) < 0.0001) return normal;
    right = normalize(right);
    vec3 up = cross(normal, right) * (tangent.w < 0.0 ? -1.0 : 1.0), bump = (picture * 255.0 - 128.0) / 127.0;
    bump.xy *= abs(tangent.w) * 127.0 / 32.0;
    return normalize(right * bump.x + up * bump.y + normal * max(bump.z, 0.05));
}

// The far versions of a normal map have the average of many normals, and in the last number how much of them was lost, as Mips in Java writes it.
// What was bumps is then a rougher surface, so that its highlight is as wide as all of theirs together. From close nothing is lost and nothing changes.
float roughened(float roughness, vec4 tangent, float kept) {
    float lost = (1.0 - kept) * (1.0 - kept) * min(abs(tangent.w) * 127.0 / 32.0, 2.0);
    if (lost < 0.00002 || dot(tangent.xyz, tangent.xyz) < 0.0001) return roughness;
    float power = 2.0 / pow(max(roughness, 0.05), 4.0) - 2.0;
    return pow(2.0 / (power / (1.0 + power * lost / max(1.0 - lost, 0.05)) + 2.0), 0.25);
}

// How much of the light from everywhere an image of occlusion lets through. The other six bits of {uses} are its strength.
float uncovered(float red, int uses) {
    return 1.0 - float(uses >> 2) / 63.0 * (1.0 - red);
}

// The same for what is reflected: a mirror only looks one way, so a crack that is dark from everywhere may still show something from the front.
float uncovered(float light, vec3 normal, vec3 toEye, float roughness) {
    return clamp(pow(max(dot(normal, toEye), 0.0) + light, exp2(-16.0 * roughness - 1.0)) - 1.0 + light, 0.0, 1.0);
}

// How much of the light that arrives from one point bounces to the eye. The way in between has to look along the normal.
float highlight(vec3 normal, vec3 toLight, vec3 toEye, float roughness) {
    float power = 2.0 / pow(max(roughness, 0.2), 4.0) - 1.9;
    return min((power + 2.0) / 8.0 * pow(max(dot(normal, normalize(toLight + toEye)), 0.0), power), 4.0);
}

// Share of the light that a surface reflects like a mirror: nothing on the matt blocks of Minecraft, all of its colour on metal, and more at a low angle.
vec3 mirrored(vec3 albedo, vec3 normal, vec3 toEye, float roughness, float metallic) {
    vec3 base = mix(vec3(0.04 * (1.0 - roughness)), albedo, metallic);
    return base + (max(vec3(1.0 - roughness), base) - base) * pow(1.0 - max(dot(normal, toEye), 0.0), 5.0);
}

// How bright Minecraft draws each side of a block: 1 on top, 0.8 to the north and south, 0.6 to the east and west, and 0.5 below.
// Light adds up before the curve of the screen, so the numbers here are those to the power of 2.2.
float shaded(vec3 normal) {
    return dot(normal * normal, vec3(0.325, normal.y > 0.0 ? 1.0 : 0.218, 0.612));
}

// Full light shows the colours of the texture and more light changes nothing. It gets there softly, from 0.8 to 1.2, so that lamps have no edge.
// Each colour does it alone: as in Minecraft, torches are white from close and warm from far.
vec3 exposed(vec3 light) {
    vec3 over = clamp(light - 0.8, 0.0, 0.4);
    return min(light, vec3(1.2)) - over * over / 0.8;
}

// The colour of a surface with the light that arrives and what it reflects.
vec3 lit(vec3 albedo, vec3 normal, vec3 toEye, vec3 light, vec3 shine, float roughness, float metallic) {
    vec3 color = albedo * (1.0 - metallic) * exposed(light) + exposed(shine) * mirrored(albedo, normal, toEye, roughness, metallic);
    return min(color, vec3(1.0)) * shaded(normal);
}
