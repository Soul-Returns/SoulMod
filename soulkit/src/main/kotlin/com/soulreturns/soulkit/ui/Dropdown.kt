package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.ceil

/** One choice of a [Dropdown]: the [value] it stands for, its [label], an optional [icon]; a disabled one shows but cannot be picked. */
public class DropdownOption<T>(
    /** The value picked with it. */
    public val value: T,
    /** The text shown. */
    public val label: String,
    /** An icon before the text, or null. */
    public val icon: KitIcon? = null,
    /** Whether it can be picked. */
    public val enabled: Boolean = true,
)

/**
 * A select: a control showing the current [value]'s label and a chevron, ellipsizing the label when space is limited.
 * A click, Enter, Space, Up or Down opens the options below it (above it when there is no room below), with the same
 * gap on either side. When neither side fits the full list, it uses the roomier side and shrinks to that room, scrolling
 * rather than covering the trigger. It matches or exceeds the control's width where space permits, scrolling past [maxListHeight] with the
 * current value in view and checked. In the list: hover or arrows move, Home/End, type-ahead
 * (letters typed within 700 ms), Enter picks, Esc closes. Typing letters on the closed control picks the next option
 * starting with them. Picking calls [onChange]; the caller stores the value.
 */
public class Dropdown<T>(
    /** The current value. */
    public val value: T,
    /** The choices. */
    public val options: List<DropdownOption<T>>,
    /** Called with the picked value. */
    public val onChange: (T) -> Unit,
) : Node() {
    /** Text shown when [value] is none of the options. */
    public var placeholder: String = "Select…"

    /** Largest height of the open list in px; it scrolls beyond. */
    public var maxListHeight: Int = 260

    /** Draws the control as open without a list (a gallery's states row). */
    public var showOpen: Boolean = false

    private val selected = options.indexOfFirst { it.value == value }
    private val hasIcons = options.any { it.icon != null }
    private val chrome = PAD_X * 2 + GAP + CHEVRON + if (hasIcons) ICON + GAP else 0

    init {
        shrink = true
        onClick = { openList() }
    }

    /** The key of this dropdown's list overlay. */
    public val overlayKey: String get() = "dropdown:$path"

    /** Whether the list is open (or [showOpen]). */
    public val isOpen: Boolean
        get() {
            if (showOpen) return true
            val t = tree ?: return false
            val list = t.openOverlays
            for (i in list.indices) if (list[i].key == overlayKey) return true
            return false
        }

    override fun newState(): NodeState = DropdownState()

    override fun accepts(state: NodeState): Boolean = state is DropdownState

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        var widest = ctx.textWidth(placeholder, STYLE)
        for (o in options) widest = maxOf(widest, ctx.textWidth(o.label, STYLE))
        val natural = maxOf(MIN_W, ceil(widest).toInt() + chrome)
        return size(minOf(natural, maxW).coerceAtLeast(minContentWidth(natural, ctx)), HEIGHT)
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = chrome + ceil(ctx.textWidth("…", STYLE)).toInt()

    override fun lift(now: Long): Float = 0f

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val st = state as DropdownState
        val openNow = if (isOpen) 1f else 0f
        if (st.open.target != openNow) st.open.to(openNow, Tokens.Motion.QUICK, now = d.now)
        val o = st.open.value(d.now)
        val h = if (enabled) maxOf(state.hover.value(d.now), o) else 0f
        val x1 = x + w
        val y1 = y + this.h
        if (o > 0.01f) {
            val g = 3
            d.panel(x - g, y - g, x1 + g, y1 + g, radius + g, 0, d.color(t.accent, 0.22f * o), 3f)
        }
        d.panel(x, y, x1, y1, radius, Lerp.color(t.surfaceControl, t.surfaceControlHover, h), Lerp.color(t.borderControl, (t.accent and 0xFFFFFF) or OPEN_RING, o))
        var cx = (x + PAD_X).toFloat()
        val opt = if (selected >= 0) options[selected] else null
        val ic = opt?.icon
        if (ic != null) d.icon(ic, cx, y + (this.h - ICON) / 2f, ICON.toFloat(), t.textSecondary)
        if (hasIcons) cx += ICON + GAP
        val text = opt?.label ?: placeholder
        val room = (x1 - PAD_X - CHEVRON - GAP - cx).toInt()
        val shown = if (d.textWidth(text, STYLE) <= room + 0.5f) text else Wrap.ellipsize(text, room, STYLE, KitText.metrics)
        d.text(shown, cx, y + (this.h - lineHeightOf(STYLE)) / 2f, STYLE, if (opt != null) t.textPrimary else t.textDim)
        // The chevron points down, and turns up while the list is open.
        val chx = x1 - PAD_X - CHEVRON / 2f
        val chy = y + this.h / 2f
        val pose = d.g.pose()
        pose.pushMatrix()
        pose.translate(chx, chy)
        pose.rotate(Math.toRadians(90.0 - 180.0 * o).toFloat())
        pose.translate(-chx, -chy)
        d.icon(CHEVRON_ICON, chx - CHEVRON / 2f, chy - CHEVRON / 2f, CHEVRON.toFloat(), Lerp.color(t.textDim, t.textStrong, h), 2f)
        pose.popMatrix()
    }

    override fun key(key: Int, modifiers: Int): Boolean {
        if (key == Keys.DOWN || key == Keys.UP) {
            openList()
            return true
        }
        return false
    }

    override fun char(codepoint: Int): Boolean {
        val st = state as DropdownState
        val i = st.typeAhead.type(codepoint, Motion.now(), options.size, selected, { options[it].label }, { options[it].enabled })
        if (i >= 0 && i != selected) onChange(options[i].value)
        return i >= 0
    }

    override val takesText: Boolean get() = enabled

    override fun narration(): String {
        val v = if (selected >= 0) options[selected].label else placeholder
        return (label?.let { "$it, " } ?: "") + "dropdown, " + v
    }

    /** Opens the list under the control (its first option active when nothing is selected and the keyboard opened it). */
    public fun openList() {
        val t = tree ?: return
        if (!enabled || options.isEmpty()) return
        (state as DropdownState).typeAhead.reset()
        val key = overlayKey
        val sel = selected
        val items = ArrayList<MenuItem>(options.size)
        for (i in options.indices) items.add(MenuItem(options[i].label, options[i].icon, enabled = options[i].enabled, checked = i == sel))
        val active = if (sel >= 0) sel else if (t.focusVisible) MenuNav.first(items.size) { items[it].selectable } else -1
        val change = onChange
        val opts = options
        val maxH = maxListHeight
        t.open(
            KitOverlay(key, Placement.BELOW, anchor = this, matchAnchorWidth = true, gap = LIST_GAP) {
                add(
                    MenuList(items, active) { i ->
                        t.close(key)
                        if (i != sel) change(opts[i].value)
                    }.also {
                        it.onDismiss = { t.close(key) }
                        it.maxHeight = maxH
                        it.label = label
                    },
                )
            },
        )
    }

    private companion object {
        val STYLE = TypeStyle(11.5f, 400, 0f, false, 14.5f)
        val CHEVRON_ICON by lazy { icon("right") }
        const val HEIGHT = 28
        const val LIST_GAP = 4
        const val PAD_X = 10
        const val OPEN_RING = 0x99000000.toInt()
        const val GAP = 8
        const val ICON = 14
        const val CHEVRON = 12
        const val MIN_W = 120
    }
}

/** A [Dropdown]'s open/closed transition (the chevron's turn, the ring) and its closed type-ahead. */
internal class DropdownState : NodeState() {
    /** 0 closed .. 1 open. */
    public val open: Tween = Tween(0f)

    internal val typeAhead = TypeAhead()

    override fun running(now: Long): Boolean = super.running(now) || open.running(now)
}

/** A dropdown (select) showing [value] among [options]; picking one calls [onChange]. [label] is its narration. */
public fun <T> KitBuilder.dropdown(value: T, options: List<DropdownOption<T>>, label: String, onChange: (T) -> Unit): Dropdown<T> =
    add(Dropdown(value, options, onChange).also { it.label = label })

/** A dropdown of plain strings. */
@JvmName("dropdownOfStrings")
public fun KitBuilder.dropdown(value: String, options: List<String>, label: String, onChange: (String) -> Unit): Dropdown<String> =
    dropdown(value, options.map { DropdownOption(it, it) }, label, onChange)
