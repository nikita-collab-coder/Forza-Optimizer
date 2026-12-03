#version 330
#extension GL_ARB_separate_shader_objects : require

// Optimized, feature "lod": the simplified terrain is only drawn outside the area covered by real chunks.
#include <minecraft:fog.glsl>

layout(std140) uniform LodInfo {
    // x: horizontal distance from the camera inside which real chunks are drawn; y: brightness
    vec4 LodParams;
    // x: camera height within its 16-block section; y: vertical render distance in sections (real chunks are drawn
    // only where the section is at most that many sections above or below the camera's)
    vec4 LodVertical;
};

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) in vec4 vertexColor;
layout(location = 3) in vec2 horizontalOffset;
layout(location = 6) in float worldOffsetY;

layout(location = 0) out vec4 fragColor;

void main() {
    if (length(horizontalOffset) < LodParams.x && abs(floor((worldOffsetY + LodVertical.x) / 16.0)) <= LodVertical.y) {
        discard; // the real chunks are drawn here
    }
    fragColor = apply_fog(vec4(vertexColor.rgb * LodParams.y, vertexColor.a), sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
