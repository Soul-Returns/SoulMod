package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.theme.TypeStyle

/** One line of a [ticker]: a bold [lead] followed by the [rest] in regular weight (only [rest] is ellipsized). */
public class TickerLine(
    /** The bold start ("Ghost Vision"); never cut, so keep it short. */
    public val lead: String,
    /** What follows it (": see the invisible ghosts…"), cut with an ellipsis to the width left. */
    public val rest: String,
)

/**
 * When each line of a ticker shows: a pure function of the clock, so every frame and every ticker agree. Lines take
 * turns of `turnMs` each, line `i` in turn `i`, `i + n`, …; within its turn a line rises in over the first tenth
 * (alpha 0→1, from [RISE] px below), holds, and rises out over the last tenth (alpha 1→0, to [RISE] px above).
 */
internal object TickerPhase {
    /** Px a line rises while it comes in and goes out. */
    const val RISE = 8f

    /** Share of a turn the rise in (and the rise out) takes: 450 ms of the default 4.5 s. */
    const val EDGE = 0.1f

    /** The line showing at [now] among [count] lines taking turns of [turnMs]. */
    fun index(now: Long, count: Int, turnMs: Long): Int = Math.floorMod(Math.floorDiv(now, turnMs), count.toLong()).toInt()

    /** The turn number at [now] (changes once per [turnMs]). */
    fun turn(now: Long, turnMs: Long): Long = Math.floorDiv(now, turnMs)

    /** How far into its turn the showing line is at [now], 0 until 1. */
    fun progress(now: Long, turnMs: Long): Float = Math.floorMod(now, turnMs).toFloat() / turnMs

    /** The showing line's opacity at turn progress [p]. */
    fun alpha(p: Float): Float = if (p < EDGE) p / EDGE else if (p < 1f - EDGE) 1f else (1f - p) / EDGE

    /** The showing line's vertical offset in px at turn progress [p] (positive: below its place). */
    fun offset(p: Float): Float = if (p < EDGE) RISE * (1f - p / EDGE) else if (p < 1f - EDGE) 0f else -RISE * (p - (1f - EDGE)) / EDGE

    /** Whether the showing line is moving at turn progress [p] (rising in or out). */
    fun moving(p: Float): Boolean = p < EDGE || p >= 1f - EDGE
}

/** A line of text that takes turns with others (the dashboard mock's `.news`); see [ticker]. */
internal class Ticker(private val lines: List<TickerLine>, private val turnMs: Long) : Node() {
    private val shown = Array(lines.size) { lines[it].rest }
    private val leadW = FloatArray(lines.size)

    /** The turn and whether the line was settled (not moving) when last drawn; a new turn or a settle draws again. */
    private var drawnTurn = Long.MIN_VALUE
    private var drawnSettled = false

    init {
        height = HEIGHT
        shrink = true
        label = lines.joinToString(". ") { it.lead + it.rest }
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(0, HEIGHT)

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = 0

    override fun layoutContent(ctx: LayoutContext) {
        for (i in lines.indices) {
            leadW[i] = ctx.textWidth(lines[i].lead, BOLD)
            shown[i] = Wrap.ellipsize(lines[i].rest, (contentW - leadW[i]).toInt().coerceAtLeast(0), TEXT, ctx)
        }
    }

    override fun dynamic(now: Long): Boolean {
        if (lines.size < 2) return false
        if (TickerPhase.turn(now, turnMs) != drawnTurn) return true
        if (Motion.reduced) return false
        return TickerPhase.moving(TickerPhase.progress(now, turnMs)) || !drawnSettled
    }

    override fun drawSelf(d: KitDraw) {
        if (lines.isEmpty()) return
        val hv = state.hover.value(d.now)
        val t = d.theme
        val rest = Lerp.color(t.textSecondary, t.textStrong, hv)
        if (lines.size == 1) {
            line(d, 0, 1f, 0f, rest)
            return
        }
        drawnTurn = TickerPhase.turn(d.now, turnMs)
        val i = TickerPhase.index(d.now, lines.size, turnMs)
        if (Motion.reduced) {
            drawnSettled = true
            line(d, i, 1f, 0f, rest)
            return
        }
        val p = TickerPhase.progress(d.now, turnMs)
        drawnSettled = !TickerPhase.moving(p)
        line(d, i, TickerPhase.alpha(p), TickerPhase.offset(p), rest)
    }

    private fun line(d: KitDraw, i: Int, a: Float, dy: Float, rest: Int) {
        if (a <= 0f) return
        val pose = d.g.pose()
        pose.pushMatrix()
        pose.translate(0f, dy)
        d.text(lines[i].lead, contentX.toFloat(), contentY + 1f, BOLD, d.color(d.theme.textStrong, a))
        d.text(shown[i], contentX + leadW[i], contentY + 1f, TEXT, d.color(rest, a))
        pose.popMatrix()
    }

    internal companion object {
        const val HEIGHT = 16
        val TEXT = TypeStyle(11f, 400, 0f, false, 14f)
        val BOLD = TypeStyle(11f, 600, 0f, false, 14f)
    }
}

/**
 * A one-line ticker 16 px tall: [lines] take turns of [turnMs] each (4.5 s by default), each rising in over the first
 * tenth of its turn and out over the last; with reduce motion they swap in place. A single line just shows, without
 * motion. Each line is a bold lead and the rest cut with an ellipsis to the width (the lead is never cut). It takes the
 * width its row gives it (use `.grow()`), down to 0. With [onClick] it brightens on hover and is clickable and focusable
 * (Enter/Space). Narrated as every line in turn, joined; set `.label(…)` for a better name. Redraws only while a line
 * moves (and once per turn with reduce motion).
 */
public fun KitBuilder.ticker(lines: List<TickerLine>, turnMs: Long = 4500, onClick: (() -> Unit)? = null): Node =
    add(Ticker(lines, turnMs.coerceAtLeast(1L)).also { it.onClick = onClick })
