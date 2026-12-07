#version 330
#moj_import <soul:compat.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// Soul's rounded panel (config/gui/render/SoulPanel.kt): a fill and an optional ring of any radius in one quad, every
// parameter per vertex so panels of any shape batch in one draw. Vertex format SoulPanel.FORMAT:
//   Position  xy = GUI position, z = the chroma hue parameter (Chroma.kt), never depth
//   UV0       signed composable-unit coordinates relative to the quad center (as core/round_rect)
//   Color     fill color
//   UV1       ring color, RGBA8 packed into two shorts (RG, BA); with no ring: the clip box's x0, y0
//   UV2       second ring color, packed the same way; with no ring: the clip box's x1, y1
//             (clip box: SoulPanel.slice, in eighth units relative to the quad center, as UV0)
//   Normal    x = radius * 2 (127 = pill), y = ring width * 4, z = rounded corners (1 TL, 2 TR, 4 BR, 8 BL), each a
//             whole number over 127
//   LineWidth ring gradient phase in turns, negative = one ring color
LOC(0) in vec3 Position;
LOC(1) in vec2 UV0;
LOC(2) in vec4 Color;
LOC(3) in ivec2 UV1;
LOC(4) in ivec2 UV2;
LOC(5) in vec3 Normal;
LOC(6) in float LineWidth;

LOC(0) out vec2 texCoord0;
LOC(1) out float chromaHue;
LOC(2) flat out vec2 halfSize;
LOC(3) flat out vec4 fillColor;
LOC(4) flat out vec4 ringColor;
LOC(5) flat out vec4 ringColor2;
// x = fill, y = ring, z = second ring color: 1 when that color is chroma (Chroma.MARK).
LOC(6) flat out vec3 chromaOn;
LOC(7) flat out vec3 shape; // radius (negative = pill), ring width, gradient phase (negative = none)
LOC(8) flat out int corners;
LOC(9) flat out vec4 clipBox;

vec4 unpack(ivec2 v) {
    ivec2 u = v & 0xFFFF;
    return vec4(float(u.x >> 8), float(u.x & 255), float(u.y >> 8), float(u.y & 255)) / 255.0;
}

float marked(vec4 c) {
    ivec3 b = ivec3(round(c.rgb * 255.0));
    return (b == ivec3(0x5B, 0x1D, 0x8E)) ? 1.0 : 0.0;
}

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position.xy, 0.0, 1.0);
    chromaHue = Position.z;
    texCoord0 = UV0;
    halfSize = abs(UV0);
    fillColor = Color;
    ringColor = unpack(UV1);
    ringColor2 = unpack(UV2);
    chromaOn = vec3(marked(fillColor), marked(ringColor), marked(ringColor2));
    clipBox = vec4(UV1, UV2) * 0.125;
    float r = round(Normal.x * 127.0);
    shape = vec3(r >= 127.0 ? -1.0 : r * 0.5, round(Normal.y * 127.0) * 0.25, LineWidth);
    corners = int(round(Normal.z * 127.0));
}
