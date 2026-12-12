package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import net.minecraft.client.gui.navigation.ScreenRectangle
import org.joml.Matrix3x2f
import java.util.Locale
import kotlin.math.ceil

/**
 * One entry of a menu ([MenuList]): a [label] with an optional [icon], a [shortcut] hint at the right, a [checked] mark
 * (a dropdown's current value), drawn in the danger color when [danger]; a disabled item shows dimmed and cannot be
 * picked. [separator] makes a divider line instead.
 */
public class MenuItem(
    /** The text. */
    public val label: String,
    /** An icon before the text, or null. */
    public val icon: KitIcon? = null,
    /** A shortcut hint at the right (`"Ctrl C"`), or null. */
    public val shortcut: String? = null,
    /** Drawn in the theme's danger color (delete, leave). */
    public val danger: Boolean = false,
    /** Whether it can be picked. */
    public val enabled: Boolean = true,
    /** Whether it carries a check mark (the selected value of a dropdown). */
    public val checked: Boolean = false,
    /** What picking it does (a menu closes first, then runs it). */
    public val action: (() -> Unit)? = null,
) {
    /** Whether this entry is a divider line. */
    public var isSeparator: Boolean = false
        private set

    /** Whether the keyboard and pointer can land on it. */
    public val selectable: Boolean get() = !isSeparator && enabled

    /** Divider entries. */
    public companion object {
        /** A divider line between groups of items. */
        public fun separator(): MenuItem = MenuItem("").also { it.isSeparator = true }
    }
}

/** Collects menu entries: `item("Copy", icon("copy"), "Ctrl C") { … }`, `separator()`. */
@KitDsl
public class MenuBuilder internal constructor() {
    internal val items = ArrayList<MenuItem>()

    /** An item; [action] runs when it is picked (after the menu closed). */
    public fun item(
        label: String,
        icon: KitIcon? = null,
        shortcut: String? = null,
        danger: Boolean = false,
        enabled: Boolean = true,
        checked: Boolean = false,
        action: () -> Unit,
    ) {
        items.add(MenuItem(label, icon, shortcut, danger, enabled, checked, action))
    }

    /** A divider line. */
    public fun separator() {
        items.add(MenuItem.separator())
    }
}

/** The entries [block] declares. */
public fun menuItems(block: MenuBuilder.() -> Unit): List<MenuItem> = MenuBuilder().apply(block).items

/**
 * Type-ahead in a list (menus, dropdowns): typed letters within [timeoutMs] of each other build a prefix, and the list
 * jumps to the next selectable item whose label starts with it. One letter typed again cycles through the items
 * starting with it; a longer prefix stays on the current item while it still matches.
 */
public class TypeAhead(
    /** Ms after which the typed prefix starts over. */
    public val timeoutMs: Long = 700,
) {
    private val buffer = StringBuilder()
    private var last = Long.MIN_VALUE / 2

    /** The prefix typed so far (lower case). */
    public val prefix: String get() = buffer.toString()

    /**
     * Adds [codepoint] typed at [now] and returns the index of the item to move to among [count] items (labels from
     * [label], [selectable] says which may be landed on), searching from [current]; -1 when nothing matches. A space
     * that would start a prefix is ignored (it picks the item).
     */
    public fun type(codepoint: Int, now: Long, count: Int, current: Int, label: (Int) -> String, selectable: (Int) -> Boolean): Int {
        if (now - last > timeoutMs) buffer.setLength(0)
        if (codepoint == ' '.code && buffer.isEmpty()) return -1
        last = now
        buffer.appendCodePoint(Character.toLowerCase(codepoint))
        val s = buffer.toString()
        var repeated = s.length > 1
        for (c in s) if (c != s[0]) repeated = false
        val p = if (repeated) s.substring(0, 1) else s
        val start = if (p.length == 1) current + 1 else maxOf(current, 0)
        for (k in 0 until count) {
            val i = Math.floorMod(start + k, count)
            if (selectable(i) && label(i).lowercase(Locale.ROOT).startsWith(p)) return i
        }
        return -1
    }

    /** Forgets the prefix. */
    public fun reset() {
        buffer.setLength(0)
    }
}

/** Keyboard steps through a list where only some items can be landed on. */
internal object MenuNav {
    /** The next selectable index from [from] in [dir] (±1), wrapping; [from] when none (or -1 with none at all). */
    fun step(count: Int, from: Int, dir: Int, selectable: (Int) -> Boolean): Int {
        if (count == 0) return -1
        var i = from
        for (k in 0 until count) {
            i = if (i < 0) (if (dir > 0) 0 else count - 1) else Math.floorMod(i + dir, count)
            if (selectable(i)) return i
        }
        return from
    }

    /** The first selectable index, or -1. */
    fun first(count: Int, selectable: (Int) -> Boolean): Int {
        for (i in 0 until count) if (selectable(i)) return i
        return -1
    }

    /** The last selectable index, or -1. */
    fun last(count: Int, selectable: (Int) -> Boolean): Int {
        for (i in count - 1 downTo 0) if (selectable(i)) return i
        return -1
    }

    /** [n] selectable steps from [from] in [dir] without wrapping (Page Up/Down), stopping at the last one found. */
    fun page(count: Int, from: Int, dir: Int, n: Int, selectable: (Int) -> Boolean): Int {
        var best = from
        var i = from
        var moved = 0
        while (moved < n) {
            i += dir
            if (i < 0 || i >= count) break
            if (selectable(i)) {
                best = i
                moved++
            }
        }
        return if (best < 0) first(count, selectable) else best
    }
}

/**
 * A menu's list (the mock's palette rows `.pr`): items on an opaque popup surface, a highlight that glides to the active
 * item (pointer or keyboard), icons, shortcut hints, check marks, separators, danger items. Up/Down (wrapping),
 * Home/End, Page Up/Down, type-ahead, Enter or Space pick, Tab dismisses; taller than its room it scrolls (wheel, the
 * active item kept in view). Used by dropdowns, context menus and [menuPanel].
 */
public class MenuList(
    /** The entries. */
    public val items: List<MenuItem>,
    /** The item first active (highlighted), or -1 for none until the pointer or a key moves. */
    private val initialActive: Int = -1,
    /** Called with the index of the picked item. */
    private val onPick: (Int) -> Unit,
) : Node() {
    /** Called on Tab (the host closes the menu). */
    public var onDismiss: (() -> Unit)? = null

    private var rowY = IntArray(0)
    private var shown: Array<String> = emptyArray()
    private var contentHeight = 0
    private var hasIcons = false
    private var hasChecks = false

    init {
        for (it in items) {
            if (it.icon != null) hasIcons = true
            if (it.checked) hasChecks = true
        }
        label = "Menu"
    }

    private val st: MenuState get() = state as MenuState

    override fun newState(): NodeState = MenuState()

    override fun accepts(state: NodeState): Boolean = state is MenuState

    override val radius: Float get() = RADIUS

    override val hoverable: Boolean get() = true

    override val focusable: Boolean get() = enabled

    override val pressable: Boolean get() = enabled

    override val drawsFocusRing: Boolean get() = false

    /** A menu takes every key first: Tab dismisses it instead of moving focus; keys it passes on (Esc) go on as usual. */
    override val capturesKeys: Boolean get() = true

    /** The active (highlighted) item, or -1. */
    public val active: Int get() = (retained as? MenuState)?.active ?: -1

    private fun rowH(i: Int): Int = if (items[i].isSeparator) SEP_H else ROW_H

    private fun fixedWidth(item: MenuItem, ctx: LayoutContext): Int {
        var w = PAD_X * 2
        if (hasIcons) w += ICON + GAP
        if (item.shortcut != null) w += HINT_GAP + ceil(ctx.textWidth(item.shortcut, HINT)).toInt()
        if (hasChecks) w += HINT_GAP + CHECK
        return w
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        var w = MIN_W
        var h = PAD * 2
        for (it in items) {
            h += if (it.isSeparator) SEP_H else ROW_H
            if (!it.isSeparator) w = maxOf(w, fixedWidth(it, ctx) + ceil(ctx.textWidth(it.label, LABEL)).toInt())
        }
        return size(minOf(w, MAX_W, maxW), minOf(h, maxH))
    }

    override fun layoutContent(ctx: LayoutContext) {
        if (rowY.size != items.size) rowY = IntArray(items.size)
        var y = 0
        for (i in items.indices) {
            rowY[i] = y
            y += rowH(i)
        }
        contentHeight = y
        shown = Array(items.size) { i ->
            val it = items[i]
            if (it.isSeparator) "" else Wrap.ellipsize(it.label, w - fixedWidth(it, ctx), LABEL, ctx)
        }
        val s = st
        s.max = (contentHeight - viewH).coerceAtLeast(0)
        if (!s.init) {
            s.init = true
            val a = if (initialActive in items.indices && items[initialActive].selectable) initialActive else -1
            s.active = a
            if (a >= 0) {
                s.hiY.snap(rowY[a].toFloat())
                s.hiShow.snap(1f)
                // The active item (a dropdown's current value) opens centered in view.
                s.scroll.snap((rowY[a] - (viewH - ROW_H) / 2f).coerceIn(0f, s.max.toFloat()))
            }
        } else if (s.scroll.target > s.max) {
            s.scroll.snap(s.max.toFloat())
        }
    }

    private val viewH: Int get() = (h - PAD * 2).coerceAtLeast(0)

    private val scrollable: Boolean get() = contentHeight > viewH + 1

    private fun select(i: Int): Boolean = items[i].selectable

    /** The item at pointer y [py] (tree coordinates), or -1. */
    private fun rowAt(py: Float): Int {
        val ly = py - (y + PAD) + st.scroll.value()
        if (ly < 0f || py < y + PAD || py >= y + h - PAD) return -1
        for (i in items.indices) if (ly >= rowY[i] && ly < rowY[i] + rowH(i)) return i
        return -1
    }

    private fun setActive(i: Int, reveal: Boolean, now: Long = com.soulreturns.soulkit.motion.Motion.now()) {
        val s = st
        if (i == s.active) return
        s.active = i
        if (i < 0) {
            s.hiShow.to(0f, Tokens.Motion.PRESS, now = now)
            return
        }
        if (s.hiShow.target <= 0f) {
            s.hiY.snap(rowY[i].toFloat())
            s.hiShow.to(1f, Tokens.Motion.PRESS, now = now)
        } else {
            s.hiY.to(rowY[i].toFloat(), Tokens.Motion.QUICK, Easings.OUT_CUBIC, now = now)
        }
        if (reveal) reveal(i)
        drawVersion++
    }

    private fun reveal(i: Int) {
        val s = st
        val top = rowY[i].toFloat()
        val bottom = top + rowH(i)
        val pos = s.scroll.target
        val next = if (top < pos) top else if (bottom > pos + viewH) bottom - viewH else return
        s.scroll.to(next.coerceIn(0f, s.max.toFloat()), Tokens.Motion.QUICK, Easings.OUT_CUBIC)
    }

    private fun pick(i: Int) {
        if (i in items.indices && select(i)) onPick(i)
    }

    override fun wantsPress(px: Float, py: Float): Boolean {
        val r = rowAt(py)
        return r >= 0 && select(r)
    }

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        st.pressRow = rowAt(py)
        return false
    }

    override fun activate(): Boolean {
        val r = st.pressRow
        st.pressRow = -1
        if (r < 0) return false
        pick(r)
        return true
    }

    override fun scroll(dx: Float, dy: Float): Boolean {
        val s = st
        if (!scrollable || dy == 0f) return true
        s.scroll.to((s.scroll.target - dy * ROW_H * 2).coerceIn(0f, s.max.toFloat()), Tokens.Motion.QUICK, Easings.OUT_CUBIC)
        return true
    }

    override fun key(key: Int, modifiers: Int): Boolean {
        val s = st
        val n = items.size
        if (key == Keys.DOWN) {
            setActive(MenuNav.step(n, s.active, 1, ::select), true)
        } else if (key == Keys.UP) {
            setActive(MenuNav.step(n, s.active, -1, ::select), true)
        } else if (key == Keys.HOME) {
            setActive(MenuNav.first(n, ::select), true)
        } else if (key == Keys.END) {
            setActive(MenuNav.last(n, ::select), true)
        } else if (key == Keys.PAGE_DOWN || key == Keys.PAGE_UP) {
            setActive(MenuNav.page(n, s.active, if (key == Keys.PAGE_DOWN) 1 else -1, maxOf(1, viewH / ROW_H - 1), ::select), true)
        } else if (key == Keys.ENTER || key == Keys.KP_ENTER || key == Keys.SPACE) {
            pick(s.active)
        } else if (key == Keys.TAB && onDismiss != null) {
            onDismiss?.invoke()
        } else {
            // Left and Right stay here (they would move focus out of the menu); letters arrive as characters.
            return key == Keys.LEFT || key == Keys.RIGHT
        }
        return true
    }

    override fun char(codepoint: Int): Boolean {
        val s = st
        val i = s.typeAhead.type(codepoint, com.soulreturns.soulkit.motion.Motion.now(), items.size, s.active, { items[it].label }, ::select)
        if (i >= 0) setActive(i, true)
        return true
    }

    override fun narration(): String {
        val a = active
        if (a < 0) return "Menu, ${items.count { it.selectable }} items"
        val it = items[a]
        return it.label + (if (it.checked) ", selected" else "") + (if (it.shortcut != null) ", " + it.shortcut else "")
    }

    override fun dynamic(now: Long): Boolean = st.hovered

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val s = st
        // The pointer moving over an item makes it active (keyboard moves win while the pointer rests).
        if (d.hasPointer && s.hovered) {
            val px = d.pointerX
            val py = d.pointerY
            if (px != s.lastPX || py != s.lastPY) {
                s.lastPX = px
                s.lastPY = py
                val r = rowAt(py)
                if (r >= 0 && select(r)) setActive(r, false, d.now)
            }
        }
        val x1 = x + w
        val y1 = y + h
        d.shadow(x, y, x1, y1, RADIUS, Tokens.Shadow.TILE_HOVER)
        d.surface(x, y, x1, y1, RADIUS, t.surfacePopup, t.borderWindowHighlight)
        val scrollPos = s.scroll.value(d.now)
        val outer = d.scissor
        if (scrollable) d.scissor = clip(d, outer)
        val top = y + PAD - scrollPos
        val hiA = s.hiShow.value(d.now)
        val a = s.active
        if (hiA > 0.01f && a >= 0) {
            val hy = (top + s.hiY.value(d.now)).toInt()
            val c = if (items[a].danger) t.stateDanger else t.accent
            d.panel(x + PAD, hy, x1 - PAD, hy + ROW_H, Tokens.Radius.ROW, d.color(c, 0.18f * hiA))
        }
        for (i in items.indices) {
            val ry = top + rowY[i]
            if (ry + rowH(i) < y || ry > y1) continue
            val it = items[i]
            if (it.isSeparator) {
                val ly = (ry + SEP_H / 2f).toInt()
                d.panel(x + PAD + 6, ly, x1 - PAD - 6, ly + 1, 0f, t.borderWindow)
                continue
            }
            val on = i == a && hiA > 0.5f
            val textColor = if (!it.enabled) t.textFaint else if (it.danger) t.stateDanger else if (on) t.textStrong else t.textBody
            val iconColor = if (!it.enabled) t.textFaint else if (it.danger) t.stateDanger else if (on) t.accentLight else t.textDim
            var cx = (x + PAD_X).toFloat()
            val ic = it.icon
            if (ic != null) d.icon(ic, cx, ry + (ROW_H - ICON) / 2f, ICON.toFloat(), iconColor)
            if (hasIcons) cx += ICON + GAP
            d.text(shown[i], cx, ry + (ROW_H - lineHeightOf(LABEL)) / 2f, LABEL, textColor)
            var rx = (x1 - PAD_X).toFloat()
            if (hasChecks) {
                if (it.checked) d.icon(CHECK_ICON, rx - CHECK, ry + (ROW_H - CHECK) / 2f, CHECK.toFloat(), if (it.enabled) t.accentLight else t.textFaint, 2.2f)
                rx -= CHECK + HINT_GAP
            }
            val hint = it.shortcut
            if (hint != null) {
                val hw = d.textWidth(hint, HINT)
                d.text(hint, rx - hw, ry + (ROW_H - lineHeightOf(HINT)) / 2f, HINT, if (it.enabled) t.textDim else t.textFaint)
            }
        }
        d.scissor = outer
        if (scrollable) {
            val track = viewH - 4
            val thumb = maxOf(16, (track.toLong() * viewH / maxOf(1, contentHeight)).toInt())
            val at = ((track - thumb) * scrollPos / maxOf(1, s.max)).toInt()
            val ty = y + PAD + 2 + at
            d.panel(x1 - 4, ty, x1 - 2, ty + thumb, SoulPanel.PILL, t.textFaint)
        }
    }

    private fun clip(d: KitDraw, outer: ScreenRectangle?): ScreenRectangle {
        val s = st
        val m = d.g.pose()
        val c = s.clip
        if (c != null && s.clipX == x && s.clipY == y && s.clipW == w && s.clipH == h && s.clipM[0] == m.m00() && s.clipM[1] == m.m11() &&
            s.clipM[2] == m.m20() && s.clipM[3] == m.m21() && s.clipOuter === outer
        ) {
            return c
        }
        val r = ScreenRectangle(x, y + PAD, w, viewH).transformMaxBounds(Matrix3x2f(m))
        val next = outer?.intersection(r) ?: r
        s.clip = next
        s.clipX = x; s.clipY = y; s.clipW = w; s.clipH = h
        s.clipM[0] = m.m00(); s.clipM[1] = m.m11(); s.clipM[2] = m.m20(); s.clipM[3] = m.m21()
        s.clipOuter = outer
        return next
    }

    private companion object {
        val LABEL = TypeStyle(11.5f, 400, 0f, false, 14.5f)
        val HINT = Tokens.Type.SMALL
        val CHECK_ICON by lazy { icon("check") }
        const val ROW_H = 26
        const val SEP_H = 9
        const val PAD = 4
        const val PAD_X = 12
        const val ICON = 14
        const val GAP = 9
        const val HINT_GAP = 16
        const val CHECK = 12
        const val MIN_W = 150
        const val MAX_W = 320
        const val RADIUS = 10f
    }
}

/** What a [MenuList] keeps while open: the active item and its gliding highlight, the scroll, the type-ahead prefix. */
public class MenuState : NodeState() {
    /** The active item, or -1. */
    public var active: Int = -1
        internal set

    internal val hiY = Tween(0f)
    internal val hiShow = Tween(0f)
    internal val scroll = Tween(0f)
    internal var max = 0
    internal var init = false
    internal var pressRow = -1
    internal var lastPX = Float.NaN
    internal var lastPY = Float.NaN
    internal val typeAhead = TypeAhead()
    internal var clip: ScreenRectangle? = null
    internal var clipOuter: ScreenRectangle? = null
    internal var clipX = 0
    internal var clipY = 0
    internal var clipW = 0
    internal var clipH = 0
    internal val clipM = FloatArray(4)

    override fun running(now: Long): Boolean = super.running(now) || hiY.running(now) || hiShow.running(now) || scroll.running(now)
}

/**
 * A menu's list in place, as a static specimen or an inline list (it takes the keyboard and pointer like the one in a
 * menu); [onPick] gets the picked index.
 */
public fun KitBuilder.menuPanel(items: List<MenuItem>, active: Int = -1, onPick: (Int) -> Unit = { i -> items[i].action?.invoke() }): MenuList =
    add(MenuList(items, active, onPick))

// ---------------------------------------------------------------- menus and popovers on a tree

/** Opens [items] as a menu (key [key]) at ([x], [y]) logical px, e.g. the pointer: right and down, flipping at the edges. */
public fun KitTree.openMenu(x: Int, y: Int, key: String = "menu", items: MenuBuilder.() -> Unit) {
    showMenu(menuItems(items), key, Placement.POINTER, x, y, null, keyboard = false)
}

/** Opens [items] as a menu (key [key]) under [anchor] (a "more" button), above it when there is more room there. */
public fun KitTree.openMenu(anchor: Node, key: String = "menu", items: MenuBuilder.() -> Unit) {
    showMenu(menuItems(items), key, Placement.BELOW, 0, 0, anchor, keyboard = focusVisible)
}

internal fun KitTree.showMenu(entries: List<MenuItem>, key: String, placement: Placement, x: Int, y: Int, anchor: Node?, keyboard: Boolean) {
    val first = if (keyboard) MenuNav.first(entries.size) { entries[it].selectable } else -1
    open(
        KitOverlay(key, placement, anchorX = x, anchorY = y, anchor = anchor) {
            add(MenuList(entries, first) { i ->
                close(key)
                entries[i].action?.invoke()
            }).also { it.onDismiss = { close(key) } }
        },
    )
}

/** Gives the node a context menu: a right click on it (or Shift+F10 while it is focused) opens [items] at the pointer. */
public fun <T : Node> T.contextMenu(items: MenuBuilder.() -> Unit): T = apply { contextMenu = items }

/** Opens the context menu of the deepest node under ([x], [y]) that has one; false when none has. */
internal fun KitTree.openContextMenuAt(x: Float, y: Float): Boolean {
    val r = root ?: return false
    val target = contextTarget(r, x, y) ?: return false
    showMenu(menuItems(target.contextMenu ?: return false), CONTEXT_KEY, Placement.POINTER, x.toInt(), y.toInt(), null, keyboard = false)
    return true
}

private fun contextTarget(n: Node, px: Float, py: Float): Node? {
    val inside = n.contains(px, py)
    if (!inside && n.clips) return null
    val kids = n.children
    val cy = py + n.scrollOffsetY
    for (i in kids.indices.reversed()) contextTarget(kids[i], px, cy)?.let { return it }
    return if (inside && n.contextMenu != null && n.enabled && n.forced == null) n else null
}

/** Opens the context menu of [focused] or its nearest ancestor with one, under it, first item active (Shift+F10). */
internal fun KitTree.openContextMenuFor(focused: Node): Boolean {
    var n: Node? = focused
    while (n != null && n.contextMenu == null) n = n.parent
    val target = n ?: return false
    val y = (target.y - scrollAbove(target)).toInt() + target.h
    showMenu(menuItems(target.contextMenu ?: return false), CONTEXT_KEY, Placement.POINTER, target.x, y, null, keyboard = true)
    return true
}

private const val CONTEXT_KEY = "context-menu"

/** A popover's panel: any content on an opaque popup surface with padding (also a static specimen). */
public fun KitBuilder.popoverPanel(gap: Int = 8, block: KitBuilder.() -> Unit): SurfaceBox = surface(SurfaceStyle.POPUP, gap, block).pad(12)

/**
 * Opens a popover (key [key]): [content] on a [popoverPanel] next to [anchor] ([Placement.BELOW] or [Placement.ABOVE]),
 * following it while it scrolls; a click outside or Esc closes it, focus moves into it when it has focusable nodes.
 */
public fun KitTree.popover(anchor: Node, key: String = "popover", placement: Placement = Placement.BELOW, content: KitBuilder.() -> Unit) {
    open(KitOverlay(key, placement, anchor = anchor, gap = 6) { popoverPanel(block = content) })
}

/** Makes a click on the node (or Enter/Space) open a popover of [content] anchored to it. */
public fun <T : Node> T.popover(placement: Placement = Placement.BELOW, key: String? = null, content: KitBuilder.() -> Unit): T = apply {
    onClick = {
        val t = tree
        if (t != null) t.popover(this, key ?: "popover:$path", placement, content)
    }
}
