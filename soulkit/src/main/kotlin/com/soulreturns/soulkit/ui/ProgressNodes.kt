package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.render.Progress
import com.soulreturns.soulkit.render.Shapes
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor

/** The arithmetic of progress parts: clamping and the percent they show. */
internal object ProgressMath {
    /** [value] as a fraction 0..1: NaN and anything below 0 is 0, anything above 1 is 1. */
    public fun clamp(value: Float): Float = if (value.isNaN()) 0f else value.coerceIn(0f, 1f)

    /** [value] out of [max] as a clamped fraction ([max] of 0 or less: 0). */
    public fun fraction(value: Double, max: Double): Float = if (max <= 0.0 || value.isNaN()) 0f else clamp((value / max).toFloat())

    /** Whole percent of [fraction], rounded down so an unfinished task never reads 100 % ("99%", "100%"). */
    public fun percentOf(fraction: Float): Int {
        val f = clamp(fraction)
        return if (f >= 1f) 100 else floor(f * 100f + 1e-4f).toInt().coerceAtMost(99)
    }

    /** [percentOf] as text, "40%". */
    public fun percent(fraction: Float): String = percentOf(fraction).toString() + "%"
}

/** The retained fill of a [ProgressBar] or [ProgressRing]: it grows in on first show and glides to each new value. */
internal class ProgressState : NodeState() {
    /** The shown fraction (0..1). */
    public val fill: Tween = Tween(0f)

    internal var mounted = false

    override fun running(now: Long): Boolean = super.running(now) || fill.running(now)

    internal fun follow(target: Float, now: Long) {
        if (!mounted) {
            mounted = true
            fill.snap(0f)
            fill.to(target, Tokens.Motion.BAR, Easings.STANDARD, Tokens.Motion.ENTER_DELAY, now)
        } else if (fill.target != target) {
            fill.to(target, Tokens.Motion.ICON, Easings.STANDARD, now = now)
        }
    }
}

/**
 * A progress bar (the mock's leaderboard bars): a pill track in [tint] with the fill growing to [value] (0..1, clamped),
 * or, when [value] is null, a segment sweeping across (indeterminate; a still segment when motion is reduced). An
 * optional [title] line sits above it with the percent at its right ([showValue]). The fill grows in on first show and
 * glides to each new value. Stretches to the width it is given; 160 px on its own.
 */
public class ProgressBar(
    /** The fraction done (clamped to 0..1), or null while unknown. */
    public val value: Float?,
    /** The fill color, or null for the theme's accent. */
    public val tint: Int?,
    /** The line above the bar, or null for none. */
    public val title: String?,
    /** Whether the percent shows at the right of the title line. */
    public val showValue: Boolean,
    /** The bar's thickness in px. */
    public val thickness: Int,
) : Node() {
    private val fraction = value?.let { ProgressMath.clamp(it) }
    private val percentText: String? = if (showValue && fraction != null) ProgressMath.percent(fraction) else null
    private val hasHeader = title != null || percentText != null

    init {
        label = title
    }

    override val radius: Float get() = SoulPanel.PILL

    override fun newState(): NodeState = ProgressState()

    override fun accepts(state: NodeState): Boolean = state is ProgressState

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        var minW = 0f
        if (title != null) minW += ctx.textWidth(title, TITLE)
        if (percentText != null) minW += ctx.textWidth(percentText, VALUE) + 8f
        val w = maxOf(ceil(minW).toInt(), minOf(maxW, NATURAL_W))
        return size(w, barTop() + thickness)
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int {
        var minW = 0f
        if (title != null) minW += ctx.textWidth(title, TITLE)
        if (percentText != null) minW += ctx.textWidth(percentText, VALUE) + 8f
        return maxOf(ceil(minW).toInt(), 24)
    }

    private fun barTop(): Int = if (hasHeader) lineHeightOf(TITLE) + 5 else 0

    override fun dynamic(now: Long): Boolean = fraction == null && !Motion.reduced

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val c = tint ?: t.accent
        if (hasHeader) {
            if (title != null) d.text(title, contentX.toFloat(), contentY.toFloat(), TITLE, t.textSecondary)
            if (percentText != null) {
                val tw = d.textWidth(percentText, VALUE)
                d.text(percentText, contentX + contentW - tw, contentY.toFloat(), VALUE, t.textStrong)
            }
        }
        val x0 = contentX
        val y0 = contentY + barTop()
        val x1 = contentX + contentW
        val y1 = y0 + thickness
        val track = d.color(c, TRACK_ALPHA)
        val f = fraction
        if (f != null) {
            val st = state as ProgressState
            st.follow(f, d.now)
            Progress.bar(d.g, x0, y0, x1, y1, st.fill.value(d.now), track, d.color(c), SoulPanel.PILL, d.scissor)
            return
        }
        d.panel(x0, y0, x1, y1, SoulPanel.PILL, track)
        val w = x1 - x0
        val seg = (w * SWEEP_LENGTH).toInt().coerceAtLeast(thickness * 2)
        val s0 = if (Motion.reduced) {
            x0 + (w - seg) / 2
        } else {
            val p = Easings.IN_OUT_CUBIC.ease(Motion.loop(SWEEP_MS, d.now))
            x0 - seg + ((w + seg) * p).toInt()
        }
        SoulPanel.slice(d.g, x0, y0, x1, y1, SoulPanel.PILL, maxOf(s0, x0), y0, minOf(s0 + seg, x1), y1, d.color(c), d.scissor)
    }

    override fun narration(): String {
        val f = fraction
        val what = if (f == null) "in progress" else ProgressMath.percent(f)
        return if (title != null) "$title, progress bar, $what" else "Progress bar, $what"
    }

    private companion object {
        val TITLE = Tokens.Type.DETAIL
        val VALUE = TypeStyle(10.5f, 600, 0f, false, 13f)
        const val NATURAL_W = 160
        const val TRACK_ALPHA = 0.16f
        const val SWEEP_LENGTH = 0.35f
        const val SWEEP_MS = 1500L
    }
}

/**
 * A progress ring: a circular track in [tint] and an arc with rounded caps from 12 o'clock clockwise to [value] (0..1,
 * clamped); when [value] is null an arc spins and breathes (indeterminate; a still quarter when motion is reduced).
 * [showValue] writes the percent in the middle. The arc grows in on first show and glides to each new value.
 */
public class ProgressRing(
    /** The fraction done (clamped to 0..1), or null while unknown. */
    public val value: Float?,
    /** Diameter in px. */
    public val size: Int,
    /** Width of the ring's band in px. */
    public val thickness: Float,
    /** The arc's color, or null for the theme's accent. */
    public val tint: Int?,
    /** Whether the percent shows inside. */
    public val showValue: Boolean,
) : Node() {
    private val fraction = value?.let { ProgressMath.clamp(it) }
    private val percentText: String? = if (showValue && fraction != null) ProgressMath.percent(fraction) else null

    override val radius: Float get() = SoulPanel.PILL

    override fun newState(): NodeState = ProgressState()

    override fun accepts(state: NodeState): Boolean = state is ProgressState

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(size, size)

    override fun dynamic(now: Long): Boolean = fraction == null && !Motion.reduced

    override fun drawSelf(d: KitDraw) {
        val c = tint ?: d.theme.accent
        val cx = x + w / 2f
        val cy = y + h / 2f
        val r = minOf(w, h) / 2f - thickness / 2f - 0.5f
        val shapes = Shapes(PixelSnap.feather(d))
        shapes.arc(cx, cy, r, thickness, 0.0, 2 * PI, d.color(c, TRACK_ALPHA))
        val f = fraction
        if (f != null) {
            val st = state as ProgressState
            st.follow(f, d.now)
            shapes.arcRound(cx, cy, r, thickness, 0.0, 2 * PI * st.fill.value(d.now), d.color(c))
        } else if (Motion.reduced) {
            shapes.arcRound(cx, cy, r, thickness, 0.0, PI / 2, d.color(c))
        } else {
            val turn = Motion.loop(SPIN_MS, d.now)
            val length = 0.12 + 0.5 * Motion.pingPong(BREATH_MS, d.now)
            shapes.arcRound(cx, cy, r, thickness, 2 * PI * turn, 2 * PI * length, d.color(c))
        }
        shapes.submit(d.g, d.scissor)
        val p = percentText ?: return
        val style = if (size >= 44) BIG else SMALL
        val tw = d.textWidth(p, style)
        d.text(p, cx - tw / 2f, cy - style.lineHeight / 2f, style, d.theme.textStrong)
    }

    override fun narration(): String {
        val f = fraction
        val what = if (f == null) "in progress" else ProgressMath.percent(f)
        return (label?.let { "$it, " } ?: "") + "progress, $what"
    }

    private companion object {
        val SMALL = TypeStyle(9f, 600, 0f, false, 11f)
        val BIG = TypeStyle(12f, 600, 0f, false, 15f)
        const val TRACK_ALPHA = 0.16f
        const val SPIN_MS = 1100L
        const val BREATH_MS = 1300L
    }
}

/**
 * A progress bar at [value] (0..1, clamped; null: indeterminate sweep) in [tint] (null: the accent), with an optional
 * [title] line above and the percent at its right when [showValue].
 */
public fun KitBuilder.progressBar(
    value: Float?,
    title: String? = null,
    tint: Int? = null,
    showValue: Boolean = title != null,
    thickness: Int = 6,
): ProgressBar = add(ProgressBar(value, tint, title, showValue, thickness))

/** A progress ring of [size] px at [value] (0..1, clamped; null: indeterminate spin) in [tint] (null: the accent). */
public fun KitBuilder.progressRing(
    value: Float?,
    size: Int = 32,
    thickness: Float = 3f,
    tint: Int? = null,
    showValue: Boolean = size >= 28 && value != null,
): ProgressRing = add(ProgressRing(value, size, thickness, tint, showValue))
