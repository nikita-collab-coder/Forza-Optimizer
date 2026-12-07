#version 330
#extension GL_ARB_separate_shader_objects : require

// Forza Optimizer "Sharpen": contrast-adaptive sharpening (the idea of AMD FidelityFX CAS): flat areas and strong
// edges are sharpened less than soft detail, so textures get crisper without halos.

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(std140) uniform SharpenConfig {
    float Sharpness;
};

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 texel = 1.0 / InSize;
    vec3 c = texture(InSampler, texCoord).rgb;
    vec3 n = texture(InSampler, texCoord + vec2(0.0, -texel.y)).rgb;
    vec3 s = texture(InSampler, texCoord + vec2(0.0, texel.y)).rgb;
    vec3 w = texture(InSampler, texCoord + vec2(-texel.x, 0.0)).rgb;
    vec3 e = texture(InSampler, texCoord + vec2(texel.x, 0.0)).rgb;
    vec3 lo = min(c, min(min(n, s), min(w, e)));
    vec3 hi = max(c, max(max(n, s), max(w, e)));
    vec3 amount = sqrt(clamp(min(lo, 1.0 - hi) / max(hi, vec3(1.0e-4)), 0.0, 1.0));
    vec3 weight = amount * (-1.0 / mix(8.0, 5.0, Sharpness));
    vec3 color = (c + (n + s + w + e) * weight) / (1.0 + 4.0 * weight);
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
