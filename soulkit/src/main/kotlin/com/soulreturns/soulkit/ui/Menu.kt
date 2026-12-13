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
    /**
     * The entries of a submenu this item opens to its side (hovering it for a moment, Right, Enter or a click); [action]
     * is not used then. Null for a plain item.
     */
    public val submenu: List<MenuItem>? = null,
) {
    /** Whether this entry is a divider line. */
    public var isSeparator: Boolean = false
        private set

    /** Whether the keyboard and pointer can land on it. */
    public val selectable: Boolean get() = !isSeparator && enabled

    /** Whether picking this entry opens a submenu instead of running [action]. */
    public val hasSubmenu: Boolean get() = submenu?.isNotEmpty() == true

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

    /** An item that opens [block]'s entries as a submenu to its side (flipping to the other side when there is no room). */
    public fun submenu(label: String, icon: KitIcon? = null, enabled: Boolean = true, block: MenuBuilder.() -> Unit) {
        items.add(MenuItem(label, icon, enabled = enabled, submenu = menuItems(block)))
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
internal class TypeAhead(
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
) : Node(), FrameSync {
    /** Called on Tab (the host closes the menu). */
    public var onDismiss: (() -> Unit)? = null

    /** Logical px scrolled by one vertical wheel notch. */
    public var wheelStep: Int = ROW_H * 2

    /** The overlay key of this list, the key of the menu's first list, and the depth (0 = the menu itself); set by [showMenu]. */
    internal var menuKey: String? = null
    internal var rootKey: String? = null
    internal var level = 0
    private var lastCtx: LayoutContext = KitText.metrics
    internal val menuState: MenuState get() = st

    private var rowY = IntArray(0)
    private var shown: Array<String> = emptyArray()
    private var contentHeight = 0
    private var hasIcons = false
    private var hasChecks = false
    private var hasSubs = false

    init {
        for (it in items) {
            if (it.icon != null) hasIcons = true
            if (it.checked) hasChecks = true
            if (it.hasSubmenu) hasSubs = true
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
        if (hasSubs) w += HINT_GAP + CHEVRON
        return w
    }

    internal fun naturalWidth(ctx: LayoutContext): Int {
        var w = MIN_W
        for (it in items) if (!it.isSeparator) w = maxOf(w, fixedWidth(it, ctx) + ceil(ctx.textWidth(it.label, LABEL)).toInt())
        return minOf(w, MAX_W)
    }

    internal fun naturalHeight(): Int {
        var h = PAD * 2
        for (it in items) h += if (it.isSeparator) SEP_H else ROW_H
        return h
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(minOf(naturalWidth(ctx), maxW), minOf(naturalHeight(), maxH))

    override fun layoutContent(ctx: LayoutContext) {
        lastCtx = ctx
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
        if (s.entries !== items) {
            s.entries = items
            s.init = false
            s.openRow = -1
            s.pendingRow = -1
            s.hiShow.snap(0f)
            s.scroll.snap(0f)
        }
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
        s.pendingRow = -1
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

    private fun pick(i: Int, keyboard: Boolean) {
        if (i !in items.indices || !select(i)) return
        if (items[i].hasSubmenu) {
            if (keyboard || st.openRow != i) openSubmenuAt(i, keyboard)
            return
        }
        onPick(i)
    }

    private fun openSubmenuAt(i: Int, keyboard: Boolean) {
        if (i !in items.indices) return
        tree?.openSubmenu(this, i, keyboard, lastCtx)
    }

    /** Closes the submenu this list has open (and the ones below it). */
    internal fun closeSubmenu() {
        val k = menuKey ?: return
        val s = st
        s.pendingRow = -1
        if (s.openRow < 0) return
        s.openRow = -1
        tree?.closeMenu(subKeyOf(k), false)
    }

    private fun closeSelf() {
        val k = menuKey ?: return
        tree?.closeMenu(k, false)
    }

    /** Top edge of row [i] as drawn, less the list's padding: where a submenu's own top edge lines up with the row. */
    internal fun submenuAnchorY(i: Int): Int = y + rowY[i] - st.scroll.value().toInt()

    /**
     * Once per frame: the pointer moving over rows makes them active and starts the submenu delay of a submenu row; the
     * delay running out opens it; moving to another row (or a key doing so) closes the one open.
     */
    override fun sync(tree: KitTree, ctx: LayoutContext, now: Long) {
        lastCtx = ctx
        val s = st
        if (!s.init) return
        if (tree.hasPointer && s.hovered && forced == null) {
            val px = tree.pointerX
            val py = tree.pointerY
            if (px != s.lastPX || py != s.lastPY) {
                s.lastPX = px
                s.lastPY = py
                val r = rowAt(py)
                if (r >= 0 && select(r)) {
                    setActive(r, false, now)
                    if (items[r].hasSubmenu && s.openRow != r && s.pendingRow != r) {
                        s.pendingRow = r
                        s.pendingAt = now
                    }
                } else {
                    s.pendingRow = -1
                }
            }
        } else {
            s.pendingRow = -1
            s.lastPX = Float.NaN
            s.lastPY = Float.NaN
        }
        if (s.openRow >= 0) {
            val k = menuKey
            if (s.active != s.openRow || (k != null && tree.openOverlays.none { it.key == k })) closeSubmenu()
        }
        val p = s.pendingRow
        if (p >= 0 && p == s.active && s.openRow != p && now - s.pendingAt >= SUB_DELAY_MS) {
            s.pendingRow = -1
            openSubmenuAt(p, false)
        }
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
        pick(r, false)
        return true
    }

    override fun scroll(dx: Float, dy: Float): Boolean {
        val s = st
        if (!scrollable || dy == 0f) return true
        s.scroll.to((s.scroll.target - dy * wheelStep).coerceIn(0f, s.max.toFloat()), Tokens.Motion.QUICK, Easings.OUT_CUBIC)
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
            pick(s.active, true)
        } else if (key == Keys.TAB && onDismiss != null) {
            onDismiss?.invoke()
        } else if (key == Keys.RIGHT) {
            // Right opens the active item's submenu; elsewhere it stays here (it would move focus out of the menu).
            if (s.active in items.indices && items[s.active].hasSubmenu) pick(s.active, true)
        } else if (key == Keys.LEFT) {
            if (level > 0) closeSelf()
        } else if (key == Keys.ESCAPE) {
            // Esc closes the innermost submenu first; a plain menu leaves it to the tree (which closes the menu).
            if (s.openRow >= 0) closeSubmenu() else if (level > 0) closeSelf() else return false
        } else {
            return false
        }
        return true
    }

    override fun char(codepoint: Int): Boolean {
        val s = st
        val i = s.typeAhead.type(codepoint, com.soulreturns.soulkit.motion.Motion.now(), items.size, s.active, { items[it].label }, ::select)
        if (i >= 0) setActive(i, true)
        return true
    }

    override val takesText: Boolean get() = true

    override fun narration(): String {
        val a = active
        if (a < 0) return (label?.let { "$it, " } ?: "") + "Menu, ${items.count { it.selectable }} items"
        val it = items[a]
        return it.label + (if (it.hasSubmenu) ", submenu" else "") + (if (it.checked) ", selected" else "") + (if (it.shortcut != null) ", " + it.shortcut else "")
    }

    override fun dynamic(now: Long): Boolean = st.hovered

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val s = st
        val x1 = x + w
        val y1 = y + h
        d.shadow(x, y, x1, y1, RADIUS, Tokens.Shadow.TILE_HOVER)
        d.surface(x, y, x1, y1, RADIUS, t.surfacePopup, t.borderWindowHighlight)
        val scrollPos = s.scroll.value(d.now)
        val outer = d.scissor
        if (scrollable) d.scissor = clip(d, outer) ?: return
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
            if (hasSubs) {
                if (it.hasSubmenu) d.icon(CHEVRON_ICON, rx - CHEVRON, ry + (ROW_H - CHEVRON) / 2f, CHEVRON.toFloat(), iconColor, 2f)
                rx -= CHEVRON + HINT_GAP
            }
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

    private fun clip(d: KitDraw, outer: ScreenRectangle?): ScreenRectangle? {
        val s = st
        val m = d.g.pose()
        if (s.clipValid && s.clipX == x && s.clipY == y && s.clipW == w && s.clipH == h && s.clipM[0] == m.m00() && s.clipM[1] == m.m11() &&
            s.clipM[2] == m.m20() && s.clipM[3] == m.m21() && s.clipOuter === outer
        ) {
            return s.clip
        }
        val next = visibleClip(outer, ScreenRectangle(x, y + PAD, w, viewH).transformMaxBounds(Matrix3x2f(m)))
        s.clip = next
        s.clipValid = true
        s.clipX = x; s.clipY = y; s.clipW = w; s.clipH = h
        s.clipM[0] = m.m00(); s.clipM[1] = m.m11(); s.clipM[2] = m.m20(); s.clipM[3] = m.m21()
        s.clipOuter = outer
        return next
    }

    private companion object {
        val LABEL = TypeStyle(11.5f, 400, 0f, false, 14.5f)
        val CHEVRON_ICON by lazy { icon("right") }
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
        const val CHEVRON = 10
        const val SUB_DELAY_MS = 250L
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
    internal var clipValid = false
    internal var clipOuter: ScreenRectangle? = null
    internal var clipX = 0
    internal var clipY = 0
    internal var clipW = 0
    internal var clipH = 0
    internal val clipM = FloatArray(4)
    internal var openRow = -1
    internal var pendingRow = -1
    internal var pendingAt = 0L
    internal var entries: List<MenuItem>? = null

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
    val tree = this
    open(
        KitOverlay(key, placement, anchorX = x, anchorY = y, anchor = anchor, onClose = { closeMenu(subKeyOf(key), false) }) {
            add(menuListOf(tree, entries, first, key, key, 0))
        },
    )
}

/** A menu's list at depth [level] (0 = the menu, 1 = its submenu, …): picking a leaf closes the whole menu, then runs it. */
private fun menuListOf(tree: KitTree, entries: List<MenuItem>, first: Int, rootKey: String, key: String, level: Int): MenuList {
    val list = MenuList(entries, first) { i ->
        tree.closeMenu(rootKey, true)
        entries[i].action?.invoke()
    }
    list.onDismiss = { tree.closeMenu(rootKey, true) }
    list.menuKey = key
    list.rootKey = rootKey
    list.level = level
    return list
}

/** The overlay key of the submenu of the list whose overlay is [key]. */
internal fun subKeyOf(key: String): String = "$key/sub"

/** Set while a menu closes its own overlays, so a closing submenu does not take its parent along with it. */
private var menuClosing = false

/**
 * Closes the menu overlay [key] and every submenu below it (innermost first). [whole]: the menu's first list is going
 * too, so focus returns to where the menu was opened from instead of to a list that is closing.
 */
internal fun KitTree.closeMenu(key: String, whole: Boolean) {
    val all = openOverlays
    val doomed = all.filter { it.key == key || it.key.startsWith("$key/") }
    if (doomed.isEmpty()) return
    if (whole) {
        val first = doomed.firstOrNull { it.key == key }
        if (first != null) for (o in doomed) {
            o.returnFocus = first.returnFocus
            o.returnVisible = first.returnVisible
        }
    }
    val was = menuClosing
    menuClosing = true
    try {
        for (i in doomed.indices.reversed()) close(doomed[i].key)
    } finally {
        menuClosing = was
    }
}

/** Where a submenu goes: [x], [y] of its top-left, and whether it opened on the left of its parent. */
internal class SubmenuSpot(val x: Int, val y: Int, val flipped: Boolean)

/** Placement of a submenu next to its parent list (pure, for tests). */
internal object SubmenuPlacement {
    /** How far a submenu overlaps its parent's edge, so the pointer has no dead strip to cross. */
    const val OVERLAP = 4

    /**
     * Places a [w] x [h] submenu for a parent list at [parentX], [parentW] wide, whose row sits at [rowY], on a [sw] x [sh]
     * screen: right of the parent when it fits, else left of it, else on the side with more room (overlapping the
     * parent); top aligned with the row, moved up to fit.
     */
    fun place(parentX: Int, parentW: Int, rowY: Int, w: Int, h: Int, sw: Int, sh: Int): SubmenuSpot {
        val m = Anchoring.MARGIN
        val rightX = parentX + parentW - OVERLAP
        val leftX = parentX + OVERLAP - w
        val roomRight = sw - m - rightX
        val roomLeft = parentX + OVERLAP - m
        val x: Int
        val flipped: Boolean
        if (w <= roomRight) {
            x = rightX
            flipped = false
        } else if (w <= roomLeft) {
            x = leftX
            flipped = true
        } else if (roomLeft > roomRight) {
            x = m
            flipped = true
        } else {
            x = (sw - m - w).coerceAtLeast(m)
            flipped = false
        }
        val hh = minOf(h, (sh - 2 * m).coerceAtLeast(0))
        return SubmenuSpot(x, rowY.coerceIn(m, maxOf(m, sh - m - hh)), flipped)
    }
}

/** Opens the submenu of [parent]'s row [row] next to it; [keyboard] moves focus into it and activates its first item. */
internal fun KitTree.openSubmenu(parent: MenuList, row: Int, keyboard: Boolean, ctx: LayoutContext) {
    val key = parent.menuKey ?: return
    val root = parent.rootKey ?: return
    val item = parent.items[row]
    val entries = item.submenu ?: return
    if (!item.selectable || entries.isEmpty()) return
    val state = parent.menuState
    val subKey = subKeyOf(key)
    if (state.openRow == row) {
        val existing = openOverlays.firstOrNull { it.key == subKey }?.root?.children?.firstOrNull() as? MenuList
        if (existing != null) {
            if (keyboard) {
                if (existing.active < 0) existing.key(Keys.DOWN, 0)
                setFocus(existing, true)
            }
            return
        }
    } else {
        parent.closeSubmenu()
    }
    state.openRow = row
    state.pendingRow = -1
    val probe = MenuList(entries, -1) {}
    val w = probe.naturalWidth(ctx)
    val h = probe.naturalHeight()
    val spot = SubmenuPlacement.place(parent.x, parent.w, parent.submenuAnchorY(row), w, h, width, height)
    val level = parent.level + 1
    val first = if (keyboard) MenuNav.first(entries.size) { entries[it].selectable } else -1
    val tree = this
    val px0 = parent.x
    val py0 = parent.y
    val px1 = parent.x + parent.w
    val py1 = parent.y + parent.h
    val overlay = KitOverlay(
        subKey,
        Placement.POINTER,
        anchorX = spot.x,
        anchorY = spot.y,
        autoFocus = keyboard,
        onClose = {
            state.openRow = -1
            // Closed by something else (a click outside, which goes no further): a click away from the whole menu ends it.
            val onParent = hasPointer && pointerX >= px0 && pointerX < px1 && pointerY >= py0 && pointerY < py1
            if (!menuClosing && !onParent) closeMenu(root, true)
        },
    ) {
        add(menuListOf(tree, entries, first, root, subKey, level).also { it.label = item.label })
    }
    open(overlay)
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
