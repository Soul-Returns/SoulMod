package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.motion.Tween
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.math.ceil

/**
 * A key binding button: shows the bound [KitKeyCombo] as key chips (the look of [Kbd]). A click (or Enter) starts
 * listening: a pulsing accent ring and "Press a key…". Then
 * - the next key, with the modifiers held, becomes the value; a modifier pressed and released alone becomes the value
 *   itself (Left Alt);
 * - a mouse button pressed on the button becomes the value with the modifiers held (a mouse combo, [KitKeyCombo.mouse]);
 * - Esc clears the binding (value null) and stops listening;
 * - clicking elsewhere, or anything else that takes the focus away, cancels.
 *
 * While listening the node [capturesKeys], so the tree gives it every key first: Tab, Esc and Enter bind (or clear)
 * instead of moving focus or closing the screen. Values flow in ([value] of this build) and out ([onChange]).
 */
public class KeyCapture(
    /** The binding in this build, or null for none. */
    public val value: KitKeyCombo?,
    /** Called with the new binding, or null when the player cleared it. */
    public val onChange: (KitKeyCombo?) -> Unit,
) : Node() {
    /** Shows the listening look and takes keys without a click (a gallery's states row, a screenshot). */
    public var holdListening: Boolean = false

    private val parts: List<String> = value?.parts() ?: emptyList()

    override val radius: Float get() = Tokens.Radius.CONTROL

    override fun newState(): NodeState = KeyCaptureState()

    override fun accepts(state: NodeState): Boolean = state is KeyCaptureState

    override val hoverable: Boolean get() = true

    override val focusable: Boolean get() = enabled

    override val pressable: Boolean get() = enabled

    private fun listening(st: KeyCaptureState): Boolean = holdListening || (st.listening && st.focused)

    override val capturesKeys: Boolean get() = (retained as? KeyCaptureState)?.let { listening(it) } ?: holdListening

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        var chips = 0
        for (p in parts) chips += chipWidth(ctx.textWidth(p, KBD)) + CHIP_GAP
        chips = (chips - CHIP_GAP).coerceAtLeast(0)
        val inner = maxOf(chips, ceil(ctx.textWidth(LISTENING, TEXT)).toInt(), ceil(ctx.textWidth(UNBOUND, TEXT)).toInt())
        return size(maxOf(MIN_W, inner + PAD_X * 2), HEIGHT)
    }

    private fun chipWidth(textWidth: Float): Int = ceil(textWidth).toInt() + 10

    override fun drawSelf(d: KitDraw) {
        val st = state as KeyCaptureState
        val now = d.now
        if (st.listening && !st.focused && !holdListening) {
            st.listening = false
        }
        val on = listening(st)
        st.listen.to(if (on) 1f else 0f, Tokens.Motion.QUICK, now = now)
        val t = d.theme
        val hv = st.hover.value(now)
        val lv = st.listen.value(now)
        val x1 = x + w
        val y1 = y + h
        if (lv > 0.01f) {
            val pulse = if (Motion.reduced) 0.5f else Motion.pingPong(PULSE_MS, now)
            val o = 3
            d.panel(x - o, y - o, x1 + o, y1 + o, SoulPanel.outer(radius, o.toFloat()), 0, d.color(t.accent, lv * (0.18f + 0.45f * pulse)), 2f)
        }
        val fill = Lerp.color(Lerp.color(t.surfaceControl, t.surfaceControlHover, hv), d.color(t.accent, 0.12f), lv)
        val ring = Lerp.color(Lerp.color(t.borderControl, HOVER_RING, hv), t.accent, lv)
        d.panel(x, y, x1, y1, radius, fill, ring)

        val ty = y + (h - lineHeightOf(TEXT)) / 2f
        if (on) {
            d.text(LISTENING, (x + PAD_X).toFloat(), ty, TEXT, t.accentLabel)
            return
        }
        if (parts.isEmpty()) {
            d.text(UNBOUND, (x + PAD_X).toFloat(), ty, TEXT, t.textDim)
            return
        }
        var cx = x + PAD_X
        val cy = y + (h - CHIP_H) / 2
        for (p in parts) {
            val cw = chipWidth(d.textWidth(p, KBD))
            d.panel(cx, cy, cx + cw, cy + CHIP_H, Tokens.Radius.KBD, t.surfaceKbd, t.borderControl)
            d.text(p, cx + 5f, cy + (CHIP_H - lineHeightOf(KBD)) / 2f, KBD, KBD_TEXT)
            cx += cw + CHIP_GAP
        }
    }

    override fun dynamic(now: Long): Boolean = capturesKeys && !Motion.reduced

    override fun narration(): String {
        val st = retained as? KeyCaptureState
        val bound = value?.label() ?: "unbound"
        return (label ?: "") + ", key binding, " + if (st != null && listening(st)) "press a key, Escape clears" else bound
    }

    override fun activate(): Boolean {
        if (!enabled) return false
        val st = state as KeyCaptureState
        if (st.downButton != 0) {
            st.downButton = 0
            return false
        }
        if (!st.listening) {
            st.listening = true
            drawVersion++
        }
        return true
    }

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        val st = state as KeyCaptureState
        st.downButton = button
        if (!listening(st)) return false
        st.listening = false
        drawVersion++
        onChange(KitKeyCombo.mouse(button, tree?.pointerModifiers ?: 0))
        return true
    }

    override fun pointerUp(px: Float, py: Float) {
        (state as KeyCaptureState).downButton = 0
    }

    override fun key(key: Int, modifiers: Int): Boolean {
        val st = state as KeyCaptureState
        if (!listening(st)) return false
        if (key == Keys.ESCAPE) {
            st.listening = false
            st.lone = 0
            drawVersion++
            onChange(null)
            return true
        }
        val platform = Keys.platformCode(key)
        if (platform >= 0 && PlatformKeys.isModifier(platform)) {
            // A modifier waits for the key; released with nothing else pressed it binds itself.
            st.lone = key
            return true
        }
        st.listening = false
        st.lone = 0
        drawVersion++
        onChange(KitKeyCombo.of(key, modifiers))
        return true
    }

    override fun keyUp(key: Int): Boolean {
        val st = retained as? KeyCaptureState ?: return false
        if (!listening(st) || st.lone == 0) return false
        if (key != st.lone) {
            st.lone = 0
            return true
        }
        st.listening = false
        st.lone = 0
        drawVersion++
        onChange(KitKeyCombo.of(key, 0))
        return true
    }

    private companion object {
        val TEXT = TypeStyle(11.5f, 600, 0f, false, 14f)
        val KBD = TypeStyle(9.5f, 600, 0f, false, 12f)
        const val KBD_TEXT = 0xFF9A9DA6.toInt()
        const val LISTENING = "Press a key…"
        const val UNBOUND = "Unbound"
        const val HEIGHT = 28
        const val MIN_W = 112
        const val PAD_X = 10
        const val CHIP_H = 14
        const val CHIP_GAP = 4
        const val PULSE_MS = 700L
        const val HOVER_RING = 0x33FFFFFF
    }
}

/** A [KeyCapture]'s retained listening flag and fades. */
internal class KeyCaptureState : NodeState() {
    internal var listening = false
    internal var downButton = 0

    /** The modifier pressed alone while listening (bound on its release), or 0. */
    internal var lone = 0
    internal val listen = Tween(0f)

    override fun running(now: Long): Boolean = super.running(now) || listen.running(now)
}

/**
 * A key binding button showing [value]; [onChange] gets the new combo, or null when the player cleared it with Esc.
 * See [KeyCapture] for how listening works.
 */
public fun KitBuilder.keyCapture(value: KitKeyCombo?, label: String? = null, onChange: (KitKeyCombo?) -> Unit): KeyCapture =
    add(KeyCapture(value, onChange).also { it.label = label })
