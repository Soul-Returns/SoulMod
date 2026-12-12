#version 330
#moj_import <soulkit:compat.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// SoulKit's soft shadow (render/Shadows.kt). Vertex format SoulPanel.FORMAT:
//   UV0   pose-unit coordinates relative to the shape's center
//   Color the shadow color
//   UV1   the shape's half size, UV2 its corner radius and the Gaussian's standard deviation, all in quarter pixels
// Position.z, Normal and LineWidth are unused.
LOC(0) in vec3 Position;
LOC(1) in vec2 UV0;
LOC(2) in vec4 Color;
LOC(3) in ivec2 UV1;
LOC(4) in ivec2 UV2;
LOC(5) in vec3 Normal;
LOC(6) in float LineWidth;

LOC(0) out vec2 local;
LOC(1) flat out vec4 color;
LOC(2) flat out vec2 halfSize;
LOC(3) flat out vec2 shape; // radius, sigma

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position.xy, 0.0, 1.0);
    local = UV0;
    color = Color;
    halfSize = vec2(UV1) * 0.25;
    shape = vec2(UV2) * 0.25;
}
