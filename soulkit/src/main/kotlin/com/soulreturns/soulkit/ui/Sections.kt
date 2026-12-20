package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.theme.Tokens
import java.util.Locale
import kotlin.math.ceil

/**
 * A section header: a [caption] (small caps in the accent's label color) with an optional [action] at the right (a ghost
 * button, a link-like chip). Returns the row.
 */
public fun KitBuilder.sectionHeader(title: String, action: (KitBuilder.() -> Unit)? = null): Flex =
    row(gap = 8) {
        caption(title).grow()
        if (action != null) action()
    }.also { it.minHeight = SECTION_HEADER_MIN }

private const val SECTION_HEADER_MIN = 18

/**
 * A horizontal hairline across the available width, with an optional small-caps [text] at its left (the line continues
 * after the text). One px tall without text, a caption's line with it.
 */
public class Separator(
    /** The label, or null. */
    public val text: String?,
) : Node() {
    private val shown = text?.uppercase(Locale.ROOT)

    init {
        if (text != null) label = text
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val s = shown ?: return size(0, 1)
        return size(ceil(ctx.textWidth(s, Tokens.Type.CAPTION)).toInt(), lineHeightOf(Tokens.Type.CAPTION))
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = natural

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val line = t.borderControl
        val s = shown
        if (s == null) {
            d.panel(contentX, contentY, contentX + contentW, contentY + 1, 0f, line)
            return
        }
        val cy = contentY + contentH / 2
        d.text(s, contentX.toFloat(), contentY.toFloat(), Tokens.Type.CAPTION, t.textDim)
        val lx = contentX + ceil(d.textWidth(s, Tokens.Type.CAPTION)).toInt() + LABEL_GAP
        if (lx < contentX + contentW) d.panel(lx, cy, contentX + contentW, cy + 1, 0f, line)
    }

    private companion object {
        const val LABEL_GAP = 8
    }
}

/** A hairline separator (see [Separator]), with an optional [text] label. */
public fun KitBuilder.separator(text: String? = null): Separator = add(Separator(text))

/**
 * A collapsible section: a header row (a chevron that turns as it opens, [title], an optional trailing slot) over
 * content that opens and closes with its height animating (clipped while it moves). Click the header, or focus it and
 * press Enter/Space (Right opens, Left closes).
 *
 * Open or closed is kept in the node's retained state, so it survives rebuilds: give [open] null and [initiallyOpen]
 * for the first time it shows. With [open] set, the caller owns the value: a toggle calls [onToggle] with the new one and
 * the section animates when the next build passes it. Closing content stops taking input immediately; once fully closed
 * it is not built.
 */
public class Collapsible(
    /** The header's title. */
    public val title: String,
    private val open: Boolean?,
    private val initiallyOpen: Boolean,
    private val onToggle: ((Boolean) -> Unit)?,
    private val content: KitBuilder.() -> Unit,
) : Container(), FrameSync {
    /** Px between the header and the content. */
    public var gap: Int = 6

    /** Px between content nodes. */
    public var contentGap: Int = 8

    internal val header = CollapsibleHeader(this)
    private var body: Flex? = null

    init {
        kids.add(header)
    }

    override fun newState(): NodeState = CollapsibleState(open ?: initiallyOpen)

    override fun accepts(state: NodeState): Boolean = state is CollapsibleState

    private val cs: CollapsibleState get() = state as CollapsibleState

    /** Whether the section is open (or opening) now. */
    public val isOpen: Boolean get() = cs.open

    /** 0 closed .. 1 open, animated, at [now]. */
    public fun progress(now: Long = Motion.now()): Float = cs.progress.value(now)

    override val clips: Boolean get() = (retained as? CollapsibleState)?.let { it.progress.value() < 1f } ?: false

    override fun beforeMount(tree: KitTree) {
        // A disabled section's header takes no clicks or focus either (the tree dims the whole subtree already).
        if (!enabled) header.enabled = false
        val st = cs
        val want = open
        if (want != null && want != st.open) move(st, want)
        if (st.open || st.progress.value() > 0f) addBody(tree)
    }

    private fun addBody(tree: KitTree): Flex? {
        val nodes = tree.buildLazy(content)
        if (nodes.isEmpty()) return null
        return Flex(false, contentGap).also {
            it.inert = !isOpen
            it.kids.addAll(nodes)
            kids.add(it)
            body = it
        }
    }

    private fun move(st: CollapsibleState, to: Boolean) {
        st.open = to
        st.progress.to(if (to) 1f else 0f, Tokens.Motion.FADE, now = Motion.now())
        body?.inert = !to
    }

    private fun restoreHeaderFocus(t: KitTree) {
        val b = body ?: return
        var focused = t.focused
        while (focused != null) {
            if (focused === b) {
                t.setFocus(header, true)
                return
            }
            focused = focused.parent
        }
    }

    /** Opens or closes the section as a click on the header does. */
    public fun toggle() {
        val st = cs
        val next = !st.open
        val t = tree
        if (open != null) {
            onToggle?.invoke(next)
            return
        }
        if (!next && t != null) restoreHeaderFocus(t)
        move(st, next)
        if (next && body == null && t != null) addBody(t)?.let { t.mountLazy(it, this) }
        t?.requestLayout()
        onToggle?.invoke(next)
    }

    override fun sync(tree: KitTree, ctx: LayoutContext, now: Long) {
        val st = cs
        if (Motion.reduced && st.progress.running(now)) st.progress.snap(st.progress.target)
        val p = st.progress.value(now)
        if (p != st.laidOut) tree.requestLayout()
        val b = body
        if (p <= 0f && !st.open && b != null) {
            body = null
            kids.removeAt(1)
            tree.unmountLazy(b)
            tree.requestLayout()
        }
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val st = cs
        measureChild(header, maxW, UNBOUNDED, ctx)
        val p = st.progress.value()
        st.laidOut = p
        val b = body ?: return size(measuredW(header), measuredH(header))
        b.gap = contentGap
        measureChild(b, maxW, UNBOUNDED, ctx)
        return size(maxOf(measuredW(header), measuredW(b)), measuredH(header) + Math.round((gap + measuredH(b)) * p))
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int {
        var m = 0
        for (k in kids) m = maxOf(m, k.minContent)
        return m
    }

    override fun layoutContent(ctx: LayoutContext) {
        if (measuredW(header) != contentW) measureChild(header, contentW, UNBOUNDED, ctx)
        placeChild(header, contentX, contentY, contentW, measuredH(header), ctx)
        val b = body ?: return
        if (measuredW(b) != contentW) measureChild(b, contentW, UNBOUNDED, ctx)
        placeChild(b, contentX, contentY + measuredH(header) + gap, contentW, measuredH(b), ctx)
    }

    override fun drawChildren(d: KitDraw) {
        d.drawNode(header)
        val b = body ?: return
        val st = cs
        val p = st.progress.value(d.now)
        if (p <= 0f) return
        if (p >= 1f) {
            d.drawNode(b)
            return
        }
        val top = header.y + header.h
        val outer = d.scissor
        d.scissor = st.clip.clip(d, x, top, w, (y + h - top).coerceAtLeast(0), outer) ?: return
        d.drawNode(b)
        d.scissor = outer
    }
}

/** What a [Collapsible] keeps: whether it is open, the animated opening and the height it was laid out at. */
internal class CollapsibleState(open: Boolean) : NodeState() {
    /** Whether it is open (or opening). */
    public var open: Boolean = open
        internal set

    /** 0 closed .. 1 open. */
    public val progress: Tween = Tween(if (open) 1f else 0f)

    internal var laidOut = -1f
    internal val clip = ClipCache()

    override fun running(now: Long): Boolean = super.running(now) || progress.running(now)
}

/** The header of a [Collapsible]: a list row with a turning chevron. */
internal class CollapsibleHeader(private val owner: Collapsible) : ListRow(owner.title, null, null, false, RowVariant.LIST) {
    init {
        kids.add(Chevron(owner))
        kids.add(text)
        onClick = { owner.toggle() }
    }

    override fun key(key: Int, modifiers: Int): Boolean {
        if (key == Keys.RIGHT || key == Keys.LEFT) {
            if (owner.isOpen != (key == Keys.RIGHT)) owner.toggle()
            return true
        }
        return super.key(key, modifiers)
    }

    override fun narration(): String = owner.title + if (owner.isOpen) ", expanded" else ", collapsed"
}

/** The chevron of a [Collapsible] header: points right when closed, down when open, turning with the progress. */
internal class Chevron(private val owner: Collapsible) : Node() {
    private val ic = KitIcons["right"]
    private var drawn = Float.NaN

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(SIZE, SIZE)

    override fun dynamic(now: Long): Boolean = owner.progress(now) != drawn

    override fun drawSelf(d: KitDraw) {
        val p = owner.progress(d.now)
        drawn = p
        val cx = x + w / 2f
        val cy = y + h / 2f
        val pose = d.g.pose()
        pose.pushMatrix()
        pose.translate(cx, cy)
        pose.rotate(Math.toRadians(90.0 * p).toFloat())
        pose.translate(-cx, -cy)
        d.icon(ic, cx - SIZE / 2f, cy - SIZE / 2f, SIZE.toFloat(), d.theme.textDim)
        pose.popMatrix()
    }

    private companion object {
        const val SIZE = 12
    }
}

/**
 * A collapsible section (see [Collapsible]): [title] over [content]. [open] null keeps open/closed in the section itself
 * (starting at [initiallyOpen]); a value makes the caller own it through [onToggle]. [trailing] adds nodes at the right
 * of the header.
 */
public fun KitBuilder.collapsible(
    title: String,
    open: Boolean? = null,
    initiallyOpen: Boolean = true,
    onToggle: ((Boolean) -> Unit)? = null,
    trailing: (KitBuilder.() -> Unit)? = null,
    content: KitBuilder.() -> Unit,
): Collapsible {
    val c = Collapsible(title, open, initiallyOpen, onToggle, content)
    if (trailing != null) KitBuilder(c.header.kids).trailing()
    return add(c)
}
