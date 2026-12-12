#version 330
#moj_import <soulkit:compat.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

// SoulKit's backdrop dim (render/Backdrop.kt): an elliptical radial gradient, interpolated premultiplied as CSS does.
LOC(0) in vec2 ellipse;
LOC(1) flat in vec4 centerColor;
LOC(2) flat in vec4 edgeColor;

LOC(0) out vec4 fragColor;

void main() {
    float t = clamp(length(ellipse), 0.0, 1.0);
    vec4 c = mix(vec4(centerColor.rgb * centerColor.a, centerColor.a), vec4(edgeColor.rgb * edgeColor.a, edgeColor.a), t);
    if (c.a <= 0.0) {
        discard;
    }
    fragColor = vec4(c.rgb / c.a, c.a) * ColorModulator;
}
