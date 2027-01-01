// How one area of the map stands out from the rest. The colour of the vertices holds two areas, because one can fade into another:
// red has the new one in its lower four bits and the old one above, blue how far the change is, green how much the border glows, and alpha how much of all this can be seen in its
// upper four bits and how much darker the other areas are in the lower ones.

// The colours of Areas.ALL.
const vec3 AREAS[10] = vec3[10](vec3(0.0), vec3(0.49, 0.78, 0.31), vec3(0.72, 0.49, 1.0), vec3(0.31, 0.80, 0.68), vec3(0.93, 0.83, 0.49),
        vec3(0.92, 0.50, 0.25), vec3(0.95, 0.31, 0.23), vec3(0.70, 0.75, 0.85), vec3(0.17, 0.80, 0.80), vec3(0.31, 0.63, 1.0));

// The code of a pixel has its area in the lower four bits, and the way to the border above them.
vec3 beside(vec3 color, int code, int area, float glow, float dark) {
    float grey = dot(color, vec3(0.30, 0.59, 0.11));
    if ((code & 15) != area || area > 9) return mix(color, mix(color, vec3(grey), 0.72) * 0.66, dark);
    float near = 1.0 - min(float(code >> 4) / 9.0, 1.0);
    vec3 changed = mix(vec3(grey), color, 1.22) * 1.12;
    changed = mix(changed, AREAS[area] * (0.55 + grey), near * near * 0.75 * glow);
    if (code < 16) changed = mix(changed, mix(AREAS[area], vec3(1.0), 0.45), glow);
    return changed;
}
vec3 stand_out(vec3 color, int code, vec4 how) {
    int both = int(how.r * 255.0 + 0.5), much = int(how.a * 255.0 + 0.5);
    float dark = float(much & 15) / 15.0;
    vec3 next = beside(color, code, both & 15, how.g, dark);
    if (how.b < 1.0) next = mix(beside(color, code, both >> 4, how.g, dark), next, how.b);
    return mix(color, next, float(much >> 4) / 15.0);
}