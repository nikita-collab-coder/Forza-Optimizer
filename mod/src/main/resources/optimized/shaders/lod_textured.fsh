#version 330
#extension GL_ARB_separate_shader_objects : require

// Optimized, feature "lod": textured distant terrain, drawn only outside the area covered by real chunks.
#include <minecraft:fog.glsl>

uniform sampler2D Sampler0;

layout(std140) uniform LodInfo {
    // x: horizontal distance inside which real chunks are drawn; y: brightness; zw: size of one block sprite in the atlas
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
layout(location = 4) flat in vec2 spriteCorner;
layout(location = 5) in vec2 tile;

layout(location = 0) out vec4 fragColor;

void main() {
    if (length(horizontalOffset) < LodParams.x && abs(floor((worldOffsetY + LodVertical.x) / 16.0)) <= LodVertical.y) {
        discard; // the real chunks are drawn here
    }
    // the sprite repeats once per block; explicit gradients keep the mip level smooth across the repeat seams
    vec2 uv = spriteCorner + fract(tile) * LodParams.zw;
    vec4 texel = textureGrad(Sampler0, uv, dFdx(tile) * LodParams.zw, dFdy(tile) * LodParams.zw);
    // transparent texels (gaps between leaves, glass) show a dark interior, like leaves on "Fast" graphics
    vec3 surface = mix(vec3(0.22), texel.rgb, texel.a);
    vec4 color = vec4(vertexColor.rgb * surface * LodParams.y, 1.0);
    fragColor = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
