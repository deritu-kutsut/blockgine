// Pictures of all that is around a point: the six sides of a box, three in each row, each one seeing a little over 90 degrees, so that they overlap.
// SceneRenderer has the same number and the same order.
const float SPREAD = 1.03;

// Where a way from the middle touches the box, from 0 to 1 in its side. {away} is the distance along the way that the side looks.
vec2 boxed(vec3 from, out vec2 corner, out float away) {
    vec3 size = abs(from);
    float side;
    vec2 at;
    if (size.x >= size.y && size.x >= size.z) {
        float s = from.x > 0.0 ? 1.0 : -1.0;
        side = from.x > 0.0 ? 0.0 : 1.0;
        away = size.x;
        at = vec2(s * from.z, from.y);
    } else if (size.y >= size.z) {
        float s = from.y > 0.0 ? 1.0 : -1.0;
        side = from.y > 0.0 ? 2.0 : 3.0;
        away = size.y;
        at = vec2(s * from.x, from.z);
    } else {
        float s = from.z > 0.0 ? 1.0 : -1.0;
        side = from.z > 0.0 ? 4.0 : 5.0;
        away = size.z;
        at = vec2(-s * from.x, from.y);
    }
    corner = vec2(mod(side, 3.0), floor(side / 3.0));
    return at / (away * SPREAD) * 0.5 + 0.5;
}

// The picture of what shines sees: all the ways around a place opened out into a square, once for each of five kinds of surface, from a mirror to a rough one.
// The largest has MIRROR pixels on each side and each of the others half of the one before. There are two such pictures side by side.
const float MIRROR = 384.0;

vec2 tile(float level) {
    return level < 0.5 ? vec2(0.0) : vec2(MIRROR * (1.0 - exp2(1.0 - level)), MIRROR);
}

// From -1 to 1 in both. The top is in the middle.
vec2 opened(vec3 way) {
    way /= abs(way.x) + abs(way.y) + abs(way.z);
    if (way.y >= 0.0) return way.xz;
    return (1.0 - abs(way.zx)) * vec2(way.x >= 0.0 ? 1.0 : -1.0, way.z >= 0.0 ? 1.0 : -1.0);
}

vec3 closed(vec2 at) {
    // A pixel over the edge is the one that touches it on the way around, so that nobody sees a line there.
    if (abs(at.x) > 1.0) at = vec2(sign(at.x) * 2.0 - at.x, -at.y);
    if (abs(at.y) > 1.0) at = vec2(-at.x, sign(at.y) * 2.0 - at.y);
    vec3 way = vec3(at.x, 1.0 - abs(at.x) - abs(at.y), at.y);
    if (way.y < 0.0) way.xz = (1.0 - abs(way.zx)) * vec2(way.x >= 0.0 ? 1.0 : -1.0, way.z >= 0.0 ? 1.0 : -1.0);
    return normalize(way);
}
