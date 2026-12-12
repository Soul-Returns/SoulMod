package com.soulreturns.soulkit.color

import com.soulreturns.soulkit.render.MsdfTextRenderState
import com.soulreturns.soulkit.render.RoundRectRenderState
import com.soulreturns.soulkit.render.ShapeRenderState
import com.soulreturns.soulkit.render.SoulRenderPipelines
import com.soulreturns.soulkit.render.TexturedQuadRenderState
import com.mojang.blaze3d.vertex.VertexConsumer
import com.soulreturns.soulkit.settings.ChromaSettings
import com.soulreturns.soulkit.settings.SoulKitSettings
import com.soulreturns.soulkit.scale.SoulUi
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import org.joml.Matrix3x2f
import org.joml.Matrix3x2fc
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Screen-space chroma: every pixel drawn in a chroma color takes its hue from one diagonal rainbow over the whole
 * window, `hue = fract((x + y) / size - phase)` with x right and y down in physical px, so the bands travel
 * down-right and every chroma text and shape drawn with SoulKit is a window onto the same moving rainbow
 * ([ChromaSettings.motion] "Across the screen"; "All together" drops the position term: one hue at a time). The
 * direction and the diagonal field follow SkyHanni's default chroma (its shader was a reference; no code taken).
 *
 * **How a color says "chroma"**: [ChromaColor.effective] returns [paint], an ARGB whose RGB is the reserved [MARK]
 * (the alpha stays the player's). Every SoulKit render state ([RoundRectRenderState], [MsdfTextRenderState],
 * [ShapeRenderState], [TexturedQuadRenderState]) checks [isChroma] and then draws with its pipeline's chroma
 * variant ([SoulRenderPipelines.chroma], the base shader with the `CHROMA` define): the vertex's position z, which
 * GUI drawing leaves at 0, carries the unwrapped hue parameter `(x + y) * slope - phase` of that vertex. It is
 * linear in screen position, so the rasterizer interpolates it exactly and the fragment shader only takes `fract`
 * and maps the hue to RGB. Scaled, moved or scissored elements all land on the same field.
 * Vanilla paths (`g.fill`, the Minecraft font, world rendering) cannot take the mark: use [fill] or [flatten].
 */
public object Chroma {
    /** The reserved RGB that marks a chroma color. A plain color that happens to equal it is nudged by one ([plain]). */
    public const val MARK: Int = 0x5B1D8E

    /**
     * SoulKit px per full rainbow along x (and along y): 200 physical px at UI scale 1.5 (1080p's default), as in the
     * approved mock. In SoulKit px, not physical px, so the rainbow keeps its size relative to the text and HUDs it
     * runs through at every UI scale and monitor (4K at scale 3 shows the same picture as 1080p at 1.5).
     */
    public const val SIZE: Float = 400f / 3f

    /** True when [argb] is a chroma color ([paint]). */
    public fun isChroma(argb: Int): Boolean = (argb and 0xFFFFFF) == MARK

    /** The marked color for a chroma color of [alpha] (0..255). */
    public fun paint(alpha: Int): Int = ((alpha and 0xFF) shl 24) or MARK

    /** [argb] as a plain color that never reads as chroma. */
    public fun plain(argb: Int): Int = if (isChroma(argb)) argb xor 1 else argb

    /** Seconds per hue loop at [speed] ([ChromaSettings.speed], 0.5-20; 6 = 3.3 s). */
    public fun cycleSeconds(speed: Float): Double = (20.0 / speed.coerceAtLeast(0.5f)).coerceIn(1.0, 40.0)

    private var phase = 0.0
    private var lastNs = 0L

    /**
     * How far the field has moved, in rainbows (0..1). Advanced by the time since the last call at the current speed,
     * so dragging the speed slider changes the pace without making the bands jump.
     */
    public fun phase(): Float {
        val now = System.nanoTime()
        if (lastNs != 0L) phase = (phase + (now - lastNs) / 1e9 / cycleSeconds(SoulKitSettings.current.chroma.speed)) % 1.0
        lastNs = now
        return phase.toFloat()
    }

    /** Hue change per GUI px of (x + y): 0 for "All together". */
    public fun slope(): Float {
        if (SoulKitSettings.current.chroma.motion == ChromaSettings.TOGETHER) return 0f
        val gs = Minecraft.getInstance().window.guiScale.toFloat()
        return gs / (SIZE * SoulUi.scale)
    }

    /** Adds a vertex at ([x], [y]) under [pose] whose z carries the hue parameter for the chroma shaders. */
    public fun vertex(vc: VertexConsumer, pose: Matrix3x2fc, x: Float, y: Float, slope: Float, phase: Float): VertexConsumer {
        val gx = pose.m00() * x + pose.m10() * y + pose.m20()
        val gy = pose.m01() * x + pose.m11() * y + pose.m21()
        return vc.addVertex(gx, gy, (gx + gy) * slope - phase)
    }

    /** The hue (0..1) at GUI px ([xGui], [yGui]) this frame. */
    public fun hueAt(xGui: Float, yGui: Float): Float {
        val h = (xGui + yGui) * slope() - phase()
        return h - floor(h)
    }

    /** [argb] as a plain color: a chroma color becomes the rainbow's color at GUI px ([xGui], [yGui]). */
    public fun flatten(argb: Int, xGui: Float, yGui: Float): Int =
        if (!isChroma(argb)) argb else (argb and 0xFF000000.toInt()) or (rainbow(hueAt(xGui, yGui)) and 0xFFFFFF)

    /** [argb] as a plain color where no screen position exists (world rendering): the hue at the screen's corner. */
    public fun flatten(argb: Int): Int = flatten(argb, 0f, 0f)

    /** [argb] as a plain color at the point ([x], [y]) of the current pose. */
    public fun flatten(argb: Int, pose: Matrix3x2fc, x: Float, y: Float): Int =
        if (!isChroma(argb)) argb
        else flatten(argb, pose.m00() * x + pose.m10() * y + pose.m20(), pose.m01() * x + pose.m11() * y + pose.m21())

    /** `g.fill` that understands chroma: a chroma color draws as part of the screen-space rainbow (same scissor). */
    public fun fill(g: GuiGraphicsExtractor, x0: Int, y0: Int, x1: Int, y1: Int, argb: Int) {
        if (!isChroma(argb)) {
            g.fill(x0, y0, x1, y1, argb)
            return
        }
        val ax = min(x0, x1)
        val bx = max(x0, x1)
        val ay = min(y0, y1)
        val by = max(y0, y1)
        if (bx == ax || by == ay) return
        val pose = Matrix3x2f(g.pose())
        val xs = floatArrayOf(ax.toFloat(), ax.toFloat(), bx.toFloat(), bx.toFloat())
        val ys = floatArrayOf(ay.toFloat(), by.toFloat(), by.toFloat(), ay.toFloat())
        val bounds = ScreenRectangle(ax, ay, bx - ax, by - ay).transformMaxBounds(pose)
        g.guiRenderState.addGuiElement(ShapeRenderState(pose, xs, ys, IntArray(4) { argb }, 4, bounds, chroma = true, scissor = g.scissorStack.peek()))
    }

    /**
     * The chroma palette of the approved mock (`mocks/scoreboard/mock.css`, Minecraft's chat colors §c §e §a §b §9 §d),
     * in order along the field (hue 0, 1/6, …, 5/6); after the last the field wraps to the first.
     */
    public val STOPS: IntArray = intArrayOf(0xFF5555, 0xFFFF55, 0x55FF55, 0x55FFFF, 0x5555FF, 0xFF55FF)

    /**
     * The chroma color at hue [h] (any real; only the fractional part counts) → 0xFFRRGGBB: [STOPS] blended linearly,
     * seamless at the wrap. The shaders' `chromaRgb` is the same function in closed form (ChromaTest checks both).
     */
    public fun rainbow(h: Float): Int {
        val x = (h - floor(h)) * STOPS.size
        val i = x.toInt().coerceIn(0, STOPS.size - 1)
        val f = x - i
        val a = STOPS[i]
        val b = STOPS[(i + 1) % STOPS.size]
        fun ch(shift: Int): Int {
            val ca = (a shr shift) and 0xFF
            val cb = (b shr shift) and 0xFF
            return (ca + (cb - ca) * f).roundToInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
