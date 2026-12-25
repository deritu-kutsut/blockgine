#version 330
#extension GL_ARB_separate_shader_objects : require

#include <blockgine:scene.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;
layout(location = 3) in vec4 Normal;
layout(location = 4) in vec4 Material;

#ifdef MAPS
layout(location = 5) in vec4 Tangent;
layout(location = 6) in vec4 Light;
layout(location = 6) out vec4 tangent;
layout(location = 7) out vec4 ownLight;
#endif

layout(location = 0) out vec3 worldPosition;
layout(location = 1) out vec2 texCoord;
layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec4 normalGlow;
layout(location = 4) out vec2 surface;
// Where it is touched by the glint, and which one, or 0.
layout(location = 5) out vec3 glint;

#ifdef MIRROR_SIDE
// Whether it is of what moves. RenderQueue gives the layers.
layout(location = 8) out float moves;
#endif

void main() {
    float last = floor(Material.w * 255.0 + 0.5), kind = mod(last, 4.0);
    vec3 there = swayed(Position, last);
    gl_Position = ViewProj * vec4(there, 1.0);
    // Only the depth changes, so the shapes stay where they are. In the matrix, a share of the distance is that share of the closest one that is seen.
    vec4 depth = vec4(ViewProj[0].z, ViewProj[1].z, ViewProj[2].z, ViewProj[3].z);
    vec4 away = vec4(ViewProj[0].w, ViewProj[1].w, ViewProj[2].w, ViewProj[3].w);
    float turned = dot(depth.xyz, away.xyz) / dot(away.xyz, away.xyz);
    gl_Position.z += ahead(there, Normal.xyz, floor(Material.z * 255.0 + 0.5)) * (depth.w - turned * away.w);
    worldPosition = there;
    texCoord = UV0;
    vertexColor = Color;
    normalGlow = Normal;
    surface = Material.xy;
#ifdef MIRROR_SIDE
    float layer = floor(Material.z * 255.0 + 0.5);
    moves = layer > 63.5 ? 1.0 : 0.0;
#endif
    glint = vec3(glinting(UV0, kind), kind);
#ifdef MAPS
    tangent = Tangent;
    ownLight = Light;
#endif
}
