#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <exiles_utilities:areas.glsl>

// A picture with several pixels for each one on the screen. Their alpha is the code of the area.
uniform sampler2D Sampler0;
#ifdef LEAVES
// The leaves that fade, already as faint as they should be.
uniform sampler2D Sampler1;
#endif

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

void main() {
    ivec2 dimensions = textureSize(Sampler0, 0);
    vec2 size = vec2(dimensions);
    int times = max(1, int(dFdx(texCoord0.x) * size.x + 0.5));
    ivec2 at = ivec2(floor(texCoord0 * size / float(times))) * times;
    vec3 color = vec3(0.0);
    for (int y = 0; y < times; y++) for (int x = 0; x < times; x++) {
        ivec2 sampleAt = clamp(at + ivec2(x, y), ivec2(0), dimensions - 1);
        vec3 one = texelFetch(Sampler0, sampleAt, 0).rgb;
#ifdef LEAVES
        vec4 leaf = texelFetch(Sampler1, sampleAt, 0);
        one = one * (1.0 - leaf.a) + leaf.rgb;
#endif
        color += one;
    }
    color /= float(times * times);
    if (vertexColor.a > 0.0) color = stand_out(color, int(texelFetch(Sampler0, clamp(at, ivec2(0), dimensions - 1), 0).a * 255.0 + 0.5), vertexColor);
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0) * ColorModulator;
}