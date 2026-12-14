package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens

/**
 * A rail and a content pane side by side (an app shell, the gallery): the rail on the left holds an optional filter
 * slot on top and the rail's items in a scroll below (groups with [railGroup] captions, entries with [railItem]); the
 * content pane takes the rest. Between them a handle: a hairline that, when the rail is resizable, lights up on hover
 * and drags the rail's width between [minRail] and [maxRail] (Left/Right move it by 16 px when focused).
 *
 * The width flows in ([railWidth]) and changes flow out: a drag shows the new width live and reports it to `onResize`
 * when released; store it and pass it back.
 */
public class Split internal constructor(
    private val railWidth: Int,
    private val onResize: ((Int) -> Unit)?,
    /** Narrowest rail in px. */
    public val minRail: Int,
    /** Widest rail in px. */
    public val maxRail: Int,
) : Flex(true, 0, Align.STRETCH) {
    internal val rail = Flex(false, 0, Align.STRETCH)
    internal val handle = SplitHandle(this)

    /** Whether the rail can be resized. */
    public val resizable: Boolean get() = onResize != null

    override fun newState(): NodeState = SplitState()

    override fun accepts(state: NodeState): Boolean = state is SplitState

    internal val split: SplitState get() = state as SplitState

    /** The rail width shown now (live while dragging). */
    public val shownRail: Int get() = clampRail(if (split.live >= 0) split.live else railWidth)

    internal fun clampRail(w: Int): Int = w.coerceIn(minRail, maxOf(minRail, maxRail))

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        rail.width = shownRail
        return super.measureContent(maxW, maxH, ctx)
    }

    override fun layoutContent(ctx: LayoutContext) {
        rail.width = shownRail
        super.layoutContent(ctx)
    }

    internal fun dragTo(w: Int) {
        split.live = clampRail(w)
        tree?.requestLayout()
    }

    internal fun release() {
        val w = split.live
        split.live = -1
        tree?.requestLayout()
        if (w >= 0) onResize?.invoke(w)
    }

    internal fun nudge(by: Int) {
        onResize?.invoke(clampRail(shownRail + by))
    }
}

/** What a [Split] keeps: the rail width while it is being dragged (-1 otherwise). */
internal class SplitState : NodeState() {
    /** The live width during a drag, or -1. */
    public var live: Int = -1
        internal set

    internal var dragging = false
}

/** The handle between a [Split]'s rail and content: a hairline, a grip and a drag when resizable. */
internal class SplitHandle(private val split: Split) : Node() {
    private var grab = 0f

    init {
        width = WIDTH
        label = "Resize rail"
    }

    override val hoverable: Boolean get() = split.resizable

    override val focusable: Boolean get() = split.resizable && enabled

    override val pressable: Boolean get() = split.resizable && enabled

    override val radius: Float get() = 3f

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        grab = px - (split.rail.x + split.rail.w)
        split.split.dragging = true
        return true
    }

    override fun pointerDrag(px: Float, py: Float) {
        split.dragTo((px - grab - split.rail.x).toInt())
    }

    override fun pointerUp(px: Float, py: Float) {
        split.split.dragging = false
        split.release()
    }

    override fun key(key: Int, modifiers: Int): Boolean {
        if (key == Keys.LEFT) split.nudge(-STEP) else if (key == Keys.RIGHT) split.nudge(STEP) else return false
        return true
    }

    override fun narration(): String = "Resize rail, ${split.shownRail} px"

    override fun dynamic(now: Long): Boolean = split.split.dragging

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val h = if (split.resizable) maxOf(state.hover.value(d.now), state.press.value(d.now), if (split.split.dragging) 1f else 0f) else 0f
        val cx = x + w / 2
        d.panel(cx, y, cx + 1, y + this.h, 0f, Lerp.color(t.borderWindow, d.color(t.accent, 0.7f), h))
        if (h > 0.01f) {
            val cy = y + this.h / 2
            d.panel(cx - 1, cy - GRIP / 2, cx + 2, cy + GRIP / 2, SoulPanel.PILL, d.color(t.accent, h))
        }
    }

    private companion object {
        const val WIDTH = 18
        const val GRIP = 24
        const val STEP = 16
    }
}

/**
 * A split (see [Split]): [rail] (use [railGroup] and [railItem]) at [railWidth] px with an optional [filter] slot over
 * it, and [content] in the rest. [onResize] makes the rail resizable between [minRail] and [maxRail].
 */
public fun KitBuilder.split(
    railWidth: Int = 184,
    onResize: ((Int) -> Unit)? = null,
    minRail: Int = 140,
    maxRail: Int = 320,
    filter: (KitBuilder.() -> Unit)? = null,
    rail: KitBuilder.() -> Unit,
    content: KitBuilder.() -> Unit,
): Split {
    val s = Split(railWidth, onResize, minRail, maxRail)
    val r = s.rail
    r.gap = 8
    KitBuilder(r.kids).apply {
        if (filter != null) column { filter() }.pad(RAIL_INSET, 0, 8, 0)
        scroll {
            column(gap = 2) { rail() }.pad(RAIL_INSET, 0, 8, 0)
        }.key("rail").grow()
    }
    s.kids.add(r)
    s.kids.add(s.handle)
    KitBuilder(s.kids).column { content() }.grow()
    return add(s)
}

/** Room left of rail entries for the selection marker ([RowVariant.NAV] draws it 10 px outside the entry). */
private const val RAIL_INSET = 10

/** A caption heading a group of rail entries; [first] drops the space above it. */
public fun KitBuilder.railGroup(title: String, first: Boolean = false): TextNode =
    text(title, Tokens.Type.CAPTION, color = RAIL_CAPTION).pad(8, if (first) 0 else 10, 0, 3)

private const val RAIL_CAPTION = 0xFF666A73.toInt()

/**
 * A window's own rail (the Settings and setup screens' left column): [content] in a column [width] px wide over the
 * rail's slice of the enclosing [SurfaceBox] window, a lighter [fill] cut to the window's rounded corners and a
 * hairline [edge] at its right. Place it first in the window's row. [content] is the rail's own scope; pad it there.
 */
public fun KitBuilder.windowRail(width: Int, fill: Int = RAIL_FILL, edge: Int = RAIL_EDGE, content: KitBuilder.() -> Unit): Stack =
    stack {
        add(WindowRailBackground(fill, edge))
        content()
    }.fixedWidth(width)

private const val RAIL_FILL = 0x09FFFFFF
private const val RAIL_EDGE = 0x0FFFFFFF

/** A [windowRail]'s background: its slice of the enclosing window, and the hairline at its right edge. */
internal class WindowRailBackground(private val fill: Int, private val edge: Int) : Node() {
    override fun drawSelf(d: KitDraw) {
        var p = parent
        while (p != null && p !is SurfaceBox) p = p.parent
        val win = p ?: return
        SoulPanel.slice(d.g, win.x, win.y, win.x + win.w, win.y + win.h, Tokens.Radius.WINDOW, x, y, x + w, y + h, d.color(fill), d.scissor)
        d.panel(x + w - 1, y, x + w, y + h, 0f, edge)
    }
}

/**
 * A window: the glass surface with a header (an optional [icon], [title], [actions] at the right and a close button
 * when [onClose] is given), [content] in between that scrolls when [scrolls] (the default), and an optional [footer]
 * row at the bottom. Size it with [sized] (or let a parent stretch it).
 */
public fun KitBuilder.window(
    title: String? = null,
    icon: KitIcon? = null,
    actions: (KitBuilder.() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    footer: (KitBuilder.() -> Unit)? = null,
    scrolls: Boolean = true,
    content: KitBuilder.() -> Unit,
): SurfaceBox = surface(SurfaceStyle.WINDOW, gap = 12) {
    if (title != null || icon != null || actions != null || onClose != null) {
        row(gap = 10) {
            if (icon != null) icon(icon, 18, Tokens.Text.SECONDARY)
            if (title != null) text(title, Tokens.Type.TITLE)
            spacer()
            if (actions != null) actions()
            if (onClose != null) iconButton(KitIcons["close"], "Close", spin = true, onClick = onClose)
        }.fixedHeight(34)
    }
    if (scrolls) {
        scroll { column(gap = 12) { content() }.pad(0, 0, 14, 0) }.key("body").grow()
    } else {
        column(gap = 12) { content() }.grow()
    }
    if (footer != null) {
        row(gap = 12) { footer() }.fixedHeight(28)
    }
}.pad(22, 18, 22, 14)
