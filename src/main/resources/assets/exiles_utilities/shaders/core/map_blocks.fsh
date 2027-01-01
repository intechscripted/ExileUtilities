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
    int size = int(skin.z);
    // The screen-space footprint grows as faces turn edge-on. Use it to filter the
    // original block texture continuously instead of letting distant texels shimmer.
    // The atlas coordinates are clamped inside each skin at every mip level.
    vec2 dx = dFdx(place.zw) * float(size), dy = dFdy(place.zw) * float(size);
    float footprint = max(length(dx), length(dy));
    float lod = clamp(log2(max(footprint, 1.0)), 0.0, 4.0);
    int first = int(floor(lod)), second = min(first + 1, 4);
    float a = float(size >> first), b = float(size >> second);
    vec2 finePixel = vec2(ivec2(skin.xy) >> first) + clamp(place.zw * a, vec2(0.5), vec2(a - 0.5));
    vec2 coarsePixel = vec2(ivec2(skin.xy) >> second) + clamp(place.zw * b, vec2(0.5), vec2(b - 0.5));
    vec4 fine = textureLod(Skins, finePixel / vec2(textureSize(Skins, first)), float(first));
    vec4 coarse = textureLod(Skins, coarsePixel / vec2(textureSize(Skins, second)), float(second));
    vec4 color = mix(fine, coarse, fract(lod));
    // At close range the original crisp Minecraft texels remain. Crossfade the
    // spatial sampling when a texel approaches a pixel instead of switching on a threshold.
    if (footprint < 1.0) {
        vec4 exact = texelFetch(Skins, ivec2(skin.xy) + clamp(ivec2(floor(place.zw * float(size))), ivec2(0), ivec2(size - 1)), 0);
        color = mix(exact, color, smoothstep(0.55, 1.0, footprint));
    }
#ifdef SIDE
    color.a = 1.0;
#else
#ifdef LEAVES
    // Fade the cutout edge through its threshold instead of making a texel pop.
    // The camera distance never changes the topology or the depth test of the canopy.
    float coverage = smoothstep(self.y * 0.5, self.y, color.a);
    if (coverage <= 0.0) discard;
    color *= coverage;
#else
    if (color.a < self.y) discard;
#endif
#endif
    float bright = self.x;
#ifdef SIDE
    // The light runs smoothly from block to block, with darker corners.
    float ao = smoothstep(1.5, 2.3, More.x);
    if (ao > 0.0) {
        vec2 off = place.xy - 0.5;
        int l = off.x < 0.0 ? 0 : 1, t = off.y < 0.0 ? 0 : 1;
        off = abs(off);
        float shaded = mix(mix(bright, near[l], off.x), mix(near[2 + t], corners[t * 2 + l], off.x), off.y);
        bright = mix(bright, shaded, ao);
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