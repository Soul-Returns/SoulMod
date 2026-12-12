#version 330
#moj_import <soulkit:compat.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// SoulKit's line icons (icon/KitIcons.kt). Vertex format KitIcons.FORMAT: position, atlas UV, color, and LineWidth
// the stroke width in viewBox units.
LOC(0) in vec3 Position;
LOC(1) in vec2 UV0;
LOC(2) in vec4 Color;
LOC(3) in float LineWidth;

LOC(0) out vec2 texCoord0;
LOC(1) flat out vec4 vertexColor;
LOC(2) flat out float stroke;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    texCoord0 = UV0;
    vertexColor = Color;
    stroke = LineWidth;
}
