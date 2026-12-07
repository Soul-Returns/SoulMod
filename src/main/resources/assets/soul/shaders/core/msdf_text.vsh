#version 330
#moj_import <soul:compat.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// Copy of core/position_tex_color.vsh — POSITION_TEX_COLOR, passes atlas UV + color through.
LOC(0) in vec3 Position;
LOC(1) in vec2 UV0;
LOC(2) in vec4 Color;

LOC(0) out vec2 texCoord0;
LOC(1) out vec4 vertexColor;
#ifdef CHROMA
// Screen-space chroma (config/gui/render/Chroma.kt): Position.z carries the hue parameter, not depth.
LOC(2) out float chromaHue;
#endif

void main() {
#ifdef CHROMA
    gl_Position = ProjMat * ModelViewMat * vec4(Position.xy, 0.0, 1.0);
    chromaHue = Position.z;
#else
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
#endif
    texCoord0 = UV0;
    vertexColor = Color;
}
