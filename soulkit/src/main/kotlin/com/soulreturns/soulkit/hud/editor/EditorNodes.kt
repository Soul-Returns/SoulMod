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

    internal override fun occludes(px: Float, py: Float): Boolean = contains(px, py)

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
    /** Belongs to the editor preferences rather than the selection. */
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
        label = spec.id.substringBefore(':').replaceFirstChar { it.uppercase() }
        validator = { if (EditorMath.parse(it) == null) "Enter a number" else null }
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
        refreshProblem()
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
        if (EditorMath.parse(typed) != null) screen.commitField(this)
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
        const val H = 26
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

/** One individually focusable point of the screen anchor grid. */
internal class AnchorPoint(h: Int, v: Int, private val selected: Boolean, pick: () -> Unit) : Node() {
    init {
        width = 24
        height = 22
        val point = nameAt(h, v)
        label = "Anchor: $point"
        tooltip = point
        onClick = pick
    }

    override val radius: Float get() = 5f

    override fun narration(): String = named(label, "button") + if (selected) ", selected" else ""

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val hover = state.hover.value(d.now)
        val fill = if (selected) d.color(t.accent, 0.24f + 0.08f * hover) else d.color(t.surfaceControlHover, hover)
        d.panel(x, y, x + w, y + h, radius, fill)
        if (selected) d.icon(KitIcons["target"], x + 4.5f, y + 3.5f, 15f, t.accentLight)
        else d.panel(x + 10, y + 9, x + 14, y + 13, SoulPanel.PILL, t.textSecondary)
    }

    companion object {
        private val ROWS = arrayOf("Top", "Middle", "Bottom")
        private val COLUMNS = arrayOf("left", "center", "right")

        fun nameAt(h: Int, v: Int): String = if (h == 1 && v == 1) "Center" else "${ROWS[v]} ${COLUMNS[h]}"
    }
}
