#version 330
#moj_import <soulkit:compat.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// SoulKit's glass surface (render/Surfaces.kt): fill, hairline ring, top highlight and radial light in one quad.
// Vertex format SoulPanel.FORMAT:
//   Position  xy = GUI position, z = the light's center: (x + 2048) * 4096 + (y + 2048), x and y in half pixels
//             relative to the quad center
//   UV0       pose-unit coordinates relative to the quad center
//   Color     fill color
//   UV1       ring color, RGBA8 packed into two shorts (RG, BA)
//   UV2       highlight color, packed the same way
//   Normal    the light's tint (rgb)
//   LineWidth radius * 2 (255 = pill) + 256 * light (0..255) + 65536 * ring width * 4, a whole number
LOC(0) in vec3 Position;
LOC(1) in vec2 UV0;
LOC(2) in vec4 Color;
LOC(3) in ivec2 UV1;
LOC(4) in ivec2 UV2;
LOC(5) in vec3 Normal;
LOC(6) in float LineWidth;

LOC(0) out vec2 local;
LOC(1) flat out vec2 halfSize;
LOC(2) flat out vec4 fillColor;
LOC(3) flat out vec4 ringColor;
LOC(4) flat out vec4 highColor;
LOC(5) flat out vec4 tint; // rgb, a = light amount
LOC(6) flat out vec2 shape; // radius (negative = pill), ring width
LOC(7) flat out vec2 lightPos;

vec4 unpack(ivec2 v) {
    ivec2 u = v & 0xFFFF;
    return vec4(float(u.x >> 8), float(u.x & 255), float(u.y >> 8), float(u.y & 255)) / 255.0;
}

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position.xy, 0.0, 1.0);
    local = UV0;
    halfSize = abs(UV0);
    fillColor = Color;
    ringColor = unpack(UV1);
    highColor = unpack(UV2);
    int p = int(LineWidth + 0.5);
    int r2 = p & 255;
    shape = vec2(r2 == 255 ? -1.0 : float(r2) * 0.5, float(p >> 16) * 0.25);
    tint = vec4(clamp(Normal, 0.0, 1.0), float((p >> 8) & 255) / 255.0);
    int z = int(Position.z + 0.5);
    lightPos = vec2(float((z >> 12) - 2048), float((z & 4095) - 2048)) * 0.5;
}
