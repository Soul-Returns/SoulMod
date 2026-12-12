#version 330
#moj_import <soulkit:compat.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// SoulKit's brand orb (render/Orb.kt). Vertex format SoulPanel.FORMAT:
//   UV0       pose-unit coordinates relative to the orb's center
//   Color     the light tone, UV1 the color, UV2 the dark tone (RGBA8 packed into two shorts)
//   LineWidth the radius
// Position.z and Normal are unused.
LOC(0) in vec3 Position;
LOC(1) in vec2 UV0;
LOC(2) in vec4 Color;
LOC(3) in ivec2 UV1;
LOC(4) in ivec2 UV2;
LOC(5) in vec3 Normal;
LOC(6) in float LineWidth;

LOC(0) out vec2 local;
LOC(1) flat out vec4 lightColor;
LOC(2) flat out vec4 midColor;
LOC(3) flat out vec4 darkColor;
LOC(4) flat out float radius;

vec4 unpack(ivec2 v) {
    ivec2 u = v & 0xFFFF;
    return vec4(float(u.x >> 8), float(u.x & 255), float(u.y >> 8), float(u.y & 255)) / 255.0;
}

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position.xy, 0.0, 1.0);
    local = UV0;
    lightColor = Color;
    midColor = unpack(UV1);
    darkColor = unpack(UV2);
    radius = LineWidth;
}
