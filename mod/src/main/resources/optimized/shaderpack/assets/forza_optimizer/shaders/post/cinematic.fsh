#version 330
#extension GL_ARB_separate_shader_objects : require

// Forza Optimizer "Cinematic": an S-curve on brightness only (colours keep their hue, white stays white), split toning
// (slightly cool shadows, warm highlights), a little more saturation and a vignette.

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform CinematicConfig {
    float Contrast;
    float Toning;
    float Vignette;
};

layout(location = 0) out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
const vec3 SHADOW_TINT = vec3(-0.015, 0.005, 0.03);
const vec3 HIGHLIGHT_TINT = vec3(0.035, 0.012, -0.03);

void main() {
    vec3 color = texture(InSampler, texCoord).rgb;
    float luma = dot(color, LUMA);
    float curved = mix(luma, luma * luma * (3.0 - 2.0 * luma), Contrast);
    color *= curved / max(luma, 1.0e-4);
    color += mix(SHADOW_TINT, HIGHLIGHT_TINT, curved) * Toning;
    color = mix(vec3(dot(color, LUMA)), color, 1.1);
    vec2 centered = texCoord - 0.5;
    color *= 1.0 - Vignette * smoothstep(0.15, 0.75, dot(centered, centered) * 2.0);
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
