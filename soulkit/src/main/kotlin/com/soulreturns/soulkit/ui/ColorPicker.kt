package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.color.ChromaColor
import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.render.ShapeRenderState
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import net.minecraft.client.gui.navigation.ScreenRectangle
import org.joml.Matrix3x2f
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Color math for the color picker: HSV and RGB, hex text (pure). Hue, saturation and value are 0..1. */
public object KitColor {
    /** The ARGB color of hue [h] (any real; only its fraction counts), saturation [s] and value [v], with [alpha] 0..255. */
    public fun hsv(h: Float, s: Float, v: Float, alpha: Int = 255): Int {
        val hh = (h - floor(h)) * 6f
        val i = hh.toInt().coerceIn(0, 5)
        val f = hh - i
        val sat = s.coerceIn(0f, 1f)
        val value = v.coerceIn(0f, 1f)
        val p = value * (1f - sat)
        val q = value * (1f - sat * f)
        val t = value * (1f - sat * (1f - f))
        val r: Float
        val g: Float
        val b: Float
        if (i == 0) { r = value; g = t; b = p } else if (i == 1) { r = q; g = value; b = p } else if (i == 2) { r = p; g = value; b = t }
        else if (i == 3) { r = p; g = q; b = value } else if (i == 4) { r = t; g = p; b = value } else { r = value; g = p; b = q }
        return ((alpha and 0xFF) shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }

    private fun ch(v: Float): Int = (v * 255f).roundToInt().coerceIn(0, 255)

    /** Hue, saturation and value of [argb] into [out] (0, 1, 2); a gray has hue 0, black saturation 0. */
    public fun toHsv(argb: Int, out: FloatArray = FloatArray(3)): FloatArray {
        val r = (argb shr 16 and 0xFF) / 255f
        val g = (argb shr 8 and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val d = max - min
        var h = if (d == 0f) 0f else if (max == r) ((g - b) / d) % 6f else if (max == g) (b - r) / d + 2f else (r - g) / d + 4f
        h /= 6f
        if (h < 0f) h += 1f
        out[0] = h
        out[1] = if (max == 0f) 0f else d / max
        out[2] = max
        return out
    }

    /**
     * Hex text as ARGB: `#RGB`, `#RRGGBB` (opaque) or `#AARRGGBB`, the `#` optional, any case, surrounding spaces
     * ignored. Null for anything else.
     */
    public fun parseHex(text: String): Int? {
        var t = text.trim()
        if (t.startsWith('#')) t = t.substring(1)
        for (c in t) if (c !in '0'..'9' && c !in 'a'..'f' && c !in 'A'..'F') return null
        return if (t.length == 3) {
            val r = Character.digit(t[0], 16) * 17
            val g = Character.digit(t[1], 16) * 17
            val b = Character.digit(t[2], 16) * 17
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        } else if (t.length == 6) {
            (0xFF shl 24) or t.toInt(16)
        } else if (t.length == 8) {
            t.toLong(16).toInt()
        } else {
            null
        }
    }

    /** [argb] as `#RRGGBB`, or `#AARRGGBB` with [alpha]; upper case. */
    public fun hex(argb: Int, alpha: Boolean = (argb ushr 24) != 0xFF): String =
        if (alpha) String.format(Locale.ROOT, "#%08X", argb) else String.format(Locale.ROOT, "#%06X", argb and 0xFFFFFF)
}

/**
 * The picker's working color: hue, saturation, value and alpha, kept across rebuilds so dragging to black or gray does
 * not lose the hue. A value from outside that is not the one the picker last reported replaces it.
 */
internal class ColorPanelState : NodeState() {
    /** Hue 0..1. */
    public var hue: Float = 0f
        internal set

    /** Saturation 0..1. */
    public var saturation: Float = 0f
        internal set

    /** Value (brightness) 0..1. */
    public var brightness: Float = 0f
        internal set

    /** Alpha 0..1. */
    public var alpha: Float = 1f
        internal set

    internal val degrees: Int get() = (hue * 360f).roundToInt().coerceAtMost(359)
    internal val opacity: Int get() = (alpha * 100f).roundToInt()
    internal var warned = false
    internal var last: Long = Long.MIN_VALUE
    private val scratch = FloatArray(3)

    internal fun load(argb: Int) {
        val hsv = KitColor.toHsv(argb, scratch)
        // Gray carries no hue, and black no saturation. Keep the last meaningful coordinates.
        if (hsv[1] > 0f) hue = hsv[0]
        if (hsv[2] > 0f) saturation = hsv[1]
        brightness = hsv[2]
        alpha = (argb ushr 24) / 255f
        last = argb.toLong()
        warned = false
    }
}

/**
 * The color picker's panel (the popover of a [ColorButton], or inline): a saturation/value square, a hue bar, an
 * optional alpha bar over a checker, a preview, a hex field (`#RRGGBB`, or `#AARRGGBB` with alpha) and a chroma switch.
 * Drag or use arrows (Shift: ten steps). Hex edits apply on Enter or blur; Escape restores the current color.
 * Chroma locks the base color, not opacity. [onChange] hears only changes to the chosen color.
 */
public class ColorPanel(
    /** The color of this build. */
    public val value: ChromaColor,
    /** Called with each new color. */
    public val onChange: (ChromaColor) -> Unit,
    /** Whether opacity is editable. Opaque colors omit alpha in the hex field. */
    public val alpha: Boolean,
    /** Whether the chroma switch shows. */
    public val chroma: Boolean,
) : Flex(false, 7) {
    /** Optional names keyed by preset RGB, shown with the hex in tooltips and narration. */
    public var presetNames: Map<Int, String> = emptyMap()

    internal var field: HexField? = null

    init {
        maxWidth = 200
        alignSelf = Align.START
        shrink = true
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val content = super.measureContent(maxW, maxH, ctx)
        return size(maxW, Size.h(content))
    }

    override fun newState(): NodeState = ColorPanelState()

    override fun accepts(state: NodeState): Boolean = state is ColorPanelState

    private var latest = value
    private var synced = false

    /** The working color, synced with [value]. */
    internal val model: ColorPanelState
        get() {
            val s = state as ColorPanelState
            if (synced) return s
            synced = true
            val argb = if (alpha) value.argb else value.argb or OPAQUE
            if (s.last != argb.toLong()) s.load(argb)
            if (value.chroma) s.warned = false
            return s
        }

    /** The working color as ARGB. */
    internal fun argb(): Int {
        val m = model
        return KitColor.hsv(m.hue, m.saturation, m.brightness, if (alpha) (m.alpha * 255f).roundToInt() else 255)
    }

    /** The color as it would be reported now. */
    internal fun current(): ChromaColor = latest

    /** Reports the working color (and [chromaOn]) and redraws the panel's parts. */
    internal fun commit(chromaOn: Boolean = latest.chroma) {
        val argb = argb()
        model.last = argb.toLong()
        field?.showColor(argb)
        // Moving the hue of a gray or the saturation of black still moves its knob and readout.
        bump(this)
        if (latest.argb == argb && latest.chroma == chromaOn) return
        latest = latest.copy(argb = argb, chroma = chromaOn)
        onChange(latest)
    }

    /** Takes [argb] (typed hex, a preset) as the working color; [chromaOn] keeps or drops chroma (a preset drops it). */
    internal fun setArgb(argb: Int, chromaOn: Boolean = latest.chroma) {
        model.load(if (alpha) argb else argb or OPAQUE)
        commit(chromaOn)
    }

    private fun bump(n: Node) {
        n.drawVersion++
        val kids = n.children
        for (i in kids.indices) bump(kids[i])
    }

    override fun narration(): String = named(label, "Color picker") +
        (if (latest.chroma) ", Chroma, base " else ", ") + KitColor.hex(argb())
}

/** The saturation (across) and value (down) square of a [ColorPanel]. */
internal class SatValPad(private val p: ColorPanel) : Node() {
    init {
        label = "Saturation and brightness"
        padding = Insets.of(5, 0)
    }

    override val focusable: Boolean get() = enabled
    override val pressable: Boolean get() = enabled
    override val hoverable: Boolean get() = true
    override val radius: Float get() = 6f

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(maxW, 70)

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = minOf(natural, 48)

    override fun drawSelf(d: KitDraw) {
        val m = p.model
        val pure = KitColor.hsv(m.hue, 1f, 1f)
        gradient(d, contentX, y, contentW, h, radius) { u, _ -> Lerp.color(WHITE, pure, u) }
        gradient(d, contentX, y, contentW, h, radius) { _, v -> Lerp.color(CLEAR, BLACK, v) }
        val cx = contentX + Math.round(m.saturation * contentW)
        val cy = y + Math.round((1f - m.brightness) * h)
        knob(d, cx, cy, 6, KitColor.hsv(m.hue, m.saturation, m.brightness))
    }

    private fun set(px: Float, py: Float) {
        val m = p.model
        m.saturation = ((px - contentX) / contentW.coerceAtLeast(1)).coerceIn(0f, 1f)
        m.brightness = 1f - ((py - y) / h.coerceAtLeast(1)).coerceIn(0f, 1f)
        p.commit()
    }

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        set(px, py)
        return true
    }

    override fun pointerDrag(px: Float, py: Float): Unit = set(px, py)

    override fun key(key: Int, modifiers: Int): Boolean {
        val step = if (modifiers and Keys.SHIFT != 0) 0.1f else 0.01f
        val m = p.model
        if (key == Keys.LEFT || key == Keys.RIGHT) {
            m.saturation = (m.saturation + if (key == Keys.RIGHT) step else -step).coerceIn(0f, 1f)
        } else if (key == Keys.UP || key == Keys.DOWN) {
            m.brightness = (m.brightness + if (key == Keys.UP) step else -step).coerceIn(0f, 1f)
        } else {
            return false
        }
        p.commit()
        return true
    }

    override fun narration(): String {
        val m = p.model
        return "Saturation ${Math.round(m.saturation * 100)}%, brightness ${Math.round(m.brightness * 100)}%" +
            if (enabled) "" else ", disabled"
    }
}

/** A horizontal bar of a [ColorPanel]: the hue rainbow, or the alpha ramp over a checker. */
internal class ColorBar(private val p: ColorPanel, private val alphaBar: Boolean) : Node() {
    init {
        label = if (alphaBar) "Opacity" else "Hue"
    }

    override val focusable: Boolean get() = enabled
    override val pressable: Boolean get() = enabled
    override val hoverable: Boolean get() = true
    override val radius: Float get() = SoulPanel.PILL

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(maxW, 20)

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = minOf(natural, 28)

    override fun drawSelf(d: KitDraw) {
        val m = p.model
        val top = y + (h - 8) / 2
        val fill: Int
        if (alphaBar) {
            checker(d, x, top, x + w, top + 8, 4, 4f)
            fill = KitColor.hsv(m.hue, m.saturation, m.brightness)
            gradient(d, x, top, w, 8, 4f) { u, _ -> Lerp.color(fill and 0xFFFFFF, fill, u) }
        } else {
            fill = KitColor.hsv(m.hue, 1f, 1f)
            gradient(d, x, top, w, 8, 4f, stops = 6) { u, _ -> KitColor.hsv(u, 1f, 1f) }
        }
        val f = if (alphaBar) m.alpha else m.degrees / 359f
        knob(d, x + Math.round(f * w), y + h / 2, 6, fill)
    }

    private val maximum: Int get() = if (alphaBar) 100 else 359
    private val amount: Int get() = if (alphaBar) p.model.opacity else p.model.degrees

    private fun update(value: Int) {
        val next = value.coerceIn(0, maximum)
        if (alphaBar) p.model.alpha = next / 100f else p.model.hue = next / 360f
        p.commit()
    }

    private fun set(px: Float) = update(((px - x) / w.coerceAtLeast(1) * maximum).roundToInt())

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        set(px)
        return true
    }

    override fun pointerDrag(px: Float, py: Float): Unit = set(px)

    override fun key(key: Int, modifiers: Int): Boolean {
        val step = if (modifiers and Keys.SHIFT != 0) 10 else 1
        if (key == Keys.LEFT || key == Keys.DOWN) update(amount - step)
        else if (key == Keys.RIGHT || key == Keys.UP) update(amount + step)
        else if (key == Keys.HOME) update(0)
        else if (key == Keys.END) update(maximum)
        else return false
        return true
    }

    override fun narration(): String = named(label, "slider") + ", $amount" +
        (if (alphaBar) "%" else " degrees") + if (enabled) "" else ", disabled"
}

/** The preview of a [ColorPanel]'s color: a chroma color moves through the rainbow. */
internal class ColorPreview(private val p: ColorPanel) : Node() {
    init {
        width = 18
        height = 18
    }

    override val radius: Float get() = Tokens.Radius.CONTROL

    override fun drawSelf(d: KitDraw) {
        swatch(d, x, y, x + w, y + h, 5f, p.current())
    }
}

/** Commits complete drafts only: three and six digits can also be prefixes of a longer color. */
internal class HexField(private val p: ColorPanel) : TextField(KitColor.hex(if (p.alpha) p.value.argb else p.value.argb or OPAQUE), {}) {
    private var canonical = value
    private var shown = if (p.alpha) p.value.argb else p.value.argb or OPAQUE

    init {
        // Keep excess input invalid instead of truncating a paste into a different, valid color.
        maxLength = 16
        clearable = false
        label = if (p.value.chroma) "Base color · Chroma is on" else "Hex color"
        if (!p.value.chroma) hint = if (p.alpha) "RGB or AARRGGBB (alpha first)" else "RGB or RRGGBB (opaque)"
    }

    internal fun showColor(argb: Int) {
        if (shown != argb) {
            val draft = model.text != canonical
            shown = argb
            canonical = KitColor.hex(argb)
            if (!draft) {
                model.reset(canonical)
                return
            }
        }
        if (model.text != canonical || p.model.warned) recover()
    }

    override fun edited(text: String) {
        if (text == canonical) p.model.warned = false
    }

    override fun problem(text: String): String? =
        if (p.model.warned && KitColor.parseHex(text) == null) "Enter 3, 6, or 8 hex digits." else null

    override fun recoveryLabel(): String = "Use current"

    override fun recover() {
        p.model.warned = false
        model.reset(canonical)
        refreshProblem()
    }

    private fun commitDraft() {
        if (!enabled || model.text == canonical) return
        val argb = KitColor.parseHex(model.text)
        if (argb == null) {
            p.model.warned = true
            refreshProblem()
        } else {
            p.setArgb(argb)
        }
    }

    override fun blurred(): Unit = commitDraft()

    override fun submitted(): Boolean {
        commitDraft()
        return true
    }

    override val capturesKeys: Boolean get() = enabled && model.text != canonical

    override fun key(key: Int, modifiers: Int): Boolean {
        if (key != Keys.ESCAPE || !capturesKeys) return super.key(key, modifiers)
        recover()
        return true
    }
}

/**
 * A color button (a swatch and the hex): a click opens the picker below it in a popover ([ColorPanel]); Esc or a click
 * outside closes it. [color] flows in, [onChange] hears each change made in the popover.
 */
public class ColorButton(
    /** The color of this build. */
    public val color: ChromaColor,
    /** Called with each new color. */
    public val onChange: (ChromaColor) -> Unit,
    /** Whether the picker edits alpha. */
    public val alpha: Boolean,
    /** Whether the picker offers chroma. */
    public val allowChroma: Boolean,
) : Node() {
    /** A line under the picker's chroma switch while chroma is on (where its speed is set), or null. */
    public var note: String? = null
        internal set

    /** Quick colors (RGB) the picker offers as swatches above its square; empty for none. */
    public var presets: List<Int> = emptyList()
        internal set

    /** Optional names keyed by preset RGB, shown with the hex in tooltips and narration. */
    public var presetNames: Map<Int, String> = emptyMap()

    /**
     * Shown dim instead of the hex while the color is not set and something else decides it ("Default", "Inherited");
     * the swatch then shows [color], the one in effect (fully transparent draws the checker: no color at all). Null for
     * a set color.
     */
    public var placeholder: String? = null
        internal set

    private val formatted = if (color.chroma) "Chroma" else KitColor.hex(if (alpha) color.argb else color.argb or OPAQUE)
    private val text: String get() = placeholder ?: formatted

    init {
        onClick = { toggleOpen() }
    }

    override val radius: Float get() = Tokens.Radius.CONTROL

    private val overlayKey: String get() = "soulkit-color" + path

    /** Whether this button's popover is open. */
    public val isOpen: Boolean
        get() {
            val t = tree ?: return false
            val list = t.openOverlays
            for (i in list.indices) if (list[i].key == overlayKey) return true
            return false
        }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long =
        size(PAD + SW + GAP + ceil(ctx.textWidth(text, STYLE)).toInt() + GAP + ARROW + PAD, H)

    override fun lift(now: Long): Float = if (enabled) state.hover.value(now) * 0.5f else 0f

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val hov = if (enabled) state.hover.value(d.now) else 0f
        val open = isOpen || forced?.press == true
        val ring = if (open) t.accent else Lerp.color(t.borderControl, t.surfaceControlHover, hov)
        d.panel(x, y, x + w, y + h, radius, Lerp.color(t.surfaceControl, t.surfaceControlHover, hov), ring)
        val sy = y + (h - SW) / 2
        swatch(d, x + PAD, sy, x + PAD + SW, sy + SW, 5f, color)
        val tx = x + PAD + SW + GAP
        d.text(text, tx.toFloat(), y + (h - lineHeightOf(STYLE)) / 2f, STYLE, if (placeholder != null) t.textDim else t.textPrimary)
        d.icon(if (open) UP else DOWN, (x + w - PAD - ARROW).toFloat(), y + (h - ARROW) / 2f, ARROW.toFloat(), if (open) t.accentLight else t.textDim)
    }

    /** Opens the popover, or closes it when open. */
    public fun toggleOpen() {
        val t = tree ?: return
        val key = overlayKey
        if (isOpen) {
            t.close(key)
            return
        }
        if (!enabled) return
        val live = state(color)
        val report = onChange
        val names = presetNames
        t.open(
            KitOverlay(key, Placement.BELOW, anchor = this) {
                surface(SurfaceStyle.POPUP) {
                    scroll {
                        colorPanel(live.value, alpha, allowChroma, note, presets) {
                            live.value = it
                            report(it)
                        }.limits(maxW = 260).presetNames = names
                    }.pad(5, 5, 10, 5).grow()
                }.pad(5).limits(maxW = (t.width - 2 * Anchoring.MARGIN).coerceAtLeast(0))
            },
        )
    }

    override fun narration(): String = named(label ?: "Color", "color button") + ", " + text +
        if (!enabled) ", disabled" else if (isOpen) ", expanded" else ", collapsed"

    private companion object {
        val STYLE = TypeStyle(11f, 600, 0f, false, 14f)
        const val H = 30
        const val PAD = 6
        const val SW = 18
        const val GAP = 8
        const val ARROW = 10
        val UP: KitIcon by lazy { KitIcons["arrow_up"] }
        val DOWN: KitIcon by lazy { KitIcons["arrow_down"] }
    }
}

/** Whether a palette has played its entrance. */
internal class PopState : NodeState() {
    var appeared = false
}

// ---------------------------------------------------------------- drawing helpers

/** One batch of vertical strips, split at gradient stops and along the arcs of the rounded ends. */
private inline fun gradient(d: KitDraw, x: Int, y: Int, w: Int, h: Int, radius: Float, stops: Int = 1, color: (Float, Float) -> Int) {
    if (w <= 0 || h <= 0) return
    val r = minOf(radius, w / (2f * stops), h / 2f)
    val end = ARC.lastIndex
    val strips = 2 * end + stops
    val count = strips * 4
    val xs = FloatArray(count)
    val ys = FloatArray(count)
    val cs = IntArray(count)
    for (i in 0..strips) {
        val arc = minOf(i, strips - i, end)
        val dx = if (i <= end) r * ARC[arc] else if (i >= strips - end) w - r * ARC[arc] else w * (i - end).toFloat() / stops
        val dy = r * ARC[end - arc]
        val top = d.color(color(dx / w, dy / h))
        val bottom = d.color(color(dx / w, 1f - dy / h))
        val j = i * 4
        if (i > 0) {
            xs[j - 2] = x + dx; ys[j - 2] = y + h - dy; cs[j - 2] = bottom
            xs[j - 1] = x + dx; ys[j - 1] = y + dy; cs[j - 1] = top
        }
        if (i < strips) {
            xs[j] = x + dx; ys[j] = y + dy; cs[j] = top
            xs[j + 1] = x + dx; ys[j + 1] = y + h - dy; cs[j + 1] = bottom
        }
    }
    val pose = Matrix3x2f(d.g.pose())
    val bounds = ScreenRectangle(x, y, w, h).transformMaxBounds(pose)
    d.g.guiRenderState.addGuiElement(ShapeRenderState(pose, xs, ys, cs, count, bounds, scissor = d.scissor))
}

private val ARC = FloatArray(7) { (1.0 - kotlin.math.cos(it * Math.PI / 12)).toFloat() }

/** A checkerboard of [cell] px squares in the [radius]-rounded box (what shows through a translucent color). */
internal fun checker(d: KitDraw, x0: Int, y0: Int, x1: Int, y1: Int, cell: Int, radius: Float) {
    d.panel(x0, y0, x1, y1, radius, CHECK_DARK)
    var yy = y0
    var row = 0
    while (yy < y1) {
        var xx = x0 + (row % 2) * cell
        while (xx < x1) {
            SoulPanel.slice(d.g, x0, y0, x1, y1, radius, xx, yy, minOf(xx + cell, x1), minOf(yy + cell, y1), d.color(CHECK_LIGHT), d.scissor)
            xx += cell * 2
        }
        yy += cell
        row++
    }
}

/** A color swatch: [color] (chroma moving) over a checker when it is translucent, with a hairline ring. */
internal fun swatch(d: KitDraw, x0: Int, y0: Int, x1: Int, y1: Int, radius: Float, color: ChromaColor) {
    if ((color.argb ushr 24) < 0xFF) checker(d, x0, y0, x1, y1, 4, radius)
    d.panel(x0, y0, x1, y1, radius, color.effective(), SWATCH_RING)
}

/** A round picker knob at ([cx], [cy]) of radius [r]: [fill] inside a white ring, with a soft shadow. */
internal fun knob(d: KitDraw, cx: Int, cy: Int, r: Int, fill: Int) {
    d.shadow(cx - r, cy - r, cx + r, cy + r, SoulPanel.PILL, Tokens.Shadow.TILE_HOVER, 0.8f)
    d.panel(cx - r, cy - r, cx + r, cy + r, SoulPanel.PILL, fill or OPAQUE, WHITE, 2f)
}

private const val WHITE = 0xFFFFFFFF.toInt()
private const val BLACK = 0xFF000000.toInt()
private const val CLEAR = 0x00000000
private const val OPAQUE = 0xFF000000.toInt()
private const val CHECK_DARK = 0xFF2A2C33.toInt()
private const val CHECK_LIGHT = 0xFF4A4D57.toInt()
private const val SWATCH_RING = 0x29FFFFFF

// ---------------------------------------------------------------- DSL

/**
 * The picker panel inline (what a [colorButton] opens): square, hue bar, optional [alpha] bar, preview, hex field and,
 * with [chroma], a chroma switch; [note] is a line under the switch while chroma is on (where its speed is set).
 * [presets] are opaque RGB swatches; a pick turns chroma off. Set [ColorPanel.presetNames] for friendly names.
 * The panel fits up to 200 px by default; use [limits] to change that maximum.
 */
public fun KitBuilder.colorPanel(
    value: ChromaColor,
    alpha: Boolean = true,
    chroma: Boolean = true,
    note: String? = null,
    presets: List<Int> = emptyList(),
    onChange: (ChromaColor) -> Unit,
): ColorPanel {
    val p = ColorPanel(value, onChange, alpha, chroma)
    val locked = value.chroma
    return add(p) {
        if (presets.isNotEmpty()) {
            val dense = presets.size >= 8
            column(gap = 4) {
                if (dense) text("Presets", COLOR_LABEL)
                flow(gap = if (dense) 5 else 8) {
                    if (!dense) text("Presets", COLOR_LABEL)
                    for (rgb in presets) add(PresetSwatch(p, rgb, dense))
                }
            }
        }
        column(gap = 2) {
            row(gap = 6) {
                text("Saturation / brightness", COLOR_LABEL, wrap = true).grow().breakAnywhere = true
                add(ColorReading("100% / 100%") {
                    "${(p.model.saturation * 100).roundToInt()}% / ${(p.model.brightness * 100).roundToInt()}%"
                })
            }
            add(SatValPad(p)).enabled(!locked)
        }
        column(gap = 1) {
            colorBar(p, alpha = false)
            if (alpha) colorBar(p, alpha = true)
        }
        column(gap = 4) {
            val field = HexField(p).enabled(!locked).key(locked)
            p.field = field
            row(gap = 6) {
                text(field.label.orEmpty(), COLOR_LABEL, wrap = true).grow()
                add(ColorPreview(p))
            }
            add(field)
            if (locked) {
                val guidance = when {
                    chroma && presets.isNotEmpty() -> "Turn off Chroma or choose a preset to edit the base color."
                    chroma -> "Turn off Chroma to edit the base color."
                    presets.isNotEmpty() -> "Choose a preset to edit the base color."
                    else -> "Chroma locks the base color."
                }
                text(guidance, Tokens.Type.DETAIL, wrap = true)
            }
        }
        if (chroma) {
            row(gap = 8) {
                toggle(locked, "Chroma") { p.commit(chromaOn = it) }
                text("Chroma", COLOR_LABEL)
            }
            if (note != null && locked) text(note, Tokens.Type.SMALL, wrap = true)
        }
    }
}

private val COLOR_LABEL = TypeStyle(11.5f, 600, 0f, false, 15f)

private fun KitBuilder.colorBar(p: ColorPanel, alpha: Boolean) {
    row(gap = 9) {
        val bar = ColorBar(p, alpha)
        text(bar.label.orEmpty(), COLOR_LABEL).limits(minW = 45)
        add(bar).grow().enabled(alpha || !p.value.chroma)
        add(ColorReading("100%") { if (alpha) "${p.model.opacity}%" else "${p.model.degrees}°" })
    }
}

private class ColorReading(private val sample: String, private val read: () -> String) : Node() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long =
        size(ceil(ctx.textWidth(sample, Tokens.Type.DETAIL)).toInt(), lineHeightOf(Tokens.Type.DETAIL))

    override fun drawSelf(d: KitDraw) {
        val text = read()
        d.text(text, x + w - d.textWidth(text, Tokens.Type.DETAIL), y.toFloat(), Tokens.Type.DETAIL, d.theme.textSecondary)
    }
}

/** One quick color of a [ColorPanel]: a click makes [rgb] the color, chroma off. */
internal class PresetSwatch(private val p: ColorPanel, private val rgb: Int, private val dense: Boolean) : Node() {
    private val color = ChromaColor(rgb or OPAQUE)
    private val selected: Boolean get() = !p.current().chroma && p.current().argb == color.argb

    init {
        onClick = { p.setArgb(color.argb, chromaOn = false) }
    }

    override val radius: Float get() = 5f

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        if (label == null) {
            val hex = KitColor.hex(color.argb)
            label = p.presetNames[rgb]?.let { "$it · $hex" } ?: hex
            tooltip = label
        }
        val side = if (dense) ((maxW - 7 * 5) / 8).coerceIn(20, 25) else 25
        return size(side, side)
    }

    override fun drawScale(now: Long): Float = 1f - 0.06f * state.press.value(now)

    override fun drawSelf(d: KitDraw) {
        val hov = state.hover.value(d.now)
        swatch(d, x, y, x + w, y + h, radius, color)
        if (selected) {
            d.panel(x - 1, y - 1, x + w + 1, y + h + 1, radius + 1f, 0, WHITE)
            val ix = x + (w - 12) / 2f
            val iy = y + (h - 12) / 2f
            d.icon(CHECK, ix, iy, 12f, 0x99000000.toInt(), 5f)
            d.icon(CHECK, ix, iy, 12f, WHITE, 2.6f)
        } else if (hov > 0f) {
            d.panel(x - 2, y - 2, x + w + 2, y + h + 2, radius + 2f, 0, Lerp.color(0x00FFFFFF, WHITE, hov), 1.5f)
        }
    }

    override fun narration(): String = named(label, "color preset") + if (selected) ", selected" else ", not selected"

    private companion object {
        val CHECK: KitIcon by lazy { KitIcons["check"] }
    }
}

/**
 * A color button showing [value]; a click opens the picker in a popover below it. [note] is a line the picker shows
 * under its chroma switch while chroma is on; [presets] are quick colors (RGB) in the picker; [placeholder] replaces the
 * hex (dim) while the color is not set and [value] is only the one in effect.
 */
public fun KitBuilder.colorButton(
    value: ChromaColor,
    alpha: Boolean = true,
    chroma: Boolean = true,
    note: String? = null,
    presets: List<Int> = emptyList(),
    placeholder: String? = null,
    onChange: (ChromaColor) -> Unit,
): ColorButton =
    add(ColorButton(value, onChange, alpha, chroma).also {
        it.note = note
        it.presets = presets
        it.placeholder = placeholder
    })
