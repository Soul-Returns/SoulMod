package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import kotlin.math.roundToInt

/**
 * Two data panes with a vertical separator named [label]. The left pane previews a drag live; store [onResize]'s
 * width and pass it back as [firstWidth]. Left/Right move 16 px, Home/End reach the limits and Esc cancels a drag.
 * The right pane keeps its minimum content width. For navigation use [split] instead.
 */
public fun KitBuilder.dataSplit(
    label: String,
    firstWidth: Int,
    minFirst: Int = 140,
    maxFirst: Int = 320,
    onResize: (Int) -> Unit,
    first: KitBuilder.() -> Unit,
    second: KitBuilder.() -> Unit,
): Container {
    require(label.isNotBlank()) { "A separator needs a label" }
    require(minFirst >= 0 && maxFirst >= minFirst) { "Invalid pane width range" }
    val panes = DataSplit(firstWidth, minFirst, maxFirst, onResize)
    return add(panes) {
        add(panes.first, first)
        add(panes.handle).label(label)
        add(panes.second, second)
    }
}

private class DataSplit(
    val firstWidth: Int,
    val minFirst: Int,
    private val maxFirst: Int,
    val onResize: (Int) -> Unit,
) : Container() {
    val first = Flex(false)
    val second = Flex(false)
    val handle = DataSeparator(this)
    var limit = maxFirst
        private set
    private var measuredFor = -1

    fun clamp(width: Int): Int = width.coerceIn(minOf(minFirst, limit), limit)

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        measuredFor = maxW
        val space = (maxW - SEPARATOR_WIDTH).coerceAtLeast(0)
        limit = minOf(space, maxFirst)
        val proposed = handle.shown
        measureChild(second, space - proposed, maxH, ctx)
        limit = minOf(limit, (space - second.minContent).coerceAtLeast(0))
        val width = handle.shown
        if (width != proposed) measureChild(second, space - width, maxH, ctx)
        measureChild(first, width, maxH, ctx)
        measureChild(handle, SEPARATOR_WIDTH, maxH, ctx)
        return size(width + SEPARATOR_WIDTH + measuredW(second), maxOf(measuredH(first), measuredH(second)))
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int =
        maxOf(minFirst, first.minContent) + SEPARATOR_WIDTH + second.minContent

    override fun layoutContent(ctx: LayoutContext) {
        if (measuredFor != contentW) measureContent(contentW, contentH, ctx)
        val width = handle.shown
        if (width != first.w || handle.tooltip == null) handle.tooltip = "${handle.label} · $width px"
        val divider = minOf(contentW, SEPARATOR_WIDTH)
        placeChild(first, contentX, contentY, width, contentH, ctx)
        placeChild(handle, contentX + width, contentY, divider, contentH, ctx)
        placeChild(second, contentX + width + divider, contentY, contentW - width - divider, contentH, ctx)
    }
}

private const val SEPARATOR_WIDTH = 18

private class ResizeState : NodeState() {
    var grab = 0f
    var live = -1
}

private class DataSeparator(private val panes: DataSplit) : Node(), FrameSync {
    override fun newState(): NodeState = ResizeState()
    override fun accepts(state: NodeState): Boolean = state is ResizeState
    private val resize get() = state as ResizeState
    private val dragging get() = resize.live >= 0
    val shown get() = panes.clamp(if (dragging) resize.live else panes.firstWidth)

    override val hoverable: Boolean get() = true
    override val focusable: Boolean get() = enabled && panes.enabled
    override val pressable: Boolean get() = focusable
    override val capturesKeys: Boolean get() = dragging
    override val radius: Float get() = Tokens.Radius.ROW

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        resize.grab = px - x
        resize.live = panes.first.w
        drawVersion++
        return true
    }

    override fun pointerDrag(px: Float, py: Float) {
        if (!dragging) return
        val next = panes.clamp((px - resize.grab - panes.contentX).roundToInt())
        if (next == resize.live) return
        resize.live = next
        tree?.requestLayout()
    }

    private fun cancel() {
        if (!dragging) return
        resize.live = -1
        drawVersion++
        if (panes.first.w != shown) tree?.requestLayout()
    }

    override fun sync(tree: KitTree, ctx: LayoutContext, now: Long) {
        if (dragging && (tree.focused !== this || !focusable)) cancel()
    }

    override fun pointerUp(px: Float, py: Float) {
        if (!dragging) return
        pointerDrag(px, py)
        val next = shown
        cancel()
        if (state.focused && focusable && next != shown) panes.onResize(next)
    }

    override fun key(key: Int, modifiers: Int): Boolean {
        if (key == Keys.ESCAPE && dragging) {
            cancel()
            return true
        }
        val next = when (key) {
            Keys.LEFT -> panes.clamp(shown - STEP)
            Keys.RIGHT -> panes.clamp(shown + STEP)
            Keys.HOME -> panes.clamp(panes.minFirst)
            Keys.END -> panes.limit
            else -> return false
        }
        cancel()
        tree?.let { if (!it.focusVisible) it.setFocus(this, true) }
        if (next != shown) panes.onResize(next)
        return true
    }

    override fun narration(): String = named(label, "vertical separator, $shown px, ${panes.clamp(panes.minFirst)} to ${panes.limit} px")

    override fun drawSelf(d: KitDraw) {
        val cx = x + w / 2
        val top = y + (h - GRIP).coerceAtLeast(0) / 2
        val amount = if (dragging) 1f else maxOf(state.hover.value(d.now), state.focus.value(d.now))
        d.panel(cx, y, cx + 1, y + h, 0f, d.theme.borderWindow)
        d.panel(cx - 1, top, cx + 2, top + minOf(h, GRIP), SoulPanel.PILL, Lerp.color(d.theme.textDim, d.theme.accentLight, amount))
    }

    private companion object {
        const val GRIP = 24
        const val STEP = 16
    }
}
