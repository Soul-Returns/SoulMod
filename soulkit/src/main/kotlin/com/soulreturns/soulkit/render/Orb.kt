package com.soulreturns.soulkit.render

import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import org.joml.Matrix3x2f
import org.joml.Matrix3x2fc
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The brand orb (the mock's `.orb`): a sphere shaded by a radial gradient with its light spot at 35 % / 30 %
 * (`radial-gradient(circle at 35% 30%, light, color 45%, dark 85%)`, shader `core/kit_orb`) over a glow
 * (`box-shadow: 0 0 14px rgba(color, .7)`). The light and dark tones are derived from the one color in HSL, so the
 * mock's #3b82f6 gives about its #b8d4ff and #1d3fa8.
 */
public object Orb {
    /**
     * Draws an orb [size] px across centered on ([cx], [cy]) in [color]. [breath] 0..1 is the CSS `breathe` keyframe
     * (from `Motion.pingPong`): the glow widens from 14 to 24 px blur and brightens, and the orb scales up to 1.07.
     */
    public fun draw(g: GuiGraphicsExtractor, cx: Float, cy: Float, size: Float, color: Int, breath: Float = 0f, scissor: ScreenRectangle? = null) {
        if (size <= 0f) return
        val b = breath.coerceIn(0f, 1f)
        val r = size * 0.5f * (1f + 0.07f * b)
        val rgb = color and 0xFFFFFF
        val glowRgb = mixRgb(rgb, 0xFFFFFF, 0.25f * b)
        val glowAlpha = 0.7f + 0.25f * b
        Shadows.circle(g, cx, cy, r, 14f + 10f * b, (((glowAlpha * (color ushr 24)).roundToInt()) shl 24) or glowRgb, scissor)
        val hsl = HSL
        toHsl(rgb, hsl)
        val light = fromHsl(hsl[0], min(1f, hsl[1] + 0.09f), hsl[2] + (1f - hsl[2]) * 0.65f)
        val dark = fromHsl(hsl[0] + 7f / 360f, hsl[1] * 0.78f, hsl[2] * 0.65f)
        val a = color and 0xFF000000.toInt()
        g.guiRenderState.addGuiElement(OrbRenderState(Matrix3x2f(g.pose()), cx, cy, r, a or light, a or rgb, a or dark, scissor))
    }

    /** Scratch for [toHsl]; draws happen on the render thread. */
    private val HSL = FloatArray(3)

    private fun mixRgb(a: Int, b: Int, t: Float): Int {
        fun ch(s: Int) = (((a ushr s) and 0xFF) + (((b ushr s) and 0xFF) - ((a ushr s) and 0xFF)) * t).roundToInt()
        return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun toHsl(rgb: Int, out: FloatArray) {
        val r = ((rgb ushr 16) and 0xFF) / 255f
        val g = ((rgb ushr 8) and 0xFF) / 255f
        val b = (rgb and 0xFF) / 255f
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val l = (mx + mn) * 0.5f
        val d = mx - mn
        if (d == 0f) {
            out[0] = 0f; out[1] = 0f; out[2] = l
            return
        }
        val s = d / (1f - abs(2f * l - 1f))
        val h = if (mx == r) ((g - b) / d).mod(6f) else if (mx == g) (b - r) / d + 2f else (r - g) / d + 4f
        out[0] = h / 6f; out[1] = s; out[2] = l
    }

    private fun fromHsl(h: Float, s: Float, l: Float): Int {
        val a = s * min(l, 1f - l)
        // CSS Color 4's hslToRgb: channel n at k = (n + 12h) mod 12.
        fun ch(n: Float): Int {
            val k = (n + h * 12f).mod(12f)
            val v = l - a * max(-1f, min(min(k - 3f, 9f - k), 1f))
            return (v.coerceIn(0f, 1f) * 255f).roundToInt()
        }
        return (ch(0f) shl 16) or (ch(8f) shl 8) or ch(4f)
    }
}

/**
 * One [Orb] disc. Vertex data ([SoulPanel.FORMAT], `core/kit_orb.vsh`): Color the light tone, UV1 the color, UV2 the
 * dark tone (packed), LineWidth the radius.
 */
private class OrbRenderState(
    pose: Matrix3x2fc,
    private val cx: Float,
    private val cy: Float,
    private val r: Float,
    private val light: Int,
    private val mid: Int,
    private val dark: Int,
    scissor: ScreenRectangle?,
) : KitQuadState(pose, scissor, cx - r - 1f, cy - r - 1f, cx + r + 1f, cy + r + 1f) {
    override fun buildVertices(vc: VertexConsumer) {
        val e = r + 1f
        quad(vc, cx - e, cy - e, cx + e, cy + e, cx, cy, 0f, light, packRg(mid), packBa(mid), packRg(dark), packBa(dark), 0f, 0f, 0f, r)
    }

    override fun pipeline(): GuiRenderPipeline = SoulRenderPipelines.ORB
}
