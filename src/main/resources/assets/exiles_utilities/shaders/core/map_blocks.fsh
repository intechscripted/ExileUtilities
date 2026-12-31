#version 330
#extension GL_ARB_separate_shader_objects : require

// How one piece of the world is seen. The first three lead from a place in it to the screen and into the depth.
layout(std140) uniform MapPiece {
    vec4 Across;
    vec4 Down;
    vec4 Deep;
    vec4 Look;
    // Pixels for each block, how fast water gets murky, how much of the leaves is left, and blocks for each step.
    vec4 More;
    // The tints of water.
    ivec4 Waters[2];
};
uniform sampler2D Skins;

layout(location = 0) in vec4 place;
layout(location = 1) flat in vec4 paint;
layout(location = 2) flat in vec4 near;
layout(location = 3) flat in vec4 corners;
layout(location = 4) flat in vec4 murk;
layout(location = 5) flat in uvec4 skin;
layout(location = 6) flat in vec2 self;

layout(location = 0) out vec4 fragColor;

void main() {
#ifdef COARSE
    // Each quarter has its own colour.
    int part = (place.x < 0.5 ? 0 : 1) + (place.y < 0.5 ? 0 : 2);
    uint v = part == 0 ? skin.x : part == 1 ? skin.x >> 24u | skin.y << 8u : part == 2 ? skin.y >> 16u | skin.z << 16u : skin.z >> 8u;
    vec4 color = vec4(vec3(v & 255u, v >> 8u & 255u, v >> 16u & 255u) / 255.0, 1.0);
#else
    int size = int(skin.z), level = 0;
    // The same smaller version of the texture as in the drawn map.
    for (float fine = float(size) / More.x; fine > 1.5 && level < 4; fine *= 0.5) level++;
    int side = size >> level;
    vec4 color = texelFetch(Skins, (ivec2(skin.xy) >> level) + clamp(ivec2(floor(place.zw * float(side))), ivec2(0), ivec2(side - 1)), level);
#ifdef SIDE
    color.a = 1.0;
#else
    if (color.a < self.y) discard;
#endif
    float bright = self.x;
#ifdef SIDE
    // The light runs smoothly from block to block, with darker corners.
    if (More.x >= 1.9) {
        vec2 off = place.xy - 0.5;
        int l = off.x < 0.0 ? 0 : 1, t = off.y < 0.0 ? 0 : 1;
        off = abs(off);
        bright = mix(mix(bright, near[l], off.x), mix(near[2 + t], corners[t * 2 + l], off.x), off.y);
    }
#endif
    color.rgb *= paint.rgb * bright;
    if ((skin.w & 2u) != 0u) color = vec4(color.rgb * 1.15 * 0.55, 0.55);
    color.rgb = mix(color.rgb, murk.rgb * color.a, murk.a);
#endif
#ifdef LEAVES
    color *= More.z;
#endif
#ifdef FULL
    // The alpha of the finished picture is the area.
    color.a = paint.a;
#endif
    fragColor = color;
}