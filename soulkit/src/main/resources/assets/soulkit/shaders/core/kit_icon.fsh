#version 330
#moj_import <soulkit:compat.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

// SoulKit's line icons (icon/KitIcons.kt). The atlas (tools/soulkit/icons.py) stores per texel the distance to the
// nearest stroke centerline (red, 0..STROKE_RANGE viewBox units) and the signed distance to the filled parts (green,
// -FILL_OFFSET..FILL_RANGE - FILL_OFFSET). The stroke's edge is that distance minus half the width, so any width
// works and crossing strokes merge; the edge fades over one physical pixel, measured from the UV derivatives.
uniform sampler2D Sampler0;

LOC(0) in vec2 texCoord0;
LOC(1) flat in vec4 vertexColor;
LOC(2) flat in float stroke;

LOC(0) out vec4 fragColor;

void main() {
    vec4 s = texture(Sampler0, texCoord0);
    float d = min(s.r * STROKE_RANGE - stroke * 0.5, s.g * FILL_RANGE - FILL_OFFSET);
    vec2 u = texCoord0 * vec2(textureSize(Sampler0, 0)) / TEXELS_PER_UNIT;
    vec2 ux = dFdx(u);
    vec2 uy = dFdy(u);
    float px = max(sqrt(abs(ux.x * uy.y - ux.y * uy.x)), 1e-4);
    float alpha = clamp(0.5 - d / px, 0.0, 1.0);
    if (alpha <= 0.0) {
        discard;
    }
    vec4 color = vertexColor * ColorModulator;
    fragColor = vec4(color.rgb, color.a * alpha);
}
