// Nvidium-style terrain (feature nvidium): shared declarations of the task, mesh and fragment shaders.
// Uniform blocks have the same std140 layouts as vanilla's fog/globals/projection/terrainglobals includes.
layout(std430, set = 0, binding = 0) readonly buffer Vertices { uint vertexData[]; };
layout(std430, set = 0, binding = 1) readonly buffer Commands { uint commandData[]; };
layout(std430, set = 0, binding = 2) readonly buffer Sections { uint sectionData[]; };
layout(std140, set = 0, binding = 3) uniform Projection { mat4 ProjMat; };
layout(std140, set = 0, binding = 4) uniform Globals {
    ivec3 CameraBlockPos; float GlintAlpha; vec3 CameraOffset; float GameTime; vec2 ScreenSize; int MenuBlurRadius; int UseRgss;
};
layout(std140, set = 0, binding = 5) uniform Fog {
    vec4 FogColor; float FogEnvironmentalStart; float FogEnvironmentalEnd; float FogRenderDistanceStart; float FogRenderDistanceEnd;
    float FogSkyEnd; float FogCloudsEnd;
};
layout(std140, set = 0, binding = 6) uniform TerrainUniform { mat4 ModelViewMat; ivec2 TextureSize; };
layout(set = 0, binding = 7) uniform sampler2D Sampler0;
layout(set = 0, binding = 8) uniform sampler2D Sampler2;
layout(push_constant) uniform DrawInfo { uint commandBase; uint sectionBase; uint commandCount; } draw;

struct TaskPayload { uint command; };
