#version 330
#extension GL_ARB_separate_shader_objects : require

// Forza Optimizer "Ambient occlusion": darkens inside corners (where blocks meet) from the depth buffer.
// The depth buffer is reverse-Z, so depth is proportional to 1/distance: on any flat surface it changes linearly across
// the screen. For pairs of samples on opposite sides of a pixel, a pixel that lies further than the surface through
// its two neighbours is in a concave corner and gets darker; flat surfaces and outer edges stay as they are. Pairs that
// jump over an object's outline (sky, the hand, a block far behind) are ignored, so outlines get no dark halos.

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(std140) uniform AoConfig {
    float Strength;
    float Radius;
};

layout(location = 0) out vec4 fragColor;

const float NEAR = 0.05;          // the game's near plane
const int PAIRS = 8;
const float GOLDEN_ANGLE = 2.39996323;

float distanceOf(float depth) {
    return NEAR / max(depth, 1.0e-7);
}

void main() {
    vec3 color = texture(InSampler, texCoord).rgb;
    float depth = texture(DepthSampler, texCoord).r;
    if (depth <= 0.0) {           // sky: nothing was drawn
        fragColor = vec4(color, 1.0);
        return;
    }
    float dist = distanceOf(depth);
    // Radius blocks in pixels at this distance (for the default field of view: 0.7 * height pixels per block at 1 block)
    float radiusPixels = clamp(Radius * 0.7 * InSize.y / dist, 1.5, 40.0);
    float range = Radius * 2.0;
    float occlusion = 0.0;
    for (int i = 0; i < PAIRS; i++) {
        float angle = float(i) * GOLDEN_ANGLE;
        float r = radiusPixels * sqrt((float(i) + 0.5) / float(PAIRS));
        vec2 offset = vec2(cos(angle), sin(angle)) * r / InSize;
        float depthA = texture(DepthSampler, texCoord + offset).r;
        float depthB = texture(DepthSampler, texCoord - offset).r;
        float distA = distanceOf(depthA);
        float distB = distanceOf(depthB);
        if (depthA <= 0.0 || depthB <= 0.0 || abs(distA - dist) > range || abs(distB - dist) > range) {
            continue;
        }
        float surface = distanceOf(0.5 * (depthA + depthB));
        occlusion += clamp((dist - surface) / (Radius * 0.5), 0.0, 1.0);
    }
    occlusion /= float(PAIRS);
    float fade = 1.0 - smoothstep(48.0, 96.0, dist);
    fragColor = vec4(color * (1.0 - Strength * occlusion * fade), 1.0);
}
