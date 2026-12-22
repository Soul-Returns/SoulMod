package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.render.PulseDot
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.ceil

/** An [icon] of [size] px in [color] (null: dim text). */
public class IconNode(
    /** The icon. */
    public val icon: KitIcon,
    /** Size in px. */
    public val size: Int,
    /** Color, or null for dim text. */
    public val color: Int?,
    /** Stroke width in the icon's 24-unit box. */
    public val stroke: Float,
) : Node() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(size, size)

    override fun drawSelf(d: KitDraw) {
        d.icon(icon, contentX.toFloat(), contentY.toFloat(), size.toFloat(), color ?: d.theme.textDim, stroke)
    }
}

/** How a [Button] looks. */
public enum class ButtonVariant {
    /** A light wash (the mock's `.btn`). */
    DEFAULT,

    /** Filled with the accent (`.btn.acc`). */
    ACCENT,

    /** No fill until hovered. */
    GHOST,

    /** A square icon button (`.iconbtn`). */
    ICON,
}

/**
 * A button: [label] with an optional [icon] before it, in one of the [ButtonVariant]s. Hover lifts it by a pixel and
 * brightens it, the accent variant gains a ring; disabled buttons are dimmed and inert.
 */
public class Button(
    /** The text (empty for an icon button). */
    public val text: String,
    /** The icon, or null. */
    public val icon: KitIcon?,
    /** The look. */
    public val variant: ButtonVariant,
) : Node() {
    /** For [ButtonVariant.ICON]: the icon turns a quarter on hover (the close button). */
    public var spin: Boolean = false

    /** For [ButtonVariant.ICON]: a control fill and hairline ring at rest, for icon buttons that stand alone over the game. */
    public var filled: Boolean = false

    /** Optional secondary action on right-button release inside this button. An attached context menu takes precedence. */
    public var onRightClick: (() -> Unit)? = null

    override fun acceptsButton(button: Int): Boolean =
        super.acceptsButton(button) || (button == Keys.MOUSE_RIGHT && onRightClick != null && enabled)

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean = button == Keys.MOUSE_RIGHT

    override fun pointerUp(px: Float, py: Float) {
        if (enabled && contains(px, py)) onRightClick?.invoke()
    }

    /** Wrap long action labels to the available width instead of overflowing the control. */
    public var wrap: Boolean = false
    private var lines: List<String>? = null

    init {
        if (text.isNotEmpty()) label = text
    }

    private val isIcon: Boolean get() = variant == ButtonVariant.ICON

    override val radius: Float get() = if (isIcon) Tokens.Radius.ICON_BOX else Tokens.Radius.CONTROL

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        if (isIcon) return size(ICON_BOX, ICON_BOX)
        val inset = PAD_X * 2 + if (icon == null) 0 else if (text.isEmpty()) ICON else ICON + GAP
        val w = ceil(ctx.textWidth(text, STYLE)).toInt() + inset
        if (wrap && w > maxW) {
            val wrapped = Wrap.lines(text, (maxW - inset).coerceAtLeast(1), STYLE, ctx)
            lines = wrapped
            return size(maxW, HEIGHT + lineHeightOf(STYLE) * (wrapped.size - 1).coerceAtLeast(0))
        }
        lines = null
        return size(w, HEIGHT)
    }

    override fun lift(now: Long): Float = if (!enabled || isIcon || variant == ButtonVariant.GHOST) 0f else state.hover.value(now)

    override fun drawScale(now: Long): Float = if (enabled) 1f - 0.03f * state.press.value(now) else 1f

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val h = if (enabled) state.hover.value(d.now) else 0f
        val x1 = x + w
        val y1 = y + this.h
        val textColor: Int
        if (variant == ButtonVariant.ACCENT) {
            if (h > 0.01f) {
                val o = 3
                d.panel(x - o, y - o, x1 + o, y1 + o, SoulPanel.outer(radius, o.toFloat()), 0, d.color(t.accent, 0.25f * h), 3f)
            }
            d.panel(x, y, x1, y1, radius, Lerp.color(t.buttonAccent, t.buttonAccentHover, h))
            textColor = t.textOnAccent
        } else if (variant == ButtonVariant.DEFAULT) {
            d.panel(x, y, x1, y1, radius, Lerp.color(t.surfaceControl, t.surfaceControlHover, h))
            textColor = t.textPrimary
        } else if (isIcon && filled) {
            d.panel(x, y, x1, y1, radius, Lerp.color(t.surfaceWindow, t.surfaceControlHover, h), t.borderWindow)
            textColor = Lerp.color(t.textSecondary, t.textStrong, h)
        } else {
            d.panel(x, y, x1, y1, radius, d.color(t.surfaceIconNeutralHover, h))
            textColor = Lerp.color(t.textDim, t.textStrong, h)
        }
        if (isIcon) {
            val ic = icon ?: return
            val size = ICON_BIG.toFloat()
            val cx = x + w / 2f
            val cy = y + this.h / 2f
            val turn = if (spin) h * 90f else 0f
            if (turn != 0f) {
                val pose = d.g.pose()
                pose.pushMatrix()
                pose.translate(cx, cy)
                pose.rotate(Math.toRadians(turn.toDouble()).toFloat())
                pose.translate(-cx, -cy)
                d.icon(ic, cx - size / 2f, cy - size / 2f, size, textColor)
                pose.popMatrix()
            } else {
                d.icon(ic, cx - size / 2f, cy - size / 2f, size, textColor)
            }
            return
        }
        var cx = x + PAD_X.toFloat()
        val ic = icon
        if (ic != null) {
            d.icon(ic, cx, y + (this.h - ICON) / 2f, ICON.toFloat(), textColor)
            cx += ICON + GAP
        }
        val lh = lineHeightOf(STYLE)
        val wrapped = lines
        if (wrapped == null) {
            d.text(text, cx, y + (this.h - lh) / 2f, STYLE, textColor)
        } else {
            val top = y + (this.h - lh * wrapped.size) / 2f
            for (i in wrapped.indices) d.text(wrapped[i], cx, top + i * lh, STYLE, textColor)
        }
    }

    override fun narration(): String = named(label ?: tooltip, "button") + if (enabled) "" else ", disabled"

    private companion object {
        val STYLE = TypeStyle(11.5f, 600, 0f, false, 14f)
        const val HEIGHT = 28
        const val PAD_X = 12
        const val GAP = 6
        const val ICON = 12
        const val ICON_BOX = 34
        const val ICON_BIG = 15
    }
}

/** A compact 24×13 px switch: the knob rests on the left when off, and slides right onto an accent track when on. */
public class Toggle(
    on: Boolean,
    /** Called with the new value on a click or Enter/Space. */
    public val onChange: (Boolean) -> Unit,
) : Node() {
    private val initial = on

    /** The state a bound switch shows (`toggle(state, …)`); null shows this build's value. */
    internal var source: KitState<Boolean>? = null

    /** Whether it is on: this build's value, or the bound state's current one. */
    public val on: Boolean get() = source?.peek() ?: initial

    init {
        onClick = { onChange(!this.on) }
    }

    override val radius: Float get() = SoulPanel.PILL

    override fun newState(): NodeState = ToggleState(on)

    override fun accepts(state: NodeState): Boolean = state is ToggleState

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(W, H)

    override fun drawSelf(d: KitDraw) {
        val st = state as ToggleState
        val target = if (on) 1f else 0f
        if (st.knob.target != target) st.knob.to(target, Tokens.Motion.QUICK, now = d.now)
        val k = st.knob.value(d.now)
        val h = if (enabled) st.hover.value(d.now) else 0f
        val p = if (enabled) st.press.value(d.now) else 0f
        val t = d.theme
        val tx = contentX
        val ty = contentY + (contentH - H) / 2
        val off = Lerp.color(t.surfaceSwitchOff, t.surfaceControlHover, h * 0.6f)
        d.panel(tx, ty, tx + W, ty + H, SoulPanel.PILL, Lerp.color(off, Lerp.color(t.accent, t.accentHover, h), k), Lerp.color(0, 0x33FFFFFF, h))
        val stretch = Math.round(3f * p)
        // Shorten the travel to keep both resting positions anchored while a moving knob is pressed again.
        val kx = tx + INSET + Math.round((W - 2 * INSET - KNOB - stretch) * k)
        d.panel(kx, ty + INSET, kx + KNOB + stretch, ty + INSET + KNOB, SoulPanel.PILL,
            Lerp.color(t.surfaceSwitchKnobOff, 0xFFFFFFFF.toInt(), maxOf(k, h * 0.5f)))
    }

    override fun narration(): String = named(label ?: tooltip, "switch") + (if (on) ", on" else ", off") + if (enabled) "" else ", disabled"

    private companion object {
        const val W = 24
        const val H = 13
        const val INSET = 2
        const val KNOB = H - 2 * INSET
    }
}

/** A [Toggle]'s retained knob position. */
internal class ToggleState(on: Boolean) : NodeState() {
    /** 0 off .. 1 on. */
    public val knob: Tween = Tween(if (on) 1f else 0f)

    override fun running(now: Long): Boolean = super.running(now) || knob.running(now)
}

/** How a [Chip] is drawn. */
public enum class ChipStyle {
    /** Small caps on a wash of its tint (LIVE, 1 REQUEST, NEW). */
    WASH,

    /** A status line: normal case, no wash (Connected). */
    PLAIN,

    /** A status line on a wash (Offline · retrying). */
    STATUS,
}

/** A chip (the mock's `.chip`): a short label in [tint], with an optional pulsing [dot]. */
public class Chip(
    /** The label (upper-cased in the wash style). */
    text: String,
    /** The tint. */
    public val tint: Int,
    /** Whether a pulsing dot leads. */
    public val dot: Boolean,
    /** The look. */
    public val style: ChipStyle,
) : Node() {
    /** The label as drawn. */
    public val text: String = if (style == ChipStyle.WASH) text.uppercase(java.util.Locale.ROOT) else text

    /** Text color, or null for the tint. */
    public var textColor: Int? = null

    init {
        label = text
    }

    private val type: TypeStyle get() = if (style == ChipStyle.WASH) WASH_TYPE else STATUS_TYPE

    private val padX: Int get() = if (style == ChipStyle.PLAIN) 0 else 7

    override val radius: Float get() = SoulPanel.PILL

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        var w = ceil(ctx.textWidth(text, type)).toInt() + padX * 2
        if (dot) w += DOT + GAP
        return size(w, HEIGHT)
    }

    override fun dynamic(now: Long): Boolean = dot && !Motion.reduced

    override fun drawSelf(d: KitDraw) {
        if (style != ChipStyle.PLAIN) d.panel(x, y, x + w, y + h, SoulPanel.PILL, d.color(tint, 0.15f))
        var tx = (x + padX).toFloat()
        if (dot) {
            drawDot(d, tx + DOT / 2f, y + h / 2f, tint, true)
            tx += DOT + GAP
        }
        d.text(text, tx, y + (h - lineHeightOf(type)) / 2f, type, textColor ?: tint)
    }

    private companion object {
        val WASH_TYPE = TypeStyle(9f, 600, 0.08f, true, 11f)
        val STATUS_TYPE = TypeStyle(10f, 600, 0f, false, 12f)
        const val HEIGHT = 18
        const val DOT = 6
        const val GAP = 5
    }
}

/**
 * A chip that is on or off (the mock's filter and option chips): a pill with its label, accent-washed and ringed while
 * [on], a control fill while off. A click, Enter or Space calls [onChange] with the flipped value; a group of them is a
 * multi-choice (each flips) or a filter (the caller turns the others off).
 *
 * A check or plus leads the label unless a dedicated [icon] is supplied. Optional: a dim [note] after the label
 * (who else holds a place), and [marked], an accent ring on an off chip that singles it out (the place you are in).
 */
public class ChoiceChip(
    /** The label. */
    public val text: String,
    /** Whether it is on. */
    public val on: Boolean,
    /** Called with the new value. */
    public val onChange: (Boolean) -> Unit,
) : Node() {
    /** The leading icon, or null to show a check while on and a plus while off. */
    public var icon: KitIcon? = null

    /** A small dim text after the label, or null. */
    public var note: String? = null

    /** Rings the chip in the accent even while off. */
    public var marked: Boolean = false

    init {
        label = text
        onClick = { onChange(!on) }
    }

    override val radius: Float get() = SoulPanel.PILL

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        var w = ctx.textWidth(text, STYLE) + ICON + GAP
        note?.let { w += GAP + ctx.textWidth(it, NOTE) }
        return size(ceil(w).toInt() + PAD_X * 2, HEIGHT)
    }

    override fun drawScale(now: Long): Float = if (enabled) 1f - 0.03f * state.press.value(now) else 1f

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val h = if (enabled) state.hover.value(d.now) else 0f
        val fill: Int
        val ring: Int
        val color: Int
        if (on) {
            fill = d.color(t.accent, 0.18f + 0.06f * h)
            ring = d.color(t.accent, if (marked) 1f else 0.5f)
            color = t.accentLight
        } else {
            fill = Lerp.color(t.surfaceControl, t.surfaceControlHover, h)
            ring = if (marked) t.accent else t.borderControl
            color = Lerp.color(t.textSecondary, t.textStrong, h)
        }
        d.panel(x, y, x + w, y + this.h, SoulPanel.PILL, fill, ring)
        val ix = x + PAD_X.toFloat()
        val mark = icon ?: if (on) CHECK else PLUS
        d.icon(mark, ix, y + (this.h - ICON) / 2f, ICON.toFloat(), color)
        val tx = ix + ICON + GAP
        d.text(text, tx, y + (this.h - lineHeightOf(STYLE)) / 2f, STYLE, color)
        note?.let { d.text(it, tx + d.textWidth(text, STYLE) + GAP, y + (this.h - lineHeightOf(NOTE)) / 2f, NOTE, t.textDim) }
    }

    override fun narration(): String =
        named(text, "toggle chip") + (note?.let { ", $it" } ?: "") + (if (on) ", on" else ", off") + if (enabled) "" else ", disabled"

    private companion object {
        val STYLE = TypeStyle(10.5f, 600, 0f, false, 13f)
        val NOTE = TypeStyle(9.5f, 400, 0f, false, 12f)
        val CHECK: KitIcon by lazy { KitIcons["check"] }
        val PLUS: KitIcon by lazy { KitIcons["plus"] }
        const val HEIGHT = 22
        const val PAD_X = 10
        const val ICON = 11
        const val GAP = 4
    }
}

/** A [ChoiceChip]: [text], lit while [on]; [icon] replaces the default check/plus and [note] trails the label. */
public fun KitBuilder.choiceChip(text: String, on: Boolean, icon: KitIcon? = null, note: String? = null, onChange: (Boolean) -> Unit): ChoiceChip =
    add(ChoiceChip(text, on, onChange).also { it.icon = icon; it.note = note })

/** A pulsing dot (the mock's `.dot`) at ([cx], [cy]) in [tint]. */
internal fun drawDot(d: KitDraw, cx: Float, cy: Float, tint: Int, pulse: Boolean) {
    val phase = if (pulse && !Motion.reduced) Motion.loop(Tokens.Motion.PULSE.toLong(), d.now) else -1f
    PulseDot.draw(d.g, cx, cy, 3f, d.color(tint), phase)
}

/** A status dot (6 px) in [tint], pulsing unless [pulse] is false or motion is reduced. */
public class Dot(
    /** The tint. */
    public val tint: Int,
    /** Whether it pulses. */
    public val pulse: Boolean,
) : Node() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(6, 6)

    override fun dynamic(now: Long): Boolean = pulse && !Motion.reduced

    override fun drawSelf(d: KitDraw): Unit = drawDot(d, x + w / 2f, y + h / 2f, tint, pulse)
}

/** A count badge (the mock's `.bdg` solid, `.cnt` washed); pops in when its screen opens. */
public class Badge(
    /** The count. */
    public val count: Int,
    /** The tint. */
    public val tint: Int,
    /** Solid fill (dark text) or wash (tinted text). */
    public val solid: Boolean,
) : Node() {
    private val text = count.toString()

    init {
        label = text
        enter = Enter.POP
    }

    override val radius: Float get() = SoulPanel.PILL

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long =
        size(maxOf(SIZE, ceil(ctx.textWidth(text, TYPE)).toInt() + 10), SIZE)

    override fun drawSelf(d: KitDraw) {
        d.panel(x, y, x + w, y + h, SoulPanel.PILL, if (solid) tint else d.color(tint, 0.16f))
        val tw = d.textWidth(text, TYPE)
        d.text(text, x + (w - tw) / 2f, y + (h - lineHeightOf(TYPE)) / 2f, TYPE, if (solid) d.theme.textOnBadge else tint)
    }

    private companion object {
        val TYPE = TypeStyle(10.5f, 600, 0f, false, 13f)
        const val SIZE = 18
    }
}

/** A keycap (the mock's `kbd`). */
public class Kbd(
    /** The key text. */
    public val text: String,
) : Node() {
    override val radius: Float get() = Tokens.Radius.KBD

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(ceil(ctx.textWidth(text, TYPE)).toInt() + 10, 14)

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        d.panel(x, y, x + w, y + h, Tokens.Radius.KBD, t.surfaceKbd, t.borderControl)
        d.text(text, x + 5f, y + (h - lineHeightOf(TYPE)) / 2f, TYPE, t.textSecondary)
    }

    private companion object {
        val TYPE = TypeStyle(9.5f, 600, 0f, false, 12f)
    }
}

/** The kinds of [SurfaceBox]. */
public enum class SurfaceStyle {
    /** The glass window (`.win`): translucent dark, hairline ring, top highlight, deep shadow, radius 16. */
    WINDOW,

    /** A plain tile surface, no interaction (radius 12). */
    TILE,

    /** A field-like inset (`.fake`, radius 8). */
    FIELD,

    /** An opaque popup (`.pal`, radius 14). */
    POPUP,
}

/** A column of children on a [SurfaceStyle] surface. */
public class SurfaceBox(
    /** The surface. */
    public val style: SurfaceStyle,
    gap: Int,
) : Flex(false, gap) {
    override val radius: Float
        get() = if (style == SurfaceStyle.WINDOW) Tokens.Radius.WINDOW else if (style == SurfaceStyle.TILE) Tokens.Radius.TILE else if (style == SurfaceStyle.FIELD) Tokens.Radius.CONTROL else 14f

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val x1 = x + w
        val y1 = y + h
        if (style == SurfaceStyle.WINDOW) {
            d.shadow(x, y, x1, y1, radius, Tokens.Shadow.WINDOW)
            d.surface(x, y, x1, y1, radius, t.surfaceWindow, t.borderWindow, t.borderWindowHighlight)
        } else if (style == SurfaceStyle.TILE) {
            d.surface(x, y, x1, y1, radius, t.surfaceTile, t.borderTile)
        } else if (style == SurfaceStyle.FIELD) {
            d.surface(x, y, x1, y1, radius, t.surfaceField, t.borderWindow)
        } else {
            d.shadow(x, y, x1, y1, radius, Tokens.Shadow.POPUP)
            d.surface(x, y, x1, y1, radius, t.surfacePopup, POPUP_RING)
        }
    }

    private companion object {
        const val POPUP_RING = 0x17FFFFFF
    }
}

/** When a [CustomNode] draws. */
public enum class Redraw {
    /** Once; the output is replayed until the tree rebuilds or lays out again (static content). */
    ON_CHANGE,

    /** Every frame (the draw reads the time or the pointer). */
    EVERY_FRAME,
}

/** A leaf that draws itself with [draw], as often as [redraw] says. */
public class CustomNode(
    /** When [draw] runs. */
    public val redraw: Redraw,
    private val draw: (KitDraw, Node) -> Unit,
) : Node() {
    override fun dynamic(now: Long): Boolean = redraw == Redraw.EVERY_FRAME

    override fun drawSelf(d: KitDraw): Unit = draw(d, this)
}

/**
 * A row (or column) of children on a plain rounded background: [fill] and [ring], turning [hoverFill]/[hoverRing] with
 * an outer [halo] ring while hovered (the mock's search pill). Clickable when given an action.
 */
public class Box(
    horizontal: Boolean,
    gap: Int,
    /** Corner radius. */
    public val boxRadius: Float,
    /** Fill. */
    public val fill: Int,
    /** Hairline ring. */
    public val ring: Int = 0,
    /** Fill while hovered (0: same as [fill]). */
    public val hoverFill: Int = 0,
    /** Ring while hovered (0: same as [ring]). */
    public val hoverRing: Int = 0,
    /** A 3 px ring outside while hovered (0: none). */
    public val halo: Int = 0,
) : Flex(horizontal, gap) {
    override val radius: Float get() = boxRadius

    override val hoverable: Boolean get() = super.hoverable || hoverFill != 0 || hoverRing != 0 || halo != 0

    override fun drawSelf(d: KitDraw) {
        val h = state.hover.value(d.now)
        val f = if (hoverFill != 0) Lerp.color(fill, hoverFill, h) else fill
        val r = if (hoverRing != 0) Lerp.color(ring, hoverRing, h) else ring
        if (halo != 0 && h > 0.01f) {
            d.panel(x - 3, y - 3, x + w + 3, y + this.h + 3, SoulPanel.outer(boxRadius, 3f), 0, d.color(halo, h), 3f)
        }
        d.panel(x, y, x + w, y + this.h, boxRadius, f, r)
    }
}

/** The icon named [name] in SoulKit's set (fails for an unknown name). */
public fun icon(name: String): KitIcon = KitIcons[name]
