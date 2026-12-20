package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.motion.Easings
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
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
        val letter = Character.toLowerCase(codepoint)
        val single = buffer.isEmpty() || (buffer.length == Character.charCount(letter) && buffer.codePointAt(0) == letter)
        if (single) buffer.setLength(0)
        buffer.appendCodePoint(letter)
        val start = if (single) current + 1 else maxOf(current, 0)
        for (k in 0 until count) {
            val i = Math.floorMod(start + k, count)
            if (selectable(i) && label(i).startsWith(buffer, ignoreCase = true)) return i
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
 * A menu's list: items on an opaque popup surface, a highlight that glides to the active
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

    internal var layer: MenuLayer? = null
    private val openRow: Int get() = layer?.child?.row ?: -1

    private var rowY = IntArray(0)
    private var shown: Array<String> = emptyArray()
    private var hintWidths = IntArray(0)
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

    private val chrome = PAD_X * 2 + (if (hasIcons) ICON + GAP else 0) +
        (if (hasChecks) GAP + CHECK else 0) + (if (hasSubs) GAP + CHEVRON else 0)

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        if (rowY.size != items.size) rowY = IntArray(items.size)
        var width = MIN_W
        var height = 0
        for (i in items.indices) {
            rowY[i] = height
            height += rowH(i)
            val item = items[i]
            if (item.isSeparator) continue
            val hint = item.shortcut
            var fixed = chrome
            if (hint != null) {
                if (hintWidths.isEmpty()) hintWidths = IntArray(items.size)
                hintWidths[i] = ceil(ctx.textWidth(hint, HINT)).toInt()
                fixed += HINT_GAP + hintWidths[i]
            }
            width = maxOf(width, fixed + ceil(ctx.textWidth(item.label, LABEL)).toInt())
        }
        contentHeight = height
        return size(minOf(width, MAX_W, maxW), minOf(height + PAD * 2, maxH))
    }

    override fun layoutContent(ctx: LayoutContext) {
        val room = w - chrome
        val ellipsis = ctx.textWidth("…", LABEL)
        shown = Array(items.size) { i ->
            val item = items[i]
            if (item.isSeparator) return@Array ""
            if (room < ellipsis) {
                if (item.shortcut != null) hintWidths[i] = 0
                return@Array ""
            }
            val available = if (item.shortcut != null && room >= HINT_GAP + hintWidths[i] + ellipsis) {
                room - HINT_GAP - hintWidths[i]
            } else {
                if (item.shortcut != null) hintWidths[i] = 0
                room
            }
            Wrap.ellipsize(item.label, available, LABEL, ctx)
        }
        val s = st
        if (s.entries !== items) {
            s.entries = items
            s.init = false
            s.pressRow = -1
            s.typeAhead.reset()
            parkPointer()
            s.hiShow.snap(0f)
            s.scroll.snap(0f)
        }
        s.max = (contentHeight - viewH).coerceAtLeast(0)
        if (!s.init) {
            s.init = true
            val a = when {
                initialActive in items.indices && select(initialActive) -> initialActive
                initialActive >= 0 -> MenuNav.first(items.size, ::select)
                else -> -1
            }
            s.active = a
            if (a >= 0) {
                s.hiY.snap(rowY[a].toFloat())
                s.hiShow.snap(1f)
                // The active item (a dropdown's current value) opens centered in view.
                s.scroll.snap((rowY[a] - (viewH - ROW_H) / 2f).coerceIn(0f, s.max.toFloat()))
            }
        } else if (s.scroll.target > s.max || s.viewHeight != viewH) {
            s.scroll.snap(minOf(s.scroll.target, s.max.toFloat()))
            if (s.active >= 0) reveal(s.active, immediate = true)
        }
        s.viewHeight = viewH
    }

    private val viewH: Int get() = (h - PAD * 2).coerceAtLeast(0)

    private val scrollable: Boolean get() = contentHeight > viewH

    private fun select(i: Int): Boolean = items[i].selectable

    /** The item at pointer y [py] (tree coordinates), or -1. */
    private fun rowAt(py: Float): Int {
        val ly = py - (y + PAD) + st.scroll.value()
        if (ly < 0f || py < y + PAD || py >= y + h - PAD) return -1
        return if (ly >= contentHeight) -1 else rowAtOffset(ly.toInt())
    }

    private fun rowAtOffset(offset: Int): Int {
        val i = rowY.binarySearch(offset)
        return if (i >= 0) i else -i - 2
    }

    private fun setActive(i: Int, reveal: Boolean, now: Long = Motion.now()) {
        if (i < 0) return
        val s = st
        if (openRow != i) layer?.child?.close()
        if (reveal) reveal(i)
        if (i == s.active) return
        s.active = i
        if (s.hiShow.target <= 0f) {
            s.hiY.snap(rowY[i].toFloat())
            s.hiShow.to(1f, Tokens.Motion.PRESS, now = now)
        } else {
            s.hiY.to(rowY[i].toFloat(), Tokens.Motion.QUICK, Easings.OUT_CUBIC, now = now)
        }
        drawVersion++
    }

    private fun reveal(i: Int, immediate: Boolean = false) {
        val s = st
        val top = rowY[i].toFloat()
        val bottom = top + rowH(i)
        val pos = s.scroll.target
        val next = when {
            top < pos || viewH < ROW_H -> top
            bottom > pos + viewH -> bottom - viewH
            else -> pos
        }.coerceIn(0f, s.max.toFloat())
        if (immediate) s.scroll.snap(next) else s.scroll.to(next, Tokens.Motion.QUICK, Easings.OUT_CUBIC)
        drawVersion++
    }

    private fun pick(i: Int, keyboard: Boolean) {
        if (i !in items.indices || !select(i)) return
        if (!items[i].hasSubmenu) {
            onPick(i)
            return
        }
        val parent = layer ?: return
        reveal(i, immediate = true)
        if (openRow == i) {
            parent.child?.list?.let { tree?.setFocus(it, keyboard) }
        } else {
            parent.openChild(this, i)
        }
    }

    internal fun placeSubmenu(w: Int, h: Int, sw: Int, sh: Int): Placed? {
        val i = openRow
        if (i < 0) return null
        val rowTop = y + rowY[i] - st.scroll.value().toInt()
        val height = minOf(h, (sh - 2 * Anchoring.MARGIN).coerceAtLeast(0))
        val spot = SubmenuPlacement.place(x, this.w, rowTop, w, height, sw, sh)
        return Placed(spot.x, spot.y, height, false)
    }

    private fun parkPointer() {
        val t = tree ?: return
        val s = st
        s.pendingRow = -1
        s.lastPX = if (t.hasPointer) t.pointerX else Float.NaN
        s.lastPY = if (t.hasPointer) t.pointerY else Float.NaN
    }

    private fun keyboardInput() {
        st.pressRow = -1
        parkPointer()
        var parent = layer?.parent
        while (parent != null) {
            parent.list?.parkPointer()
            parent = parent.parent
        }
    }

    private fun hoverRow(i: Int, now: Long) {
        val s = st
        s.typeAhead.reset()
        if (layer != null && tree?.focused !== this) tree?.setFocus(this, false)
        setActive(i, false, now)
        s.pendingRow = if (layer != null && items[i].hasSubmenu) i else -1
        s.pendingAt = now + SUB_DELAY_MS
    }

    override fun sync(tree: KitTree, ctx: LayoutContext, now: Long) {
        val s = st
        if (!s.init) return
        if (!tree.hasPointer || !s.hovered || s.pressed || !enabled || forced != null) {
            s.pendingRow = -1
            if (!tree.hasPointer || s.lastPX != tree.pointerX || s.lastPY != tree.pointerY) s.lastPX = Float.NaN
            return
        }
        val px = tree.pointerX
        val py = tree.pointerY
        if (px != s.lastPX || py != s.lastPY) {
            s.lastPX = px
            s.lastPY = py
            val localY = py + tree.scrollAbove(this)
            val row = rowAt(localY)
            if (row < 0 || !select(row) || openRow == row || !contains(px, localY) || layer?.child?.list?.contains(px, py) == true) {
                s.pendingRow = -1
            } else if (s.pendingRow != row) {
                if (openRow < 0) {
                    hoverRow(row, now)
                } else {
                    // A diagonal move into a submenu can briefly cross the next row of its parent.
                    s.pendingRow = row
                    s.pendingAt = now + SWITCH_DELAY_MS
                }
            }
        }
        val pending = s.pendingRow
        if (pending >= 0 && now >= s.pendingAt) {
            s.pendingRow = -1
            if (rowAt(py + tree.scrollAbove(this)) != pending) return
            if (openRow >= 0) hoverRow(pending, now) else pick(pending, false)
        }
    }

    override fun wantsPress(px: Float, py: Float): Boolean {
        val r = rowAt(py)
        return r >= 0 && select(r)
    }

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        parkPointer()
        val s = st
        s.typeAhead.reset()
        s.pressRow = rowAt(py)
        setActive(s.pressRow, false)
        return false
    }

    override fun activate(): Boolean {
        val t = tree ?: return false
        val s = st
        val r = s.pressRow
        s.pressRow = -1
        if (r < 0 || !enabled || r != rowAt(t.pointerY + t.scrollAbove(this))) return false
        val overlay = parent as? OverlayRoot
        if (overlay != null && overlay.overlay !in t.openOverlays) return false
        pick(r, false)
        return true
    }

    override fun scroll(dx: Float, dy: Float): Boolean {
        val s = st
        if (!scrollable || dy == 0f) return true
        val next = (s.scroll.target - dy * wheelStep).coerceIn(0f, s.max.toFloat())
        if (next == s.scroll.target) return true
        parkPointer()
        s.pressRow = -1
        layer?.child?.close()
        s.scroll.to(next, Tokens.Motion.QUICK, Easings.OUT_CUBIC)
        drawVersion++
        return true
    }

    override fun key(key: Int, modifiers: Int): Boolean {
        val s = st
        val n = items.size
        when (key) {
            Keys.DOWN -> setActive(MenuNav.step(n, s.active, 1, ::select), true)
            Keys.UP -> setActive(MenuNav.step(n, s.active, -1, ::select), true)
            Keys.HOME -> setActive(MenuNav.first(n, ::select), true)
            Keys.END -> setActive(MenuNav.last(n, ::select), true)
            Keys.PAGE_DOWN, Keys.PAGE_UP -> {
                val dir = if (key == Keys.PAGE_DOWN) 1 else -1
                setActive(MenuNav.page(n, s.active, dir, maxOf(1, viewH / ROW_H - 1), ::select), true)
            }
            Keys.ENTER, Keys.KP_ENTER, Keys.SPACE -> pick(s.active, true)
            Keys.TAB -> (onDismiss ?: return false).invoke()
            Keys.RIGHT -> if (s.active >= 0 && items[s.active].hasSubmenu) pick(s.active, true)
            Keys.LEFT, Keys.ESCAPE -> {
                val current = layer
                val child = current?.child
                when {
                    child != null -> child.close()
                    current?.parent != null -> current.close()
                    key == Keys.ESCAPE -> return false
                }
            }
            else -> return false
        }
        keyboardInput()
        s.typeAhead.reset()
        return true
    }

    override fun char(codepoint: Int): Boolean {
        keyboardInput()
        val s = st
        val i = s.typeAhead.type(codepoint, Motion.now(), items.size, s.active, { items[it].label }, ::select)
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

    override fun drawSelf(d: KitDraw) {
        if (w <= 0 || h <= 0) return
        val t = d.theme
        val s = st
        val x1 = x + w
        val y1 = y + h
        d.shadow(x, y, x1, y1, RADIUS, Tokens.Shadow.TILE_HOVER)
        d.surface(x, y, x1, y1, RADIUS, t.surfacePopup, t.borderWindowHighlight)
        val scrollPos = s.scroll.value(d.now)
        val outer = d.scissor
        if (viewH == 0 || w <= PAD * 2 || items.isEmpty()) return
        if (scrollable || w < MIN_W) d.scissor = s.clip.clip(d, x + PAD, y + PAD, w - PAD * 2, viewH, outer) ?: return
        val top = y + PAD - scrollPos
        val hiA = s.hiShow.value(d.now)
        val a = s.active
        if (hiA > 0.01f && a >= 0) {
            val hy = (top + s.hiY.value(d.now)).toInt()
            val c = if (items[a].danger) t.stateDanger else t.accent
            d.panel(x + PAD, hy, x1 - PAD, hy + ROW_H, Tokens.Radius.ROW, d.color(c, (0.18f + 0.1f * s.press.value(d.now)) * hiA))
        }
        for (i in rowAtOffset(scrollPos.toInt()) until items.size) {
            val ry = top + rowY[i]
            if (ry >= y1 - PAD) break
            val it = items[i]
            if (it.isSeparator) {
                if (w <= 2 * (PAD + 6)) continue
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
                rx -= CHEVRON + GAP
            }
            if (hasChecks) {
                if (it.checked) d.icon(CHECK_ICON, rx - CHECK, ry + (ROW_H - CHECK) / 2f, CHECK.toFloat(), if (it.enabled) t.accentLight else t.textFaint, 2.2f)
                rx -= CHECK + GAP
            }
            val hint = it.shortcut
            if (hint != null && hintWidths[i] > 0) {
                d.text(hint, rx - hintWidths[i], ry + (ROW_H - lineHeightOf(HINT)) / 2f, HINT, if (it.enabled) t.textDim else t.textFaint)
            }
        }
        d.scissor = outer
        if (scrollable && viewH > 4) {
            val track = viewH - 4
            val thumb = (track.toLong() * viewH / contentHeight).toInt().coerceIn(minOf(16, track), track)
            val at = ((track - thumb) * scrollPos / maxOf(1, s.max)).toInt()
            val ty = y + PAD + 2 + at
            d.panel(x1 - 4, ty, x1 - 2, ty + thumb, SoulPanel.PILL, t.textFaint)
        }
    }

    private companion object {
        val LABEL = TypeStyle(11.5f, 400, 0f, false, 14.5f)
        val CHEVRON_ICON by lazy { icon("right") }
        val HINT = Tokens.Type.SMALL
        val CHECK_ICON by lazy { icon("check") }
        const val ROW_H = 28
        const val SEP_H = 9
        const val PAD = 4
        const val PAD_X = 12
        const val ICON = 14
        const val GAP = 9
        const val HINT_GAP = 16
        const val CHECK = 13
        const val CHEVRON = 11
        const val SUB_DELAY_MS = 250L
        const val SWITCH_DELAY_MS = 140L
        const val MIN_W = 158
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
    internal val clip = ClipCache()
    internal var viewHeight = 0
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

/** Opens [items] under [anchor] with right edges aligned, flipping above it when there is more room there. */
public fun KitTree.openMenu(anchor: Node, key: String = "menu", items: MenuBuilder.() -> Unit) {
    showMenu(menuItems(items), key, Placement.BELOW_END, 0, 0, anchor, keyboard = focusVisible)
}

internal fun KitTree.showMenu(entries: List<MenuItem>, key: String, placement: Placement, x: Int, y: Int, anchor: Node?, keyboard: Boolean) {
    val old = openOverlays.firstOrNull { it.key == key }
    (old?.root?.children?.singleOrNull() as? MenuList)?.layer?.child?.close()
    MenuLayer(this, key).open(entries, placement, x, y, anchor, keyboard)
}

internal fun KitOverlay.menuParentKey(): String? = (root.children.singleOrNull() as? MenuList)?.layer?.parent?.key

/** A menu level outlives its rebuilt list; sibling overlays and unrelated keys are never part of its dismissal. */
internal class MenuLayer(
    private val tree: KitTree,
    val key: String,
    val parent: MenuLayer? = null,
    val row: Int = -1,
) {
    private val root: MenuLayer = parent?.root ?: this
    private lateinit var overlay: KitOverlay
    val list: MenuList? get() = overlay.root.children.singleOrNull() as? MenuList
    var child: MenuLayer? = null
        private set

    fun open(entries: List<MenuItem>, placement: Placement, x: Int, y: Int, anchor: Node?, keyboard: Boolean) {
        val checked = entries.indexOfFirst { it.checked && it.selectable }
        val first = if (checked >= 0 || (!keyboard && parent == null && anchor == null)) checked else entries.indexOfFirst { it.selectable }
        val title = if (parent == null) null else parent.list?.items?.get(row)?.label
        overlay = KitOverlay(key, placement, anchorX = x, anchorY = y, anchor = anchor, onClose = {
            // The host can close an overlay directly, bypassing our innermost-first close().
            child?.let {
                it.overlay.returnFocus = overlay.returnFocus
                it.overlay.returnVisible = overlay.returnVisible
                it.close()
            }
            if (parent != null && parent.child === this) {
                parent.child = null
                root.close()
            }
        }) {
            val menu = MenuList(entries, first) { i ->
                this@MenuLayer.root.close()
                entries[i].action?.invoke()
            }
            menu.layer = this@MenuLayer
            menu.maxHeight = 260
            if (title != null) menu.label = title
            menu.onDismiss = this@MenuLayer.root::close
            add(menu)
        }
        tree.open(overlay)
    }

    fun openChild(anchor: MenuList, i: Int) {
        val entries = anchor.items[i].submenu ?: return
        child?.close()
        val next = MenuLayer(tree, "$key/sub", this, i)
        child = next
        next.open(entries, Placement.POINTER, 0, 0, anchor, keyboard = true)
    }

    fun close() {
        child?.close()
        if (parent != null) parent.child = null
        tree.close(key)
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
    if (n.inert) return null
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
