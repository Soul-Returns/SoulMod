#version 330
#moj_import <soulkit:compat.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

// SoulKit's glass surface (render/Surfaces.kt). Layers in CSS paint order, composited premultiplied: the fill over
// the whole rounded box; the top highlight (inset 0 1px 0: inside the box but outside the box moved down by a
// hairline); the ring band inside the edge (a hairline is whole physical pixels, at least one; a wider ring is exact,
// so a growing pulse ring keeps its inner edge on the dot); then the radial light: a 230 px circle at .15 fading out
// by 65 % over the box and a 170 px circle at .9 fading out by 70 % on the hairline band, both times the light.
LOC(0) in vec2 local;
LOC(1) flat in vec2 halfSize;
LOC(2) flat in vec4 fillColor;
LOC(3) flat in vec4 ringColor;
LOC(4) flat in vec4 highColor;
LOC(5) flat in vec4 tint;
LOC(6) flat in vec2 shape;
LOC(7) flat in vec2 lightPos;

LOC(0) out vec4 fragColor;

float roundedBoxSDF(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

// One physical pixel of coverage centered on the edge (as core/panel).
float coverage(float d, float px) {
    return clamp(0.5 - d / px, 0.0, 1.0);
}

vec4 over(vec4 top, vec4 under) {
    return top + under * (1.0 - top.a);
}

vec4 layer(vec4 c, float a) {
    return vec4(c.rgb, 1.0) * (c.a * a);
}

void main() {
    vec2 p = local;
    float r = min(shape.x < 0.0 ? 1e6 : shape.x, min(halfSize.x, halfSize.y));
    float d = roundedBoxSDF(p, halfSize, r);
    vec2 px2 = vec2(dFdx(p.x), dFdy(p.x));
    vec2 py2 = vec2(dFdx(p.y), dFdy(p.y));
    float px = max(sqrt(abs(px2.x * py2.y - px2.y * py2.x)), 1e-4);
    float outer = coverage(d, px);
    if (outer <= 0.0) {
        discard;
    }
    float hair = max(ceil(1.0 / px - 0.05), 1.0) * px;

    vec4 c = layer(fillColor, outer);
    if (highColor.a > 0.0) {
        float shifted = coverage(roundedBoxSDF(p - vec2(0.0, hair), halfSize, r), px);
        c = over(layer(highColor, outer * (1.0 - shifted)), c);
    }
    if (shape.y > 0.0) {
        float sw = shape.y <= 1.5 ? max(ceil(shape.y / px - 0.05), 1.0) * px : shape.y;
        c = over(layer(ringColor, outer - coverage(d + sw, px)), c);
    }
    if (tint.a > 0.0) {
        float dist = length(p - lightPos);
        c = over(layer(vec4(tint.rgb, 0.15 * tint.a), outer * clamp(1.0 - dist / (230.0 * 0.65), 0.0, 1.0)), c);
        float band = outer - coverage(d + hair, px);
        c = over(layer(vec4(tint.rgb, 0.9 * tint.a), band * clamp(1.0 - dist / (170.0 * 0.7), 0.0, 1.0)), c);
    }
    if (c.a <= 0.0) {
        discard;
    }
    fragColor = vec4(c.rgb / c.a, c.a) * ColorModulator;
}
