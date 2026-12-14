#version 330
#moj_import <soulkit:compat.glsl>
#moj_import <minecraft:dynamictransforms.glsl>

// Sprites (SoulRenderPipelines.SPRITE, vertex shader core/msdf_text): a copy of vanilla core/position_tex_color.fsh,
// the texture tinted by the vertex color. SoulKit's own, so a server pack overriding vanilla's shader leaves it alone.
uniform sampler2D Sampler0;

LOC(0) in vec2 texCoord0;
LOC(1) in vec4 vertexColor;

LOC(0) out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, texCoord0) * vertexColor;
    if (color.a == 0.0) {
        discard;
    }
    fragColor = color * ColorModulator;
}
