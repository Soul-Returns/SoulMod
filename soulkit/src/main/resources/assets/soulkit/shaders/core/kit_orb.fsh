#version 330
#moj_import <soulkit:compat.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

// SoulKit's brand orb (render/Orb.kt): radial-gradient(circle at 35% 30%, light, color 45%, dark 85%) on a disc.
// CSS sizes that circle to the farthest corner of the box: from (35 %, 30 %) that is (100 %, 100 %), 1.9105 radii
// away in disc units.
LOC(0) in vec2 local;
LOC(1) flat in vec4 lightColor;
LOC(2) flat in vec4 midColor;
LOC(3) flat in vec4 darkColor;
LOC(4) flat in float radius;

LOC(0) out vec4 fragColor;

void main() {
    vec2 p = local;
    vec2 px2 = vec2(dFdx(p.x), dFdy(p.x));
    vec2 py2 = vec2(dFdx(p.y), dFdy(p.y));
    float px = max(sqrt(abs(px2.x * py2.y - px2.y * py2.x)), 1e-4);
    float cover = clamp(0.5 - (length(p) - radius) / px, 0.0, 1.0);
    if (cover <= 0.0) {
        discard;
    }
    float t = length(p / max(radius, 1e-4) - vec2(-0.3, -0.4)) / 1.9105;
    vec4 c = t < 0.45 ? mix(lightColor, midColor, t / 0.45) : mix(midColor, darkColor, clamp((t - 0.45) / 0.4, 0.0, 1.0));
    fragColor = vec4(c.rgb, c.a * cover) * ColorModulator;
}
