#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <exiles_utilities:areas.glsl>

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

void main() {
    vec3 color = texture(Sampler0, texCoord0).rgb;
    if (vertexColor.a > 0.0) {
        // The alpha of a pixel is no transparency, but the code of its area.
        ivec2 size = textureSize(Sampler0, 0);
        int code = int(texelFetch(Sampler0, clamp(ivec2(texCoord0 * vec2(size)), ivec2(0), size - 1), 0).a * 255.0 + 0.5);
        color = stand_out(color, code, vertexColor);
    }
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0) * ColorModulator;
}