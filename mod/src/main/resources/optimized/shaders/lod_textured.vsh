#version 330
#extension GL_ARB_separate_shader_objects : require

// Optimized, feature "lod": near distant terrain with block textures. UV0 is the corner of the face's sprite in the
// block atlas, UV2 the face's position in whole blocks (the texture repeats once per block), Color tint × shading.
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;
layout(location = 3) in ivec2 UV2;

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec2 horizontalOffset;
layout(location = 6) out float worldOffsetY;
layout(location = 4) flat out vec2 spriteCorner;
layout(location = 5) out vec2 tile;

void main() {
    vec3 pos = Position + ModelOffset;
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);

    sphericalVertexDistance = fog_spherical_distance(pos);
    cylindricalVertexDistance = fog_cylindrical_distance(pos);
    vertexColor = Color * ColorModulator;
    horizontalOffset = pos.xz;
    worldOffsetY = pos.y;
    spriteCorner = UV0;
    tile = vec2(UV2);
}
