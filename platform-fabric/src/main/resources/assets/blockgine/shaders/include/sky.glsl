// The sky of a level that has one, and what falls from it. The pictures are those of SkySheet in Java, and the map is the one of Roofs.

float chance(vec2 of) {
    vec3 p = fract(vec3(of.xyx) * 0.1031);
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z);
}

vec3 plain(vec3 color) {
    return pow(color, vec3(2.2));
}

// How high the highest thing of a column is, or -512.
float roof(vec2 at, sampler2D roofs) {
    ivec2 column = ivec2(floor(at - Roofed.xy));
    if (Roofed.z <= 0.0 || any(lessThan(column, ivec2(0))) || any(greaterThanEqual(column, ivec2(Roofed.zw)))) return -512.0;
    vec2 parts = texelFetch(roofs, column, 0).rg * 255.0;
    return (floor(parts.x + 0.5) * 256.0 + floor(parts.y + 0.5)) / 64.0 - 512.0;
}

// Whether there is a cloud over a place of their floor, from 0 to 1.
float cloud(vec2 at, sampler2D sheet) {
    return texelFetch(sheet, ivec2(mod(floor((at - vec2(0.86, 0.51) * Wind.w) / 8.0), 256.0)), 0).a;
}

// How much of the sun a cloud lets through on its way to a point. Between two pixels it goes softly.
float clouded(vec3 position, sampler2D sheet) {
    if (Clouds.w <= 0.0) return 1.0;
    vec2 at = position.xz + SunDirection.xz / SunDirection.y * (Clouds.y - position.y);
    vec2 between = (at - vec2(0.86, 0.51) * Wind.w) / 8.0 - 0.5, part = smoothstep(0.0, 1.0, fract(between));
    vec2 corner = (floor(between) + 0.5) * 8.0 + vec2(0.86, 0.51) * Wind.w;
    float over = mix(mix(cloud(corner, sheet), cloud(corner + vec2(8.0, 0.0), sheet), part.x), mix(cloud(corner + vec2(0.0, 8.0), sheet), cloud(corner + vec2(8.0), sheet), part.x), part.y);
    return 1.0 - over * Clouds.w;
}

// The pixel of a disc of the sky that is {size} wide, or nothing.
vec4 disc(vec3 way, vec3 middle, float size, ivec2 from, sampler2D sheet) {
    float along = dot(way, middle);
    if (along <= 0.5) return vec4(0.0);
    vec3 right = normalize(cross(middle, vec3(0.0, 0.0, 1.0))), up = cross(right, middle);
    vec2 at = vec2(dot(way, right), dot(way, up)) / along / size;
    if (any(greaterThanEqual(abs(at), vec2(1.0)))) return vec4(0.0);
    return texelFetch(sheet, from + ivec2((at * 0.5 + 0.5) * 32.0), 0);
}

// What is seen that way when nothing is in front of it.
vec3 heaven(vec3 way, sampler2D sheet) {
    vec3 color = mix(FogColor.rgb, Heaven.rgb, smoothstep(0.0, 0.55, way.y));
    if (way.y > -0.05) {
        // Red around a low sun, and only near the horizon.
        float toSun = max(dot(normalize(way.xz + vec2(0.0001)), normalize(SunPlace.xz + vec2(0.0001))), 0.0);
        color = mix(color, vec3(0.95, 0.3, 0.07), Moves.y * toSun * toSun * toSun * (1.0 - smoothstep(0.0, 0.4, abs(way.y))) * 0.75);
        if (SunPlace.w > 0.0) {
            // They go around with the sun, in squares on the sides of a cube.
            vec3 across = normalize(cross(SunPlace.xyz, vec3(0.0, 0.0, 1.0))), turned = vec3(dot(way, SunPlace.xyz), dot(way, across), way.z), size = abs(turned);
            float most = max(size.x, max(size.y, size.z)), side = most == size.x ? 0.0 : most == size.y ? 1.0 : 2.0;
            vec2 at = (side == 0.0 ? turned.yz : side == 1.0 ? turned.zx : turned.xy) / most * 26.0, cell = floor(at);
            float lot = chance(cell + side * 71.0 + (turned.x + turned.y + turned.z > 0.0 ? 17.0 : 0.0));
            if (lot > 0.8) {
                vec2 off = abs(fract(at) - 0.25 - 0.5 * vec2(chance(cell + 5.0), chance(cell + 9.0)));
                if (max(off.x, off.y) < 0.03 + 0.045 * fract(lot * 57.0)) color += vec3(0.75, 0.8, 0.95) * SunPlace.w * fract(lot * 31.0) * smoothstep(0.0, 0.25, way.y);
            }
        }
        float clear = 1.0 - Clouds.z;
        vec4 sun = disc(way, SunPlace.xyz, 0.24, ivec2(384, 0), sheet);
        color += plain(sun.rgb) * sun.a * clear;
        int face = int(MoonPlace.w);
        vec4 moon = disc(way, MoonPlace.xyz, 0.17, ivec2(384 + face % 4 * 32, 32 + face / 4 * 32), sheet);
        color += plain(moon.rgb) * moon.a * clear * 0.8;
        if (Clouds.x > 0.0 && way.y > 0.01 && Eye.y < Clouds.y - 1.0) {
            // Flat ones, as with the fast graphics of Minecraft, with a second picture a little higher for their sides.
            float far = (Clouds.y - Eye.y) / way.y, seen = 0.8 * (1.0 - smoothstep(180.0, 520.0, far)), shade = 1.0;
            float there = seen > 0.0 ? cloud(Eye.xz + way.xz * far, sheet) : 0.0;
            if (seen > 0.0 && there < 0.5) {
                there = cloud(Eye.xz + way.xz * (far + 3.0 / way.y), sheet);
                shade = 0.8;
            }
            color = mix(color, min((SkyColor.rgb * 1.1 + SunColor.rgb * 0.6) * shade * Moves.z, vec3(1.0)), there * seen);
        }
    }
    return mix(FogColor.rgb, min(color, vec3(1.0)), smoothstep(-0.05, 0.0, way.y) * Heaven.w);
}

// Rain and snow between the eye and what it sees, {reach} metres away: a colour as it is on the screen, and how much it covers.
// They are painted on sheets that stand in the world, every two metres, and each metre of a sheet has a time of its own.
vec4 falling(vec3 way, float reach, sampler2D sheet, sampler2D roofs) {
    if (Falling.x + Falling.y <= 0.0) return vec4(0.0);
    vec3 over = vec3(0.0);
    float left = 1.0, sheets = Falling.z;
    vec3 light = pow(min(SkyColor.rgb + SunColor.rgb * 0.5 + 0.04, vec3(1.0)), vec3(1.0 / 2.2));
    for (int axis = 0; axis < 2; axis++) {
        float along = axis == 0 ? way.x : way.z, eye = axis == 0 ? Eye.x : Eye.z;
        // Who looks along a sheet does not see it, so there the others count.
        float weight = smoothstep(0.3, 0.7, abs(along) / max(abs(way.x) + abs(way.z), 0.0001));
        if (weight <= 0.0 || abs(along) < 0.02) continue;
        float toward = sign(along), first = ceil((eye * toward + Falling.w) / 2.0);
        for (int i = 0; i < int(sheets) + 1; i++) {
            float place = (first + float(i)) * 2.0 * toward, far = (place - eye) / along;
            if (far >= reach) break;
            // The first and the last one come and go softly while the camera moves.
            float order = (abs(place - eye) - Falling.w) / 2.0, seen = min(min(order, 1.0), sheets - order) * weight * smoothstep(0.4, 2.0, far);
            if (seen <= 0.0) continue;
            vec3 at = Eye.xyz + way * far;
            float top = roof(at.xz, roofs);
            // Where the level is open so that the hero is seen, what falls on its roof would be in front of him.
            if (at.y < top || Eye.y > Ceiling.x && top > Ceiling.x) continue;
            float column = axis == 0 ? at.z : at.x;
            for (int kind = 0; kind < 2; kind++) {
                float much = kind == 0 ? Falling.x : Falling.y;
                if (much <= 0.0) continue;
                float side = column + (kind == 0 ? 0.0 : 0.12 * sin(at.y * 1.3 + Moves.x * 0.41887902));
                float own = chance(vec2(floor(side), place + float(axis) * 311.0 + 0.5));
                if (own >= much) continue;
                vec2 pixel = vec2(fract(side), 1.0 - fract(at.y / 4.0 + Moves.x * (kind == 0 ? 3.0 : 0.25) + own * 7.0));
                vec4 drop = texelFetch(sheet, ivec2(pixel * vec2(63.99, 255.99)) + ivec2(256 + kind * 64, 0), 0);
                // Paler than its picture from above, where there is a dark floor behind it and not the sky.
                float cover = min(drop.a * (kind == 0 ? 1.5 : 1.0), 0.9) * seen;
                vec3 color = kind == 0 ? mix(drop.rgb, vec3(0.78, 0.86, 1.0), 0.25 + 0.4 * clamp(-way.y * 1.5, 0.0, 1.0)) : drop.rgb;
                over += left * cover * color * light;
                left *= 1.0 - cover;
            }
        }
    }
    return left > 0.999 ? vec4(0.0) : vec4(over / (1.0 - left), 1.0 - left);
}
