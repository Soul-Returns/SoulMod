#version 330
#moj_import <soul:compat.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// The chroma variant of vanilla core/gui.vsh (POSITION_COLOR): Soul's shapes and fills in a chroma color
// (config/gui/render/Chroma.kt). Position.z carries the hue parameter, not depth.
LOC(0) in vec3 Position;
LOC(1) in vec4 Color;

LOC(0) out vec4 vertexColor;
LOC(1) out float chromaHue;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position.xy, 0.0, 1.0);
    chromaHue = Position.z;
    vertexColor = Color;
}
