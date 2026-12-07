#version 330
#extension GL_ARB_separate_shader_objects : require

// Forza Optimizer "Vivid": vibrance (dull colours gain more saturation than already strong ones) and a soft S-curve.

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform VividConfig {
    float Saturation;
    float Contrast;
};

layout(location = 0) out vec4 fragColor;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

void main() {
    vec3 color = texture(InSampler, texCoord).rgb;
    float luma = dot(color, LUMA);
    float chroma = max(max(color.r, color.g), color.b) - min(min(color.r, color.g), color.b);
    color = mix(vec3(luma), color, 1.0 + (Saturation - 1.0) * (1.0 - chroma));
    color = clamp(color, 0.0, 1.0);
    color = mix(color, color * color * (3.0 - 2.0 * color), Contrast);
    fragColor = vec4(color, 1.0);
}
