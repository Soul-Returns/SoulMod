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
        for (c in t) if (Character.digit(c, 16) < 0) return null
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

    internal var last: Long = Long.MIN_VALUE
    internal val scratch = FloatArray(3)
}

/**
 * The color picker's panel (the popover of a [ColorButton], or inline): a saturation/value square, a hue bar, an
 * optional alpha bar over a checker, a preview, a hex field (`#RRGGBB`, or `#AARRGGBB` with alpha) and a chroma switch.
 * Drag the square and bars or nudge them with the arrows (Shift: ten times as far). [value] flows in, [onChange] hears
 * each new color.
 */
public class ColorPanel(
    /** The color of this build. */
    public val value: ChromaColor,
    /** Called with each new color. */
    public val onChange: (ChromaColor) -> Unit,
    /** Whether the alpha bar shows (and the hex has alpha). */
    public val alpha: Boolean,
    /** Whether the chroma switch shows. */
    public val chroma: Boolean,
) : Flex(false, 10) {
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
            val argb = if (alpha) value.argb else value.argb or (0xFF shl 24)
            if (s.last != argb.toLong()) {
                val hsv = KitColor.toHsv(argb, s.scratch)
                // Gray and black carry no hue (black no saturation either): keep the ones the picker had.
                if (hsv[1] > 0f && hsv[2] > 0f) s.hue = hsv[0]
                if (hsv[2] > 0f) s.saturation = hsv[1]
                s.brightness = hsv[2]
                s.alpha = (argb ushr 24) / 255f
                s.last = argb.toLong()
            }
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
        val c = latest.copy(argb = argb(), chroma = chromaOn)
        model.last = c.argb.toLong()
        if (c == latest) return
        latest = c
        bump(this)
        onChange(c)
    }

    /** Takes [argb] (typed hex, a preset) as the working color; [chromaOn] keeps or drops chroma (a preset drops it). */
    internal fun setArgb(argb: Int, chromaOn: Boolean = latest.chroma) {
        val m = model
        val hsv = KitColor.toHsv(argb, m.scratch)
        if (hsv[1] > 0f && hsv[2] > 0f) m.hue = hsv[0]
        if (hsv[2] > 0f) m.saturation = hsv[1]
        m.brightness = hsv[2]
        if (alpha) m.alpha = (argb ushr 24) / 255f
        commit(chromaOn)
    }

    private fun bump(n: Node) {
        n.drawVersion++
        for (c in n.children) bump(c)
    }

    override fun narration(): String = "Color picker, " + KitColor.hex(latest.argb, alpha)
}

/** The saturation (across) and value (down) square of a [ColorPanel]. */
internal class SatValPad(private val p: ColorPanel) : Node() {
    init {
        height = 120
        label = "Saturation and brightness"
    }

    override val focusable: Boolean get() = enabled
    override val pressable: Boolean get() = enabled
    override val hoverable: Boolean get() = true
    override val radius: Float get() = 6f

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(minOf(maxW, 200), 120)

    override fun drawSelf(d: KitDraw) {
        val m = p.model
        val x1 = x + w
        val y1 = y + h
        val pure = KitColor.hsv(m.hue, 1f, 1f)
        gradientRect(d, x, y, x1, y1, WHITE, pure, pure, WHITE)
        gradientRect(d, x, y, x1, y1, CLEAR, CLEAR, BLACK, BLACK)
        d.panel(x, y, x1, y1, 0f, 0, d.theme.borderControl)
        val cx = x + Math.round(m.saturation * w)
        val cy = y + Math.round((1f - m.brightness) * h)
        knob(d, cx, cy, 6, KitColor.hsv(m.hue, m.saturation, m.brightness))
    }

    private fun set(px: Float, py: Float) {
        val m = p.model
        m.saturation = ((px - x) / w.coerceAtLeast(1)).coerceIn(0f, 1f)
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
        return "Saturation ${Math.round(m.saturation * 100)} %, brightness ${Math.round(m.brightness * 100)} %"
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

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(minOf(maxW, 200), 14)

    override fun drawSelf(d: KitDraw) {
        val m = p.model
        val x1 = x + w
        val by0 = y + 3
        val by1 = y + h - 3
        if (alphaBar) {
            checker(d, x, by0, x1, by1, 4, 0f)
            val rgb = KitColor.hsv(m.hue, m.saturation, m.brightness) and 0xFFFFFF
            gradientRect(d, x, by0, x1, by1, rgb, rgb or OPAQUE, rgb or OPAQUE, rgb)
        } else {
            for (i in 0 until 6) {
                val a = KitColor.hsv(i / 6f, 1f, 1f)
                val b = KitColor.hsv((i + 1) / 6f, 1f, 1f)
                gradientRect(d, x + w * i / 6, by0, x + w * (i + 1) / 6, by1, a, b, b, a)
            }
        }
        d.panel(x, by0, x1, by1, 0f, 0, d.theme.borderControl)
        val f = if (alphaBar) m.alpha else m.hue
        val kx = x + Math.round(f * w)
        val fill = if (alphaBar) KitColor.hsv(m.hue, m.saturation, m.brightness) else KitColor.hsv(m.hue, 1f, 1f)
        knob(d, kx, y + h / 2, 6, fill)
    }

    private fun set(px: Float) {
        val m = p.model
        val f = ((px - x) / w.coerceAtLeast(1)).coerceIn(0f, 1f)
        // The hue bar's right end is red again; keep it just short of 1 so the knob stays there.
        if (alphaBar) m.alpha = f else m.hue = minOf(f, 0.9999f)
        p.commit()
    }

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        set(px)
        return true
    }

    override fun pointerDrag(px: Float, py: Float): Unit = set(px)

    override fun key(key: Int, modifiers: Int): Boolean {
        if (key != Keys.LEFT && key != Keys.RIGHT) return false
        val big = modifiers and Keys.SHIFT != 0
        val m = p.model
        val dir = if (key == Keys.RIGHT) 1f else -1f
        if (alphaBar) {
            m.alpha = (m.alpha + dir * if (big) 0.1f else 0.01f).coerceIn(0f, 1f)
        } else {
            val h = m.hue + dir * (if (big) 10f else 1f) / 360f
            m.hue = h - floor(h)
        }
        p.commit()
        return true
    }

    override fun narration(): String {
        val m = p.model
        return if (alphaBar) "Opacity ${Math.round(m.alpha * 100)} %" else "Hue ${Math.round(m.hue * 360)} degrees"
    }
}

/** The preview of a [ColorPanel]'s color: a chroma color moves through the rainbow. */
internal class ColorPreview(private val p: ColorPanel) : Node() {
    init {
        width = 30
        height = 30
    }

    override val radius: Float get() = Tokens.Radius.CONTROL

    override fun drawSelf(d: KitDraw) {
        swatch(d, x, y, x + w, y + h, Tokens.Radius.CONTROL, p.current())
    }
}

/** The hex field of a [ColorPanel]. */
internal class HexField(private val p: ColorPanel, private val argb: Int) : TextField(KitColor.hex(argb, p.alpha), {}) {
    init {
        maxLength = 9
        clearable = false
        allow = { it == '#'.code || Character.digit(it, 16) >= 0 }
        label = "Hex color"
    }

    private fun norm(c: Int): Int = if (p.alpha) c else c or (0xFF shl 24)

    override fun represents(text: String): Boolean {
        val c = KitColor.parseHex(text) ?: return false
        return norm(c) == norm(argb)
    }

    override fun edited(text: String) {
        val c = KitColor.parseHex(text) ?: return
        if (norm(c) == norm(p.argb())) return
        echo(KitColor.hex(norm(c), p.alpha))
        p.setArgb(norm(c))
    }

    override fun problem(text: String): String? =
        if (KitColor.parseHex(text) == null) (if (p.alpha) "Use #RRGGBB or #AARRGGBB" else "Use #RRGGBB") else null

    override fun submitted(): Boolean = true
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

    /**
     * Shown dim instead of the hex while the color is not set and something else decides it ("Default", "Inherited");
     * the swatch then shows [color], the one in effect (fully transparent draws the checker: no color at all). Null for
     * a set color.
     */
    public var placeholder: String? = null
        internal set

    private val text: String get() = placeholder ?: if (color.chroma) "Chroma" else KitColor.hex(color.argb, alpha)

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
        val live = state(color)
        val report = onChange
        val withAlpha = alpha
        val withChroma = allowChroma
        val chromaNote = note
        val quick = presets
        val ay = (y - t.scrollAbove(this)).toInt()
        t.open(
            KitOverlay(key, Placement.BELOW, anchorX = x, anchorY = ay, anchorW = w, anchorH = h) {
                add(PopPanel(Enter(dy = -4f, scale = 0.97f, durationMs = Tokens.Motion.QUICK)).also { pop ->
                    pop.padding = Insets.all(12)
                    KitBuilder(pop.kids).colorPanel(live.value, withAlpha, withChroma, chromaNote, quick) {
                        live.value = it
                        report(it)
                    }
                })
            },
        )
    }

    override fun narration(): String = (label ?: "Color") + ", color button, " + text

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

/**
 * A popup surface (the mock's `.pal`): opaque, hairline ring, deep shadow, holding a column; it plays its entrance
 * the first time it is shown (overlays open after the screen's entrance ran).
 */
internal class PopPanel(appear: Enter?, gap: Int = 0) : Flex(false, gap) {
    init {
        enter = appear
    }

    private var started = false

    override val radius: Float get() = 14f

    override fun newState(): NodeState = PopState()

    override fun accepts(state: NodeState): Boolean = state is PopState

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val s = state as PopState
        val e = enter
        if (!started && e != null && !s.appeared) {
            s.appeared = true
            s.enter.snap(0f)
            s.enter.to(1f, e.durationMs, e.easing, e.delayMs)
        }
        started = true
        return super.measureContent(maxW, maxH, ctx)
    }

    override fun drawSelf(d: KitDraw) {
        val x1 = x + w
        val y1 = y + h
        d.shadow(x, y, x1, y1, radius, Tokens.Shadow.POPUP)
        d.surface(x, y, x1, y1, radius, d.theme.surfacePopup, POPUP_RING)
    }

    private companion object {
        const val POPUP_RING = 0x17FFFFFF
    }
}

/** A [PopPanel]'s retained state: whether its entrance already played. */
internal class PopState : NodeState() {
    var appeared = false
}

// ---------------------------------------------------------------- drawing helpers

/** A quad with a color per corner, blended across (picker gradients); square corners, inherited opacity. */
internal fun gradientRect(d: KitDraw, x0: Int, y0: Int, x1: Int, y1: Int, tl: Int, tr: Int, br: Int, bl: Int) {
    if (x1 <= x0 || y1 <= y0) return
    val pose = Matrix3x2f(d.g.pose())
    val xs = floatArrayOf(x0.toFloat(), x0.toFloat(), x1.toFloat(), x1.toFloat())
    val ys = floatArrayOf(y0.toFloat(), y1.toFloat(), y1.toFloat(), y0.toFloat())
    val cs = intArrayOf(d.color(tl), d.color(bl), d.color(br), d.color(tr))
    val bounds = ScreenRectangle(x0, y0, x1 - x0, y1 - y0).transformMaxBounds(pose)
    d.g.guiRenderState.addGuiElement(ShapeRenderState(pose, xs, ys, cs, 4, bounds, scissor = d.scissor))
}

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
 * [presets] (RGB) show as quick swatches above the square, eight to a row; picking one turns chroma off.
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
    p.width = 200
    val locked = value.chroma
    KitBuilder(p.kids).apply {
        if (presets.isNotEmpty()) {
            column(gap = PRESET_GAP) {
                for (start in presets.indices step PRESETS_PER_ROW) {
                    row(gap = PRESET_GAP) {
                        for (i in start until minOf(start + PRESETS_PER_ROW, presets.size)) add(PresetSwatch(p, presets[i]))
                    }
                }
            }
        }
        add(SatValPad(p)).enabled(!locked)
        add(ColorBar(p, alphaBar = false)).enabled(!locked)
        if (alpha) add(ColorBar(p, alphaBar = true))
        row(gap = 8) {
            add(ColorPreview(p))
            add(HexField(p, if (alpha) value.argb else value.argb or (0xFF shl 24))).grow().enabled(!locked)
        }
        if (chroma) {
            row(gap = 8) {
                toggle(value.chroma, "Chroma") { p.commit(chromaOn = it) }
                text("Chroma", Tokens.Type.DETAIL)
            }
            if (note != null && value.chroma) text(note, Tokens.Type.SMALL, wrap = true)
        }
    }
    return add(p)
}

private const val PRESETS_PER_ROW = 8
private const val PRESET_GAP = 5

/** One quick color of a [ColorPanel]: a click makes [rgb] the color, chroma off. */
internal class PresetSwatch(private val p: ColorPanel, private val rgb: Int) : Node() {
    init {
        label = KitColor.hex(rgb or OPAQUE, false)
        tooltip = label
        onClick = { p.setArgb(rgb or OPAQUE, chromaOn = false) }
    }

    override val radius: Float get() = 5f

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(SIZE, SIZE)

    override fun drawSelf(d: KitDraw) {
        val hov = state.hover.value(d.now)
        swatch(d, x, y, x + w, y + h, radius, ChromaColor(rgb or OPAQUE))
        if (hov > 0f) d.panel(x - 2, y - 2, x + w + 2, y + h + 2, radius + 2f, 0, Lerp.color(0x00FFFFFF, WHITE, hov), 1.5f)
    }

    override fun narration(): String = "Quick color " + label

    private companion object {
        const val SIZE = 20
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
