#version 330
#extension GL_ARB_separate_shader_objects : require

// Optimized, feature "lod": distant simplified terrain. Positions are relative to the mesh region origin;
// ModelOffset is that origin relative to the camera, ModelViewMat the camera rotation.
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec2 horizontalOffset;
layout(location = 6) out float worldOffsetY;

void main() {
    vec3 pos = Position + ModelOffset;
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);

    sphericalVertexDistance = fog_spherical_distance(pos);
    cylindricalVertexDistance = fog_cylindrical_distance(pos);
    vertexColor = Color * ColorModulator;
    horizontalOffset = pos.xz;
    worldOffsetY = pos.y;
}
