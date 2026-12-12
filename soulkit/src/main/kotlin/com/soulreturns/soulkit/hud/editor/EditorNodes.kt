package com.soulreturns.soulkit.hud.editor

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Container
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.KitNumber
import com.soulreturns.soulkit.ui.KitOverlay
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.MenuItem
import com.soulreturns.soulkit.ui.MenuList
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.Placement
import com.soulreturns.soulkit.ui.TextField
import com.soulreturns.soulkit.ui.Wrap
import kotlin.math.ceil

/**
 * The editor's root: the canvas and the floating panels, each placed by [placer] (the panels follow the selection, the
 * bar's slide and each other, so no flex layout fits). Fills the tree.
 */
internal class EditorLayer(private val placer: (EditorLayer, LayoutContext) -> Unit) : Container() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(maxW, maxH)

    override fun layoutContent(ctx: LayoutContext) = placer(this, ctx)

    /** The child with [key], or null when it is not built this time. */
    fun child(key: String): Node? = kids.firstOrNull { it.key == key }

    /** Measures [n] within [maxW] x [maxH]; returns its natural (w, h). */
    fun measure(n: Node, maxW: Int, maxH: Int, ctx: LayoutContext): IntArray {
        measureChild(n, maxW, maxH, ctx)
        return intArrayOf(measuredW(n), measuredH(n))
    }

    /** Places [n] at [x], [y] with size [w] x [h]. */
    fun put(n: Node, x: Int, y: Int, w: Int, h: Int, ctx: LayoutContext) {
        if (n is Slot) n.rect = intArrayOf(x, y, x + w, y + h)
        placeChild(n, x, y, w, h, ctx)
    }
}

/**
 * A floating panel's frame: its background takes presses and the wheel (nothing falls through to the HUDs under it),
 * it fades by [fade] and, while not [interactive], lets every click and hover through to what lies under it.
 */
internal class Slot : Container() {
    /** Opacity of the panel (1 shown). */
    var fade: () -> Float = { 1f }

    /** Whether the panel takes input now. */
    var interactive: () -> Boolean = { true }

    /** Where the layer put it (x0, y0, x1, y1). */
    var rect: IntArray = IntArray(4)

    override val hoverable: Boolean get() = false

    override fun wantsPress(px: Float, py: Float): Boolean = interactive()

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean = false

    override fun contains(px: Float, py: Float): Boolean = interactive() && super.contains(px, py)

    override val clips: Boolean get() = !interactive()

    override fun scroll(dx: Float, dy: Float): Boolean = interactive()

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        var w = 0
        var h = 0
        for (k in kids) {
            measureChild(k, maxW, maxH, ctx)
            w = maxOf(w, measuredW(k))
            h = maxOf(h, measuredH(k))
        }
        return size(w, h)
    }

    override fun layoutContent(ctx: LayoutContext) {
        for (k in kids) {
            if (measuredW(k) != contentW) measureChild(k, contentW, contentH, ctx)
            placeChild(k, contentX, contentY, contentW, contentH, ctx)
        }
    }

    override fun dynamic(now: Long): Boolean = false

    override fun drawChildren(d: KitDraw) {
        val a = fade()
        if (a <= 0.01f) return
        val outer = d.alpha
        d.alpha = outer * a
        super.drawChildren(d)
        d.alpha = outer
    }
}

/** What an editor number field edits: its text now, and what Enter, a step or the wheel does. */
internal class FieldSpec(
    /** Identity across rebuilds and the merge key part (`bump:<key>:<hud>`). */
    val id: String,
    /** The cog's fields Tab between, the inspector's among themselves. */
    val cog: Boolean,
    /** Up/down steppers at its right edge. */
    val arrows: Boolean,
    /** The value as shown now. */
    val display: () -> String,
    /** Applies a typed value. */
    val commit: (Float) -> Unit,
    /** Steps by [Int] (−1/1) with Shift held or not, applied at once. */
    val bump: (Int, Boolean) -> Unit,
)

/**
 * A small number field of the editor. Unlike SoulKit's [com.soulreturns.soulkit.ui.NumberField] it applies nothing
 * while typing: the screen commits it on Enter, Tab, a click elsewhere, closing its panel or Done, and Esc puts the
 * value back. The wheel over it and its steppers step and apply at once, focused or not.
 */
internal class EditorField(val spec: FieldSpec, private val screen: HudEditorScreen) : TextField(spec.display(), {}) {
    init {
        allow = { KitNumber.accepts(it, 2) || it == ','.code }
        clearable = false
        fieldHeight = H
        style = STYLE
        key = "field-" + spec.id
        label = spec.id
    }

    /** A focused field keeps what is typed; an idle one follows the value. */
    override fun represents(text: String): Boolean = state.focused || text == value

    override fun edited(text: String) {
        echo(text)
    }

    /** The text being edited. */
    val typed: String get() = model.text

    /** Shows [text] again (after a commit, or Esc). */
    fun resetText(text: String) {
        model.reset(text)
        drawVersion++
    }

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        val fresh = !screen.isEditing(this)
        val taken = super.pointerDown(px, py, button)
        if (fresh && button == Keys.MOUSE_LEFT && !(spec.arrows && px >= x + w - STEPPER)) {
            selectAllText()
            return false
        }
        return taken
    }

    fun selectAllText() {
        model.selectAll()
        drawVersion++
    }

    override fun submitted(): Boolean {
        screen.commitField(this)
        return true
    }

    override fun stepKey(dir: Int, modifiers: Int): Boolean {
        bump(dir, modifiers and Keys.SHIFT != 0)
        return true
    }

    override fun key(key: Int, modifiers: Int): Boolean {
        if (key == Keys.ESCAPE) {
            screen.revertField(this)
            return true
        }
        if (key == Keys.TAB) {
            screen.tabField(this, modifiers and Keys.SHIFT != 0)
            return true
        }
        return super.key(key, modifiers)
    }

    override fun scroll(dx: Float, dy: Float): Boolean {
        val shift = screen.shiftDown()
        val raw = if (dy != 0f) dy else if (shift) dx else 0f
        if (raw != 0f) bump(if (raw > 0f) 1 else -1, shift)
        return true
    }

    override fun trailingWidth(): Int = if (spec.arrows) STEPPER else 0

    override fun drawTrailing(d: KitDraw, x0: Int, y0: Int, x1: Int, y1: Int) {
        val t = d.theme
        val mid = (y0 + y1) / 2
        val over = d.hasPointer && state.hovered && d.pointerX >= x0 && d.pointerX < x1 + 6 && d.pointerY >= y0 && d.pointerY < y1
        val upHot = over && d.pointerY < mid
        val downHot = over && d.pointerY >= mid
        if (upHot) d.panel(x0, y0 + 2, x1 + 4, mid, 3f, t.surfaceControlHover)
        if (downHot) d.panel(x0, mid, x1 + 4, y1 - 2, 3f, t.surfaceControlHover)
        val s = 8f
        val cx = (x0 + x1 + 4) / 2f - s / 2f
        d.icon(UP, cx, (y0 + mid) / 2f - s / 2f + 0.5f, s, if (upHot) t.textStrong else t.textDim, 2f)
        d.icon(DOWN, cx, (mid + y1) / 2f - s / 2f - 0.5f, s, if (downHot) t.textStrong else t.textDim, 2f)
    }

    override fun pressTrailing(px: Float, py: Float, x0: Int) {
        bump(if (py < y + fieldHeight / 2f) 1 else -1, screen.shiftDown())
    }

    private fun bump(dir: Int, shift: Boolean) {
        spec.bump(dir, shift)
        resetText(spec.display())
    }

    override fun dynamic(now: Long): Boolean = super.dynamic(now) || state.hovered

    companion object {
        const val H = 20
        const val STEPPER = 12
        val STYLE: TypeStyle = Tokens.Type.SMALL
        private val UP: KitIcon by lazy { KitIcons["arrow_up"] }
        private val DOWN: KitIcon by lazy { KitIcons["arrow_down"] }
    }
}

/** One choice of an [EditorSelect]: a header (a group title, not pickable) or an option with an optional [note]. */
internal class SelectOption(
    val label: String,
    val header: Boolean = false,
    val enabled: Boolean = true,
    val current: Boolean = false,
    val note: String? = null,
    val pick: () -> Unit = {},
)

/**
 * A compact select: the current [text] and a chevron; a click opens [options] as a menu under it (headers as dimmed
 * caps rows, disabled rows with their note at the right, the current one checked), at most 70 % of the screen tall.
 */
internal class EditorSelect(private val text: String, private val options: () -> List<SelectOption>) : Node() {
    init {
        onClick = { open() }
        height = H
    }

    private val overlayKey: String get() = "select:$key"

    private fun isOpen(): Boolean = tree?.openOverlays?.any { it.key == overlayKey } == true

    override val radius: Float get() = 6f

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long =
        size(minOf(maxW, ceil(ctx.textWidth(text, STYLE)).toInt() + PAD * 2 + CHEVRON + 4), H)

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = minOf(natural, 40)

    override fun dynamic(now: Long): Boolean = true

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val open = isOpen()
        val h = if (enabled) state.hover.value(d.now) else 0f
        d.panel(x, y, x + w, y + this.h, radius, Lerp.color(t.surfaceField, t.surfaceControlHover, h), if (open) t.accent else t.borderControl)
        val room = w - PAD * 2 - CHEVRON - 4
        val shown = if (d.textWidth(text, STYLE) <= room) text else Wrap.ellipsize(text, room, STYLE, com.soulreturns.soulkit.ui.KitText.metrics)
        d.text(shown, (x + PAD).toFloat(), y + (this.h - STYLE.lineHeight) / 2f, STYLE, t.textPrimary)
        d.icon(CHEVRON_ICON, (x + w - PAD - CHEVRON).toFloat(), y + (this.h - CHEVRON) / 2f, CHEVRON.toFloat(), Lerp.color(t.textDim, t.textStrong, h), 2f)
    }

    /** Opens the menu (or closes it when open). */
    fun open() {
        val t = tree ?: return
        val k = overlayKey
        if (isOpen()) {
            t.close(k)
            return
        }
        val opts = options()
        val items = ArrayList<MenuItem>(opts.size)
        var active = -1
        for ((i, o) in opts.withIndex()) {
            if (o.header) {
                if (i > 0) items.add(MenuItem.separator())
                items.add(MenuItem(o.label.uppercase(java.util.Locale.ROOT), enabled = false))
            } else {
                if (o.current) active = items.size
                items.add(MenuItem(o.label, shortcut = o.note, enabled = o.enabled, checked = o.current, action = o.pick))
            }
        }
        val maxH = (t.height * 0.7f).toInt()
        t.open(
            KitOverlay(k, Placement.BELOW, anchor = this, matchAnchorWidth = true) {
                add(
                    MenuList(items, active) { i ->
                        t.close(k)
                        items[i].action?.invoke()
                    }.also {
                        it.onDismiss = { t.close(k) }
                        it.maxHeight = maxH
                        it.wheelStep = 20
                    },
                )
            },
        )
    }

    companion object {
        const val H = 22
        const val PAD = 7
        const val CHEVRON = 9
        val STYLE: TypeStyle = Tokens.Type.SMALL
        private val CHEVRON_ICON: KitIcon by lazy { KitIcons["arrow_down"] }
    }
}

/** A square icon button of the bar ([size] px) that can show as [on] (pin, cog). */
internal class BarIcon(private val icon: KitIcon, private val on: Boolean, private val size: Int, action: () -> Unit) : Node() {
    init {
        onClick = action
        width = size
        height = size
    }

    override val radius: Float get() = 7f

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val h = state.hover.value(d.now)
        val fill = if (on) d.color(t.accent, 0.22f + 0.1f * h) else Lerp.color(t.surfaceControl, t.surfaceControlHover, h)
        d.panel(x, y, x + w, y + this.h, radius, fill, if (on) d.color(t.accent, 0.5f) else 0)
        val s = 14f
        d.icon(icon, x + (w - s) / 2f, y + (this.h - s) / 2f, s, if (on) t.accentLight else Lerp.color(t.textSecondary, t.textStrong, h))
    }
}

/** The screen-anchor grid: 3 x 3 cells of [CELL] px, the current anchor a bigger accent dot; a click picks a cell. */
internal class AnchorGrid(private val horizontal: Int, private val vertical: Int, private val pick: (Int, Int) -> Unit) : Node() {
    init {
        width = CELL * 3
        height = CELL * 3
    }

    override val hoverable: Boolean get() = true

    override val pressable: Boolean get() = enabled

    override val radius: Float get() = 5f

    override fun dynamic(now: Long): Boolean = state.hovered

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        if (button != Keys.MOUSE_LEFT) return false
        val ch = ((px - x) / CELL).toInt().coerceIn(0, 2)
        val cv = ((py - y) / CELL).toInt().coerceIn(0, 2)
        pick(ch, cv)
        return false
    }

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        d.panel(x, y, x + w, y + this.h, radius, t.surfaceField, t.borderControl)
        for (cv in 0..2) for (ch in 0..2) {
            val c0 = x + ch * CELL
            val r0 = y + cv * CELL
            val over = state.hovered && d.pointerX >= c0 && d.pointerX < c0 + CELL && d.pointerY >= r0 && d.pointerY < r0 + CELL
            if (over) d.panel(c0 + 1, r0 + 1, c0 + CELL - 1, r0 + CELL - 1, 3f, 0x33FFFFFF)
            val on = ch == horizontal && cv == vertical
            val r = if (on) 3 else 2
            val cx = c0 + CELL / 2
            val cy = r0 + CELL / 2
            d.panel(cx - r, cy - r, cx + r, cy + r, SoulPanel.PILL, if (on) t.accent else t.textDim)
        }
    }

    companion object {
        const val CELL = 14
    }
}
