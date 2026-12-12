#version 330
#moj_import <soulkit:compat.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

// SoulKit's soft shadow (render/Shadows.kt): a rounded box convolved with a Gaussian. Along x a row of the box is an
// interval, whose blur is exact with erf; along y the Gaussian's mass over SAMPLES slices of the box's rows (exact
// per slice, erf again) weights each slice's row, so straight sides are exact and corners close. A deviation under
// half a pixel becomes the plain anti-aliased shape.
LOC(0) in vec2 local;
LOC(1) flat in vec4 color;
LOC(2) flat in vec2 halfSize;
LOC(3) flat in vec2 shape;

LOC(0) out vec4 fragColor;

#define SAMPLES 12

// Abramowitz and Stegun 7.1.26 (error under 1.5e-7).
float erfApprox(float x) {
    float a = abs(x);
    float t = 1.0 / (1.0 + 0.3275911 * a);
    float y = 1.0 - ((((1.061405429 * t - 1.453152027) * t + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * exp(-a * a);
    return x < 0.0 ? -y : y;
}

void main() {
    vec2 p = local;
    vec2 b = halfSize;
    float r = min(shape.x, min(b.x, b.y));
    vec2 px2 = vec2(dFdx(p.x), dFdy(p.x));
    vec2 py2 = vec2(dFdx(p.y), dFdy(p.y));
    float px = max(sqrt(abs(px2.x * py2.y - px2.y * py2.x)), 1e-4);
    float sigma = max(shape.y, 0.4 * px);
    float k = 0.70710678 / sigma;
    float y0 = max(-b.y, p.y - 3.0 * sigma);
    float y1 = min(b.y, p.y + 3.0 * sigma);
    if (y0 >= y1) {
        discard;
    }
    float step = (y1 - y0) / float(SAMPLES);
    float prev = erfApprox((p.y - y0) * k);
    float a = 0.0;
    for (int i = 0; i < SAMPLES; i++) {
        float next = erfApprox((p.y - (y0 + step * float(i + 1))) * k);
        float ym = y0 + step * (float(i) + 0.5);
        float dy = max(abs(ym) - (b.y - r), 0.0);
        float w = b.x - r + sqrt(max(r * r - dy * dy, 0.0));
        a += 0.5 * (prev - next) * 0.5 * (erfApprox((p.x + w) * k) - erfApprox((p.x - w) * k));
        prev = next;
    }
    a *= color.a;
    if (a <= 0.0) {
        discard;
    }
    fragColor = vec4(color.rgb, a) * ColorModulator;
}
