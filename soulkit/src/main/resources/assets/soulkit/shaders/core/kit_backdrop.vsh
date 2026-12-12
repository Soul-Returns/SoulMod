#version 330
#moj_import <soulkit:compat.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// SoulKit's backdrop dim (render/Backdrop.kt). Vertex format SoulPanel.FORMAT:
//   UV0   position in the gradient's ellipse (1 = its edge)
//   Color the center color, UV1 the edge color (RGBA8 packed into two shorts)
// Position.z, UV2, Normal and LineWidth are unused.
LOC(0) in vec3 Position;
LOC(1) in vec2 UV0;
LOC(2) in vec4 Color;
LOC(3) in ivec2 UV1;
LOC(4) in ivec2 UV2;
LOC(5) in vec3 Normal;
LOC(6) in float LineWidth;

LOC(0) out vec2 ellipse;
LOC(1) flat out vec4 centerColor;
LOC(2) flat out vec4 edgeColor;

vec4 unpack(ivec2 v) {
    ivec2 u = v & 0xFFFF;
    return vec4(float(u.x >> 8), float(u.x & 255), float(u.y >> 8), float(u.y & 255)) / 255.0;
}

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position.xy, 0.0, 1.0);
    ellipse = UV0;
    centerColor = Color;
    edgeColor = unpack(UV1);
}
