package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Motion

/**
 * A 108 px wide shortcut button for caller-owned bindings. Pass the display labels (modifiers first) as [parts],
 * including the keys currently held when [listening]. Long chords wrap. [label] names the action for narration;
 * [warning] marks a conflict, and [dim] softens idle text without disabling editing.
 *
 * [onClick] starts editing from an idle click, Enter or Space. While [listening], [onMouse] receives a button on
 * press, not release, instead of [onClick]. It receives SoulKit button indices ([Keys.MOUSE_LEFT], etc.); use
 * [KitInput.minecraftButton] if you store Minecraft codes. The caller handles keyboard input and ends listening.
 */
public fun KitBuilder.shortcutButton(
    parts: List<String>,
    label: String,
    listening: Boolean,
    warning: Boolean,
    dim: Boolean,
    onMouse: (Int) -> Unit,
    onClick: () -> Unit,
): Node = add(ShortcutButton(parts, listening, warning, dim, onMouse).also {
    it.label = label
    it.onClick = onClick
})

private class ShortcutButton(
    private val parts: List<String>,
    private val listening: Boolean,
    private val warning: Boolean,
    private val dim: Boolean,
    private val onMouse: (Int) -> Unit,
) : Node() {
    private val recording: Boolean get() = enabled && listening
    private val widths = IntArray(parts.size)
    private var shortened: Array<String?>? = null
    private var room = -1
    private var joinWidth = 0
    private var faceHeight = CaptureFace.FORM_HEIGHT
    private val placeholder = if (listening) CaptureFace.LISTENING else CaptureFace.SET_SHORTCUT
    private var shownPlaceholder = ""
    private var placeholderWidth = 0f

    init {
        width = WIDTH
        padding = Insets.of(PAD_X, 0)
    }

    override fun newState(): NodeState = CaptureFaceState()

    override fun accepts(state: NodeState): Boolean = state.javaClass == CaptureFaceState::class.java

    override fun dynamic(now: Long): Boolean = recording && !Motion.reduced

    override fun drawScale(now: Long): Float = if (enabled && !Motion.reduced) 1f - 0.03f * state.press.value(now) else 1f

    override fun activate(): Boolean = !listening && super.activate()

    override fun acceptsButton(button: Int): Boolean = recording || super.acceptsButton(button)

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        if (!recording) return false
        onMouse(button)
        // Take the press through release so a rebuild to idle cannot turn it into another click.
        return true
    }

    override fun narration(): String {
        val keys = if (parts.isEmpty()) placeholder else parts.joinToString(" + ")
        val preview = if (listening && parts.isNotEmpty()) "Listening: $keys" else keys
        return "${named(label, "shortcut button")}, $preview" + if (warning) ", conflict" else ""
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        layoutParts(maxW, ctx)
        return size(maxW, faceHeight)
    }

    override fun layoutContent(ctx: LayoutContext) {
        if (room != contentW) layoutParts(contentW, ctx)
    }

    private fun layoutParts(available: Int, ctx: LayoutContext) = with(CaptureFace) {
        room = available
        if (parts.isEmpty()) {
            shownPlaceholder = fittedLine(placeholder, room, TEXT, ctx)
            placeholderWidth = if (shownPlaceholder.isEmpty()) 0f else ctx.textWidth(shownPlaceholder, TEXT)
        } else {
            joinWidth = if (parts.size < 2) 0 else plusWidth(ctx.textWidth("+", KBD)).takeIf { it + CHIP_PAD * 2 < room } ?: 0
            for (i in parts.indices) {
                val part = parts[i]
                val natural = chipWidth(ctx.textWidth(part, KBD))
                val cap = minOf(natural, room - joinBefore(i))
                widths[i] = cap
                if (cap < natural) {
                    val labels = shortened ?: arrayOfNulls<String>(parts.size).also { shortened = it }
                    labels[i] = fittedLine(part, cap - CHIP_PAD * 2, KBD, ctx)
                } else {
                    shortened?.set(i, null)
                }
            }
            var height = FORM_HEIGHT - CHIP_STEP
            forEachChipLine { _, _, _ -> height += CHIP_STEP }
            faceHeight = height
        }
    }

    private fun joinBefore(i: Int): Int = if (i == 0) 0 else joinWidth

    private inline fun forEachChipLine(draw: (start: Int, end: Int, lineWidth: Int) -> Unit) {
        var start = 0
        while (start < widths.size) {
            var end = start
            var used = 0
            while (end < widths.size) {
                val next = used + joinBefore(end) + widths[end]
                if (end > start && next > room) break
                used = next
                end++
            }
            draw(start, end, used)
            start = end
        }
    }

    override fun drawSelf(d: KitDraw): Unit = with(CaptureFace) {
        val t = d.theme
        val tint = if (warning) t.tintAmber else t.accent
        surface(d, this@ShortcutButton, recording, warning, tint)
        if (parts.isEmpty()) {
            val color = when {
                recording -> if (warning) tint else t.accentLabel
                dim -> t.textFaint
                else -> t.textDim
            }
            d.text(shownPlaceholder, contentX + (contentW - placeholderWidth) / 2f, y + (h - lineHeightOf(TEXT)) / 2f, TEXT, color)
            return@with
        }
        val capText = if (dim && !recording) t.textFaint else t.textPrimary
        val joinText = if (dim && !recording) t.textFaint else t.textDim
        var cy = y + (h - faceHeight + FORM_HEIGHT - CHIP_H) / 2
        forEachChipLine { start, end, lineWidth ->
            var cx = contentX + (contentW - lineWidth) / 2
            for (i in start until end) {
                val join = joinBefore(i)
                if (join > 0) {
                    plus(d, cx, cy, joinText)
                    cx += join
                }
                val cap = widths[i]
                if (cap > 0) chip(d, shortened?.get(i) ?: parts[i], cx, cy, cap, capText)
                cx += cap
            }
            cy += CHIP_STEP
        }
    }

    private companion object {
        const val WIDTH = 108
        const val PAD_X = 4
    }
}
