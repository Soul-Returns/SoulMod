package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.ceil

/** One line of a [ticker]: a bold [lead] followed by the [rest] in regular weight (only [rest] is ellipsized). */
public class TickerLine(
    /** The bold start ("Ghost Vision"); never cut, so keep it short. */
    public val lead: String,
    /** What follows it (": see the invisible ghosts…"), cut with an ellipsis to the width left. */
    public val rest: String,
)

/**
 * The phase of a ticker relative to the start of playback. Within its turn a line rises in over the first tenth,
 * holds, and rises out over the last tenth.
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

internal class TickerPlayback : NodeState() {
    var index = 0
        private set
    var paused = false
        private set

    private var running = false
    private var start = 0L
    private var firstIndex = 0
    private var interval = 0L
    private var entryCount = 0

    fun update(now: Long, count: Int, turnMs: Long?, held: Boolean) {
        index = index.coerceAtMost((count - 1).coerceAtLeast(0))
        if (held || paused || turnMs == null || count < 2) {
            running = false
            return
        }
        if (!running || interval != turnMs || entryCount != count) {
            running = true
            start = now
            firstIndex = index
            interval = turnMs
            entryCount = count
        }
        val elapsed = now - start
        if (elapsed >= turnMs) {
            index = ((firstIndex.toLong() + TickerPhase.index(elapsed, count, turnMs)) % count).toInt()
        }
    }

    fun move(by: Int, count: Int) {
        index = Math.floorMod(minOf(index, count - 1) + by, count)
        running = false
    }

    fun togglePause() {
        paused = !paused
        running = false
    }

    fun progress(now: Long): Float {
        if (!running) return 0.5f
        val elapsed = now - start
        val p = TickerPhase.progress(elapsed, interval)
        // The current line is already visible at first paint and after resuming.
        return if (TickerPhase.turn(elapsed, interval) == 0L) maxOf(TickerPhase.EDGE, p) else p
    }
}

/** A line of text that takes turns with others (the dashboard mock's `.news`); see [ticker]. */
internal class Ticker(private val lines: List<TickerLine>, private val turnMs: Long) : Node() {
    private val shown = Array(lines.size) { lines[it].rest }
    private val leadW = FloatArray(lines.size)

    private var drawnIndex = -1
    private var drawnMoving = false

    init {
        height = HEIGHT
        shrink = true
        label = lines.joinToString(". ") { it.lead + it.rest }
    }

    override val hoverable: Boolean get() = lines.size > 1 || super.hoverable

    override fun newState(): NodeState = TickerPlayback()

    override fun accepts(state: NodeState): Boolean = state is TickerPlayback

    private fun playback(now: Long): TickerPlayback = (state as TickerPlayback).also {
        it.update(now, lines.size, turnMs, Motion.reduced || it.hovered || it.focused)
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
        val playback = playback(now)
        return playback.index != drawnIndex || drawnMoving || TickerPhase.moving(playback.progress(now))
    }

    override fun drawSelf(d: KitDraw) {
        if (lines.isEmpty()) return
        val hv = if (onClick != null) state.hover.value(d.now) else 0f
        val rest = Lerp.color(d.theme.textSecondary, d.theme.textStrong, hv)
        val playback = playback(d.now)
        val p = playback.progress(d.now)
        drawnIndex = playback.index
        drawnMoving = TickerPhase.moving(p)
        line(d, drawnIndex, TickerPhase.alpha(p), TickerPhase.offset(p), rest)
    }

    private fun line(d: KitDraw, i: Int, a: Float, dy: Float, rest: Int) {
        if (a <= 0f) return
        val pose = d.g.pose()
        if (dy != 0f) {
            pose.pushMatrix()
            pose.translate(0f, dy)
        }
        d.text(lines[i].lead, contentX.toFloat(), contentY + 1f, BOLD, d.color(d.theme.textStrong, a))
        d.text(shown[i], contentX + leadW[i], contentY + 1f, TEXT, d.color(rest, a))
        if (dy != 0f) pose.popMatrix()
    }

    internal companion object {
        const val HEIGHT = 16
        val TEXT = TypeStyle(11f, 400, 0f, false, 14f)
        val BOLD = TypeStyle(11f, 600, 0f, false, 14f)
    }
}

/**
 * A one-line news ticker 16 px tall. [lines] rotate every [turnMs] ms, pausing while hovered or focused and while
 * reduced motion is enabled. A single line is always still. Each line has a bold lead and ellipsizes only the rest.
 * Use `.grow()` in a row. [onClick] makes the whole ticker one action (Enter or Space); use `.label(…)` to name it.
 * Use [tipTicker] when the reader should be able to browse individual entries instead.
 */
public fun KitBuilder.ticker(lines: List<TickerLine>, turnMs: Long = 4500, onClick: (() -> Unit)? = null): Node =
    add(Ticker(lines, turnMs.coerceAtLeast(1L)).also { it.onClick = onClick })

/**
 * A wrapping tip with Previous/Next buttons. Navigation wraps and changes the tip instantly; the buttons narrate
 * the current tip and its position. With [autoAdvanceMs] the tips also rotate and expose a pause button. Rotation
 * stops on hover, focus or with reduced motion. A single tip has no controls; an empty list shows nothing.
 */
public fun KitBuilder.tipTicker(tips: List<String>, autoAdvanceMs: Long? = null): Node =
    add(TipTicker(tips, autoAdvanceMs?.coerceAtLeast(1L)))

internal class TipTicker(private val tips: List<String>, private val interval: Long?) : Flex(true, gap = 8) {
    private val playback: TickerPlayback get() = state as TickerPlayback
    private val index: Int get() = minOf(playback.index, tips.lastIndex)
    val paused: Boolean get() = playback.paused

    private val message = if (tips.isEmpty()) null else TipMessage(tips) { index }
    private val position = if (tips.size < 2) null else TipPosition(tips.size) { index }

    init {
        if (message != null) with(KitBuilder(kids)) {
            caption("Tip")
            add(message)
            if (position != null) {
                add(position)
                row(gap = 4) {
                    add(TipControl(this@TipTicker, TipAction.PREVIOUS))
                    add(TipControl(this@TipTicker, TipAction.NEXT))
                    if (interval != null) add(TipControl(this@TipTicker, TipAction.PAUSE))
                }
            }
        }
    }

    override val hoverable: Boolean get() = tips.isNotEmpty()

    override fun newState(): NodeState = TickerPlayback()

    override fun accepts(state: NodeState): Boolean = state is TickerPlayback

    override fun narration(): String? {
        if (tips.isEmpty()) return null
        val i = index
        val title = label ?: "Tip"
        return if (tips.size == 1) "$title: ${tips[i]}" else "$title ${i + 1} of ${tips.size}: ${tips[i]}"
    }

    override fun drawChildren(d: KitDraw) {
        if (interval != null && position != null) syncPlayback(d.now, Motion.reduced)
        super.drawChildren(d)
    }

    internal fun syncPlayback(now: Long, reduced: Boolean) {
        if (interval == null || tips.size < 2) return
        val previous = index
        playback.update(now, tips.size, interval, reduced || state.hovered || hasFocusInside())
        if (index != previous) refreshSelection()
    }

    fun move(by: Int) {
        playback.move(by, tips.size)
        refreshSelection()
    }

    fun togglePause() {
        playback.togglePause()
    }

    private fun refreshSelection() {
        message?.let { it.drawVersion++ }
        position?.let { it.drawVersion++ }
    }

    private fun hasFocusInside(): Boolean {
        var focused = tree?.focused
        while (focused != null) {
            if (focused === this) return true
            focused = focused.parent
        }
        return false
    }
}

private enum class TipAction(val title: String) {
    PREVIOUS("Previous tip"),
    NEXT("Next tip"),
    PAUSE("Pause tips"),
}

private class TipControl(private val owner: TipTicker, private val action: TipAction) : Node() {
    private val icon = icon(when (action) {
        TipAction.PREVIOUS -> "left"
        TipAction.NEXT -> "right"
        TipAction.PAUSE -> "play"
    })

    init {
        tooltip = if (action == TipAction.PAUSE) "Pause or resume tips" else action.title
        onClick = {
            when (action) {
                TipAction.PREVIOUS -> owner.move(-1)
                TipAction.NEXT -> owner.move(1)
                TipAction.PAUSE -> {
                    owner.togglePause()
                    drawVersion++
                }
            }
        }
    }

    private fun actionLabel(): String = if (action == TipAction.PAUSE && owner.paused) "Resume tips" else action.title

    override fun narration(): String = "${named(actionLabel(), "button")}. ${owner.narration()}"

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(28, 28)

    override fun drawScale(now: Long): Float = 1f - 0.03f * state.press.value(now)

    override fun drawSelf(d: KitDraw) {
        val theme = d.theme
        val hover = state.hover.value(d.now)
        d.panel(x, y, x + w, y + h, radius, d.color(theme.surfaceIconNeutralHover, hover))
        val color = Lerp.color(theme.textSecondary, theme.textStrong, hover)
        if (action == TipAction.PAUSE && !owner.paused) {
            val cx = x + w / 2
            val cy = y + h / 2
            d.panel(cx - 4, cy - 5, cx - 1, cy + 5, 1f, color)
            d.panel(cx + 1, cy - 5, cx + 4, cy + 5, 1f, color)
        } else {
            d.icon(icon, x + (w - 14) / 2f, y + (h - 14) / 2f, 14f, color)
        }
    }
}

private class TipMessage(private val tips: List<String>, private val index: () -> Int) : Node() {
    private val lineHeight = lineHeightOf(Tokens.Type.DETAIL)
    private var wraps: Array<List<String>> = emptyArray()
    private var wrapWidth = -1
    private var wrapHeight = 0
    private var fontPass = -1
    private var naturalWidth = 0

    init {
        grow = 1f
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val pass = tree?.measurePass ?: 0
        if (pass != fontPass) {
            fontPass = pass
            wrapWidth = -1
            naturalWidth = tips.maxOf { ceil(ctx.textWidth(it, Tokens.Type.DETAIL)).toInt() }
        }
        val width = minOf(maxW, naturalWidth)
        prepare(width, ctx)
        return size(width, wrapHeight)
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = 0

    override fun layoutContent(ctx: LayoutContext) = prepare(minOf(contentW, naturalWidth), ctx)

    private fun prepare(width: Int, ctx: LayoutContext) {
        if (width == wrapWidth) return
        wrapWidth = width
        if (width < ctx.textWidth("…", Tokens.Type.DETAIL)) {
            wraps = emptyArray()
            wrapHeight = lineHeight
            return
        }
        // Keep the text column and its buttons still as tips of different lengths are paged.
        wraps = Array(tips.size) { Wrap.lines(tips[it], width, Tokens.Type.DETAIL, ctx) }
        wrapHeight = wraps.maxOf { it.size } * lineHeight
    }

    override fun drawSelf(d: KitDraw) {
        if (wraps.isEmpty()) return
        val lines = wraps[index()]
        val top = contentY + (contentH - lines.size * lineHeight) / 2f
        for (i in lines.indices) d.text(lines[i], contentX.toFloat(), top + i * lineHeight, Tokens.Type.DETAIL, d.theme.textSecondary)
    }
}

private class TipPosition(total: Int, private val index: () -> Int) : Node() {
    private val suffix = "/$total"
    private val lineHeight = lineHeightOf(Tokens.Type.DETAIL)

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val style = Tokens.Type.DETAIL
        val digitWidth = DIGITS.maxOf { ctx.textWidth(it, style) }
        return size(ceil(digitWidth * (suffix.length - 1) + ctx.textWidth(suffix, style)).toInt(), lineHeight)
    }

    override fun drawSelf(d: KitDraw) {
        val count = "${index() + 1}$suffix"
        val style = Tokens.Type.DETAIL
        d.text(count, contentX + contentW - d.textWidth(count, style), contentY.toFloat(), style, d.theme.textSecondary)
    }

    private companion object {
        val DIGITS = Array(10) { it.toString() }
    }
}
