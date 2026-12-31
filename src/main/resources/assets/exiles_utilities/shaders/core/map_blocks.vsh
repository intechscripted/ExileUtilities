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
// The shapes, packed by Carver and Molder. The kinds are SHAPE, CUBE, SIDE and COARSE.
uniform usamplerBuffer Shapes;

invariant gl_Position;

// Where on the shape, and where on its texture.
layout(location = 0) out vec4 place;
layout(location = 1) flat out vec4 paint;
layout(location = 2) flat out vec4 near;
layout(location = 3) flat out vec4 corners;
layout(location = 4) flat out vec4 murk;
layout(location = 5) flat out uvec4 skin;
layout(location = 6) flat out vec2 self;

const float LIGHT[16] = float[16](0.301203, 0.314422, 0.329793, 0.347666, 0.368449, 0.392615, 0.420715, 0.453390, 0.491384, 0.535562, 0.586933, 0.646666, 0.716124, 0.796888, 0.890800, 1.0);

float left(uint v) { return float(int(v << 16u) >> 16); }
float right(uint v) { return float(int(v) >> 16); }
float small(uint v, uint from) { return float(int(v << (24u - from)) >> 24) / 64.0; }
vec3 color(uint v) { return vec3(v & 255u, v >> 8u & 255u, v >> 16u & 255u) / 255.0; }
uvec4 skin_of(uint code, uint flags) { return uvec4((code & 127u) * 16u, (code >> 7u & 127u) * 16u, 16u << (code >> 14u), flags); }
vec4 murk_of(uint wet) {
    uint deep = wet & 31u;
    if (deep == 0u) return vec4(0.0);
    int kind = int(wet >> 5u), tint = Waters[kind >> 2][kind & 3];
    return vec4(float(tint >> 11 & 31) / 31.0 * 0.50, float(tint >> 5 & 63) / 63.0 * 0.55, float(tint & 31) / 31.0 * 0.62, deep == 31u ? 1.0 : 1.0 - exp(-More.y * float(deep)));
}
// The corner of a full side, and its two edges. The sides are numbered as in the game: up, north, south, west, east from 1 to 5.
vec3 start_of(uint d) { return vec3(d == 5u ? 1.0 : 0.0, d == 1u ? 1.0 : 0.0, d == 3u ? 1.0 : 0.0); }
vec3 on_side(uint d, vec2 p) { return start_of(d) + (d < 4u ? vec3(p.x, 0.0, 0.0) : vec3(0.0, 0.0, p.x)) + (d == 1u ? vec3(0.0, 0.0, p.y) : vec3(0.0, p.y, 0.0)); }

void main() {
    int corner = gl_VertexIndex % 4, shape = gl_VertexIndex / 4;
    vec2 p = vec2(corner == 1 || corner == 2 ? 1.0 : 0.0, corner >= 2 ? 1.0 : 0.0);
    vec3 at;
    float layer = 0.0;
    bool hidden = false;
    near = corners = vec4(0.0);
    murk = vec4(0.0);
    skin = uvec4(0u);
    self = vec2(1.0, 0.02);
#ifdef SHAPE
    uvec4 one = texelFetch(Shapes, shape * 2), two = texelFetch(Shapes, shape * 2 + 1);
    vec3 a = vec3(left(one.z), right(one.z), left(one.w)) / 1024.0, b = vec3(right(one.w), left(two.x), right(two.x)) / 1024.0;
    at = vec3(left(one.x) / 256.0, float(one.y & 32767u) / 64.0, right(one.x) / 256.0) + a * p.x + b * p.y;
    // Shapes that look away are not drawn. A second layer on the same spot comes a little closer.
    bool away = dot(cross(a, b), Look.xyz) >= 0.0;
    layer = float(one.y >> 15u & 7u);
    uint flags = one.y >> 18u & 3u;
    // Plants have two sides, and the texture is mirrored on the back.
    hidden = away && flags != 3u;
    vec2 q = p;
    if (away) { if (abs(a.y) > abs(b.y)) q.y = 1.0 - p.y; else q.x = 1.0 - p.x; }
    self = vec2(LIGHT[one.y >> 20u & 15u], (flags & 2u) != 0u ? 0.1 : 0.02);
    paint = vec4(color(two.y), float(one.y >> 24u) / 255.0);
    murk = murk_of(two.y >> 24u);
    skin = skin_of(two.w >> 16u, flags == 1u ? 2u : 0u);
    vec2 uv = vec2(small(two.z, 0u), small(two.z, 8u)) + q.x * vec2(small(two.z, 16u), small(two.z, 24u)) + q.y * vec2(small(two.w, 0u), small(two.w, 8u));
#endif
#ifdef CUBE
    // Three sides of each block are seen at most.
    int part = shape % 3;
    uvec4 one = texelFetch(Shapes, shape / 3);
    uint d = part == 0 ? 1u : part == 1 ? (Look.z > 0.0 ? 2u : 3u) : (Look.x > 0.0 ? 4u : 5u);
    at = vec3(one.x & 63u, one.x >> 12u & 511u, one.x >> 6u & 63u) + on_side(d, p);
    hidden = (one.x >> (20u + d) & 1u) == 0u;
    self.x = LIGHT[one.z >> ((d - 1u) * 4u) & 15u];
    paint = vec4(color(one.y) * (d == 1u ? 1.0 : d < 4u ? 0.82 : 0.64), float(one.y >> 24u) / 255.0);
    skin = skin_of(one.w >> 8u & 65535u, 0u);
    vec2 uv = d == 1u ? p : vec2(d == 2u || d == 5u ? 1.0 - p.x : p.x, 1.0 - p.y);
#endif
#ifdef SIDE
    uvec4 one = texelFetch(Shapes, shape);
    uint d = one.x >> 21u & 7u, way = one.x >> 24u & 7u;
    at = vec3(one.x & 63u, one.x >> 12u & 511u, one.x >> 6u & 63u) + on_side(d, p);
    self.x = LIGHT[one.x >> 27u & 15u];
    for (int i = 0; i < 4; i++) {
        near[i] = (one.w >> uint(i) & 1u) != 0u ? self.x * 0.55 : LIGHT[one.z >> uint(i * 4) & 15u];
        corners[i] = (one.w >> uint(i + 4) & 1u) != 0u ? self.x * 0.55 : LIGHT[one.z >> uint(i * 4 + 16) & 15u];
    }
    paint = vec4(color(one.y), float(one.y >> 24u) / 255.0);
    murk = murk_of(one.w >> 24u);
    skin = skin_of(one.w >> 8u & 65535u, 1u);
    vec2 uv = (way & 1u) != 0u ? p.yx : p;
    if ((way & 2u) != 0u) uv.x = 1.0 - uv.x;
    if ((way & 4u) != 0u) uv.y = 1.0 - uv.y;
#endif
#ifdef COARSE
    uvec4 one = texelFetch(Shapes, shape);
    uint d = one.x >> 21u & 7u;
    at = (vec3(one.x & 63u, one.x >> 12u & 511u, one.x >> 6u & 63u) + on_side(d, p)) * More.w;
    paint = vec4(0.0, 0.0, 0.0, float(one.x >> 24u) / 255.0);
    skin = uvec4(one.y, one.z, one.w, 0u);
#ifdef LEAVES
    hidden = d == 2u ? Look.z <= 0.0 : d == 3u ? Look.z >= 0.0 : d == 4u ? Look.x <= 0.0 : d == 5u && Look.x >= 0.0;
#endif
    vec2 uv = p;
#endif
    place = vec4(p, uv);
    vec4 to = vec4(at, 1.0);
    gl_Position = hidden ? vec4(2.0, 2.0, 2.0, 1.0) : vec4(dot(Across, to), dot(Down, to), dot(Deep, to) + layer * Look.w, 1.0);
}