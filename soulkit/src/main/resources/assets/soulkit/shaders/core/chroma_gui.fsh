#version 330
#moj_import <soulkit:compat.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

// The chroma variant of vanilla core/gui.fsh: the rainbow at the interpolated hue parameter, alpha from the vertex.
LOC(0) in vec4 vertexColor;
LOC(1) in float chromaHue;

LOC(0) out vec4 fragColor;

// Chroma palette of mocks/scoreboard: FF5555 FFFF55 55FF55 55FFFF 5555FF FF55FF, linear between stops, wrapping.
// Identical in every Soul shader and equal to Kotlin's Chroma.rainbow (ChromaTest checks both).
vec3 chromaRgb(float h) {
    return 1.0 / 3.0 + 2.0 / 3.0 * clamp(abs(fract(h + vec3(0.0, 2.0 / 3.0, 1.0 / 3.0)) * 6.0 - 3.0) - 1.0, 0.0, 1.0);
}

void main() {
    if (vertexColor.a == 0.0) {
        discard;
    }
    fragColor = vec4(chromaRgb(chromaHue), vertexColor.a) * ColorModulator;
}
