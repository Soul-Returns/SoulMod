#version 330
#moj_import <soul:compat.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// Mirrors vanilla core/position_tex_color.vsh. Vertex format: POSITION_TEX_COLOR. UV0 carries SIGNED
// composable-unit coordinates relative to the quad center (so the fragment SDF works in composable
// units and the corner radius scales with the UI). abs(UV0) at every corner equals the composable
// half-size, forwarded to the fragment as a flat varying. Fragment shaders: core/round_rect, core/pet_glow.
LOC(0) in vec3 Position;
LOC(1) in vec2 UV0;
LOC(2) in vec4 Color;

LOC(0) out vec2 texCoord0;
LOC(1) flat out vec2 halfSize;
LOC(2) out vec4 vertexColor;
#ifdef CHROMA
// Screen-space chroma (config/gui/render/Chroma.kt): Position.z carries the hue parameter, not depth.
LOC(3) out float chromaHue;
#endif

void main() {
#ifdef CHROMA
    gl_Position = ProjMat * ModelViewMat * vec4(Position.xy, 0.0, 1.0);
    chromaHue = Position.z;
#else
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
#endif
    texCoord0 = UV0;
    halfSize = abs(UV0);
    vertexColor = Color;
}
