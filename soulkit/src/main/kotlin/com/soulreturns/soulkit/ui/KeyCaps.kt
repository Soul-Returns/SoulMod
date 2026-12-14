package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.ceil

/** How a [KeyCaps] row looks. */
public enum class KeyCapsLook {
    /** Bound keys: gray caps. */
    BOUND,

    /** Nothing bound: one accent-outlined "Bind" cap (the parts are ignored). */
    UNBOUND,

    /** Waiting for the first key: accent caps with a pulsing glow. */
    WAITING,

    /** Keys held right now while binding: lit accent caps. */
    LIVE,

    /** The keys are also used by something else: an amber ring and glow. */
    WARN,
}

/**
 * A key binding shown as keycaps joined by `+` (the mock's `.kc`): one cap per part (`["L Ctrl", "K"]`), in
 * [KeyCapsLook]s for a bound, unbound, waiting, live or conflicting binding. [large] is the 32 px tall form for an
 * inspector, otherwise 18 px for a list row. [dim] fades the text (a binding that is switched off).
 *
 * Unlike [KeyCapture] it holds no binding logic: the caller decides what a click does (start capturing in its own key
 * format) and which look shows, so it fits key systems other than [KitKeyCombo] (left and right modifiers, a combo set
 * on release). With an [onClick] the caps light on hover and take focus.
 */
public class KeyCaps(
    /** The cap labels, modifiers first. */
    public val parts: List<String>,
    /** The look. */
    public val look: KeyCapsLook = KeyCapsLook.BOUND,
    /** The 32 px tall form. */
    public val large: Boolean = false,
    /** Faded text (a binding that is off). */
    public val dim: Boolean = false,
) : Node() {
    private val shown: List<String> = if (look == KeyCapsLook.UNBOUND || parts.isEmpty()) listOf(UNBOUND) else parts

    private val text: TypeStyle get() = if (large) BIG else SMALL

    private val capH: Int get() = if (large) 32 else 18

    private val pad: Int get() = if (large) 10 else 5

    private val capRadius: Float get() = if (large) 8f else 5f

    override val radius: Float get() = capRadius

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        var w = 0
        for (i in shown.indices) {
            if (i > 0) w += JOIN_GAP * 2 + ceil(ctx.textWidth(JOIN, JOIN_STYLE)).toInt()
            w += capWidth(ctx.textWidth(shown[i], text))
        }
        return size(w, capH)
    }

    private fun capWidth(textWidth: Float): Int = maxOf(capH, ceil(textWidth).toInt() + pad * 2)

    override fun dynamic(now: Long): Boolean = look == KeyCapsLook.WAITING && !Motion.reduced

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val hv = if (onClick != null && enabled) state.hover.value(d.now) else 0f
        val pulse = if (look != KeyCapsLook.WAITING || Motion.reduced) 0.5f else Motion.pingPong(PULSE_MS, d.now)
        var cx = x
        val ty = y + (capH - lineHeightOf(text)) / 2f
        for (i in shown.indices) {
            if (i > 0) {
                cx += JOIN_GAP
                d.text(JOIN, cx.toFloat(), y + (capH - lineHeightOf(JOIN_STYLE)) / 2f, JOIN_STYLE, JOIN_COLOR)
                cx += ceil(d.textWidth(JOIN, JOIN_STYLE)).toInt() + JOIN_GAP
            }
            val label = shown[i]
            val cw = capWidth(d.textWidth(label, text))
            val x1 = cx + cw
            val y1 = y + capH
            val color: Int
            when (look) {
                KeyCapsLook.UNBOUND -> {
                    d.panel(cx, y, x1, y1, capRadius, d.color(t.accent, 0.06f + 0.1f * hv), d.color(UNBOUND_TEXT, 0.45f + 0.35f * hv))
                    color = UNBOUND_TEXT
                }
                KeyCapsLook.WAITING -> {
                    glow(d, cx, x1, t.accent, 0.12f + 0.4f * pulse)
                    d.panel(cx, y, x1, y1, capRadius, d.color(t.accent, 0.12f), d.color(t.accent, 0.6f + 0.4f * pulse))
                    color = UNBOUND_TEXT
                }
                KeyCapsLook.LIVE -> {
                    glow(d, cx, x1, t.accent, 0.45f)
                    d.panel(cx, y, x1, y1, capRadius, d.color(t.accent, 0.35f), t.accent)
                    color = t.textStrong
                }
                KeyCapsLook.WARN -> {
                    glow(d, cx, x1, Tokens.Tint.AMBER, 0.3f)
                    cap(d, cx, x1, 0f)
                    d.panel(cx, y, x1, y1, capRadius, 0, Tokens.Tint.AMBER)
                    color = CAP_TEXT
                }
                KeyCapsLook.BOUND -> {
                    cap(d, cx, x1, hv)
                    color = if (dim) t.textFaint else CAP_TEXT
                }
            }
            d.text(label, cx + (cw - d.textWidth(label, text)) / 2f, ty, text, color)
            cx = x1
        }
    }

    /** A gray cap: a lighter top over a darker bottom edge, a hairline ring that brightens on hover. */
    private fun cap(d: KitDraw, x0: Int, x1: Int, hover: Float) {
        val y1 = y + capH
        d.panel(x0, y, x1, y1, capRadius, CAP_BOTTOM)
        d.panel(x0, y, x1, y1 - 2, capRadius, CAP_TOP, Lerp.color(CAP_RING, CAP_RING_HOVER, hover))
    }

    private fun glow(d: KitDraw, x0: Int, x1: Int, tint: Int, alpha: Float) {
        val o = if (large) 4 else 3
        d.panel(x0 - o, y - o, x1 + o, y + capH + o, SoulPanel.outer(capRadius, o.toFloat()), 0, d.color(tint, alpha), 2f)
    }

    override fun narration(): String {
        val keys = if (look == KeyCapsLook.UNBOUND || parts.isEmpty()) "unbound" else parts.joinToString(" + ")
        return (label?.let { "$it, " } ?: "") + keys
    }

    private companion object {
        val SMALL = TypeStyle(10.5f, 600, 0f, false, 13f)
        val BIG = TypeStyle(16f, 600, 0f, false, 19f)
        val JOIN_STYLE = TypeStyle(10f, 400, 0f, false, 12.5f)
        const val JOIN = "+"
        const val JOIN_GAP = 3
        const val UNBOUND = "Bind"
        const val PULSE_MS = 1200L
        const val CAP_TEXT = 0xFFE6E7EA.toInt()
        const val CAP_TOP = 0xFF303238.toInt()
        const val CAP_BOTTOM = 0xFF1C1D21.toInt()
        const val CAP_RING = 0x1AFFFFFF
        const val CAP_RING_HOVER = 0x47FFFFFF
        const val JOIN_COLOR = 0xFF555963.toInt()
        const val UNBOUND_TEXT = 0xFF7FB0FF.toInt()
    }
}

/**
 * A key binding as keycaps ([KeyCaps]): [parts] modifiers first, in [look]; [large] for the 32 px form, [dim] for a
 * binding that is off. [onClick] (optional) makes the caps a button, e.g. one that starts capturing a new key.
 */
public fun KitBuilder.keyCaps(
    parts: List<String>,
    look: KeyCapsLook = KeyCapsLook.BOUND,
    large: Boolean = false,
    dim: Boolean = false,
    onClick: (() -> Unit)? = null,
): KeyCaps = add(KeyCaps(parts, look, large, dim).also { it.onClick = onClick })
