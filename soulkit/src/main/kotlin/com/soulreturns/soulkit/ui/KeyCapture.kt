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
 * - Esc stops listening without changing the binding;
 * - clicking elsewhere, or anything else that takes the focus away, cancels.
 *
 * While listening, Tab and Enter bind instead of moving focus or activating the button. While idle, Delete or the
 * right-click Clear menu removes the binding. Use [shortcutCapture] for inline feedback, conflict checks and undo.
 */
public class KeyCapture(
    /** The binding in this build, or null for none. */
    public val value: KitKeyCombo?,
    /** Called with the new binding, or null when the player cleared it. */
    public val onChange: (KitKeyCombo?) -> Unit,
) : Node(), FrameSync {
    /** Shows the listening look and takes keys without a click (a gallery's states row, a screenshot). */
    public var holdListening: Boolean = false

    internal var shortcut: ShortcutCapture? = null
    internal var shortcutStatus: String? = null
    internal var shortcutWarning = false

    private val parts: List<String> = value?.parts() ?: emptyList()

    init {
        if (value != null) tooltip = "When not recording, right-click for Clear or press Delete."
    }

    override val radius: Float get() = Tokens.Radius.CONTROL

    override fun newState(): NodeState = KeyCaptureState()

    override fun accepts(state: NodeState): Boolean = state is KeyCaptureState

    override val hoverable: Boolean get() = true

    override val focusable: Boolean get() = enabled

    override val pressable: Boolean get() = enabled

    private fun listening(st: KeyCaptureState): Boolean =
        enabled && (holdListening || (shortcut?.isListening ?: st.listening) && st.focused)

    override val capturesKeys: Boolean get() = (retained as? KeyCaptureState)?.let { listening(it) } ?: (enabled && holdListening)

    override fun sync(tree: KitTree, ctx: LayoutContext, now: Long) {
        val st = state as KeyCaptureState
        if (st.listening && (tree.focused !== this || !enabled) && !holdListening) stop(st)
    }

    private val unbound: String get() = if (shortcut == null) "Unbound" else CaptureFace.SET_SHORTCUT

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = with(CaptureFace) {
        val form = shortcut != null
        val minimum = if (form) FORM_MIN_W else MIN_W
        val limit = if (form) maxOf(maxW, minimum) - PAD_X * 2 else UNBOUNDED
        val gap = if (form && parts.size > 1) plusWidth(ctx.textWidth("+", KBD)) else CHIP_GAP
        var rows = 1
        var row = 0
        var widest = 0
        for (part in parts) {
            val chip = chipWidth(ctx.textWidth(part, KBD))
            if (row == 0) {
                row = chip
            } else if (row + gap + chip <= limit) {
                row += gap + chip
            } else {
                widest = maxOf(widest, row)
                row = chip
                rows++
            }
        }
        val inner = maxOf(row, widest, ceil(ctx.textWidth(LISTENING, TEXT)).toInt(), ceil(ctx.textWidth(unbound, TEXT)).toInt())
        val height = if (form) FORM_HEIGHT + (rows - 1) * CHIP_STEP else HEIGHT
        size(maxOf(minimum, inner + PAD_X * 2), height)
    }

    override fun drawSelf(d: KitDraw): Unit = with(CaptureFace) {
        val on = listening(state as KeyCaptureState)
        surface(d, this@KeyCapture, on, shortcutWarning)
        val t = d.theme
        val ty = y + (h - lineHeightOf(TEXT)) / 2f
        if (on) {
            d.text(LISTENING, (x + PAD_X).toFloat(), ty, TEXT, t.accentLabel)
            return@with
        }
        if (parts.isEmpty()) {
            d.text(unbound, (x + PAD_X).toFloat(), ty, TEXT, t.textDim)
            return@with
        }
        val form = shortcut != null
        val left = x + PAD_X
        val right = x + w - PAD_X
        var cx = left
        var cy = y + ((if (form) FORM_HEIGHT else h) - CHIP_H) / 2
        val plusGap = if (form && parts.size > 1) plusWidth(d.textWidth("+", KBD)) else 0
        for (part in parts) {
            val cw = chipWidth(d.textWidth(part, KBD))
            if (cx != left) {
                if (form && cx + plusGap + cw > right) {
                    cx = left
                    cy += CHIP_STEP
                } else if (form) {
                    plus(d, cx, cy, t.textDim)
                    cx += plusGap
                } else {
                    cx += CHIP_GAP
                }
            }
            chip(d, part, cx, cy, cw, if (form) t.textPrimary else KBD_TEXT)
            cx += cw
        }
    }

    override fun dynamic(now: Long): Boolean = capturesKeys && !Motion.reduced

    override fun narration(): String {
        val status = when {
            capturesKeys -> "Press a key or mouse button here. Escape cancels."
            shortcutWarning -> "${value?.label()}. $shortcutStatus"
            shortcutStatus != null -> shortcutStatus
            value == null -> "Unbound"
            else -> "${value.label()}. Right-click for Clear or press Delete."
        }
        return "${named(label, "key binding")}, $status"
    }

    override fun activate(): Boolean {
        if (!enabled) return false
        val st = state as KeyCaptureState
        val form = shortcut
        if (form != null) {
            form.start()
        } else if (!st.listening) {
            st.listening = true
            resetInput()
        }
        return true
    }

    override fun acceptsButton(button: Int): Boolean =
        button == Keys.MOUSE_LEFT || capturesKeys || button == Keys.MOUSE_RIGHT && shortcut == null && value != null

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        val st = state as KeyCaptureState
        if (listening(st)) {
            submit(st, KitKeyCombo.mouse(button, tree?.pointerModifiers ?: 0))
            return true
        }
        if (button != Keys.MOUSE_RIGHT || shortcut != null || value == null) return false
        val t = tree ?: return false
        val target = path
        t.openMenu(this, key = "clear-shortcut:$target") {
            item("Clear", shortcut = "Delete") { (t.nodeAt(target) as? KeyCapture)?.clearCompact() }
        }
        return true
    }

    override fun key(key: Int, modifiers: Int): Boolean {
        val st = state as KeyCaptureState
        if (!listening(st)) return key == Keys.DELETE && modifiers == 0 && clearCompact()
        if (key == Keys.ESCAPE) {
            val form = shortcut
            if (form == null) stop(st) else form.cancel()
            return true
        }
        if (shortcut != null && key == Keys.TAB && modifiers and (Keys.CTRL or Keys.ALT or Keys.SUPER) == 0) {
            resetInput()
            return false
        }
        val platform = Keys.platformCode(key)
        if (platform >= 0 && PlatformKeys.isModifier(platform)) {
            // A modifier waits for the key; released with nothing else pressed it binds itself.
            st.lone = key
            return true
        }
        submit(st, KitKeyCombo.of(key, modifiers))
        return true
    }

    override fun keyUp(key: Int): Boolean {
        val st = retained as? KeyCaptureState ?: return false
        if (!listening(st) || st.lone == 0) return false
        if (key == st.lone) submit(st, KitKeyCombo.of(key, 0)) else st.lone = 0
        return true
    }

    internal fun resetInput() {
        (retained as? KeyCaptureState)?.lone = 0
        drawVersion++
    }

    private fun stop(st: KeyCaptureState) {
        st.listening = false
        resetInput()
    }

    private fun submit(st: KeyCaptureState, combo: KitKeyCombo) {
        stop(st)
        onChange(combo)
    }

    private fun clearCompact(): Boolean {
        if (!enabled || shortcut != null || value == null) return false
        onChange(null)
        return true
    }

    private companion object {
        const val KBD_TEXT = 0xFF9A9DA6.toInt()
        const val HEIGHT = 28
        const val MIN_W = 112
        const val FORM_MIN_W = 126
        const val PAD_X = 10
    }
}

internal object CaptureFace {
    val TEXT = TypeStyle(11.5f, 600, 0f, false, 14f)
    val KBD = TypeStyle(9.5f, 600, 0f, false, 12f)
    const val SET_SHORTCUT = "Set shortcut"
    const val LISTENING = "Press a key…"
    const val FORM_HEIGHT = 30
    const val CHIP_H = 14
    const val CHIP_GAP = 4
    const val CHIP_STEP = CHIP_H + CHIP_GAP
    const val CHIP_PAD = 5
    private const val PLUS_PAD = 3
    private const val PULSE_MS = 700L
    private const val HOVER_RING = 0x33FFFFFF
    private val chipTextY = (CHIP_H - lineHeightOf(KBD)) / 2f

    fun chipWidth(textWidth: Float): Int = ceil(textWidth).toInt() + CHIP_PAD * 2

    fun plusWidth(textWidth: Float): Int = ceil(textWidth).toInt() + PLUS_PAD * 2

    fun surface(d: KitDraw, node: Node, listening: Boolean, warning: Boolean, tint: Int = d.theme.accent) {
        val st = node.state as CaptureFaceState
        val now = d.now
        val t = d.theme
        st.listen.to(if (listening) 1f else 0f, Tokens.Motion.QUICK, now = now)
        val hv = st.hover.value(now)
        val lv = st.listen.value(now)
        val x = node.x
        val y = node.y
        val x1 = x + node.w
        val y1 = y + node.h
        if (lv > 0.01f) {
            val pulse = if (Motion.reduced) 0.5f else Motion.pingPong(PULSE_MS, now)
            val o = 3
            d.panel(x - o, y - o, x1 + o, y1 + o, SoulPanel.outer(node.radius, o.toFloat()), 0, d.color(tint, lv * (0.18f + 0.45f * pulse)), 2f)
        }
        val fill = Lerp.color(Lerp.color(t.surfaceControl, t.surfaceControlHover, hv), d.color(tint, 0.12f), lv)
        val idleRing = if (warning) t.tintAmber else Lerp.color(t.borderControl, HOVER_RING, hv)
        d.panel(x, y, x1, y1, node.radius, fill, Lerp.color(idleRing, tint, lv))
    }

    fun chip(d: KitDraw, part: String, x: Int, y: Int, width: Int, color: Int) {
        d.panel(x, y, x + width, y + CHIP_H, Tokens.Radius.KBD, d.theme.surfaceKbd, d.theme.borderControl)
        d.text(part, x + CHIP_PAD.toFloat(), y + chipTextY, KBD, color)
    }

    fun plus(d: KitDraw, x: Int, y: Int, color: Int) {
        d.text("+", (x + PLUS_PAD).toFloat(), y + chipTextY, KBD, color)
    }
}

internal open class CaptureFaceState : NodeState() {
    internal val listen = Tween(0f)

    override fun running(now: Long): Boolean = super.running(now) || listen.running(now)
}

/** A [KeyCapture]'s retained listening and input state. */
internal class KeyCaptureState : CaptureFaceState() {
    internal var listening = false

    /** The modifier pressed alone while listening (bound on its release), or 0. */
    internal var lone = 0
}

/**
 * A compact binding button showing [value]; [onChange] gets a new combo, or null after an explicit Clear.
 * See [KeyCapture] for its keyboard and pointer controls.
 */
public fun KitBuilder.keyCapture(value: KitKeyCombo?, label: String? = null, onChange: (KitKeyCombo?) -> Unit): KeyCapture =
    add(KeyCapture(value, onChange).also { it.label = label })
