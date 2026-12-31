#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <exiles_utilities:areas.glsl>

// Three pictures below each other: the land with its areas, the veil of leaves before it, and how deep both of them are.
uniform sampler2D Sampler0;

// Where this pixel is in the picture if it shows the highest thing there, and the way from there to the lowest.
layout(location = 0) in vec2 highest;
layout(location = 1) in vec2 slide;
layout(location = 2) in vec4 vertexColor;

layout(location = 0) out vec4 fragColor;

vec2 size;

ivec2 texel(vec2 at) { return ivec2(clamp(at * size, vec2(0.0), size - 1.0)); }
float depth(vec2 at, bool veil) {
    vec4 both = texelFetch(Sampler0, texel(at) + ivec2(0, 2 * int(size.y)), 0);
    vec2 one = veil ? both.ba : both.rg;
    return (one.x * 255.0 + one.y * 65280.0) / 65535.0;
}
vec4 look(vec2 at, float part) {
    float y = clamp(at.y * size.y, 0.5, size.y - 0.5) + part * size.y;
    return texture(Sampler0, vec2(at.x, y / (3.0 * size.y)));
}
// Whether the picture really shows what is there, and not only something near it.
bool sure = true;
// Follows the line of sight down until it meets what the picture shows. Below zero, there is nothing.
float meet(bool veil, float steps) {
    float close = 1.05 / steps + 0.002, best = 9.0, found = -1.0, before = -1.0;
    for (float i = 0.0; i <= steps; i += 1.0) {
        float k = i / steps, d = depth(highest + slide * k, veil), gap = k - d;
        if (gap < 0.0) continue;
        if (gap <= close) return abs(depth(highest + slide * d, veil) - d) <= close ? d : k;
        // Behind something high. Where that ends, the land behind it is the best guess.
        if (before >= 0.0 && d > before + close) { best = -1.0; found = k; }
        if (gap < best) { best = gap; found = k; }
        before = d;
    }
    if (veil) return -1.0;
    sure = false;
    return found;
}

void main() {
    ivec2 whole = textureSize(Sampler0, 0);
    size = vec2(whole.x, whole.y / 3);
    float way = length(slide * size);
    vec2 land = highest, leaves = highest;
    bool veiled = true;
    if (way < 0.05) {
        if (highest.x < 0.0 || highest.y < 0.0 || highest.x > 1.0 || highest.y > 1.0) discard;
    } else {
        float steps = clamp(ceil(way), 2.0, 64.0), k = meet(true, steps);
        land = highest + slide * meet(false, steps);
        veiled = k >= 0.0;
        leaves = highest + slide * k;
    }
    // Another picture below this one may know what is missing here.
    if ((int(vertexColor.g * 255.0 + 0.5) & 1) == 1 && (!sure || land != clamp(land, vec2(0.0), vec2(1.0)))) discard;
    vec3 color = look(land, 0.0).rgb;
    if (veiled) {
        vec4 veil = look(leaves, 1.0);
        color = color * (1.0 - veil.a) + veil.rgb;
    }
    if (vertexColor.a > 0.0) color = stand_out(color, int(texelFetch(Sampler0, texel(land), 0).a * 255.0 + 0.5), vertexColor);
    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0) * ColorModulator;
}