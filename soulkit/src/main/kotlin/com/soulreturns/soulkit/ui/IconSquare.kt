package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.theme.Tokens

/**
 * A small square holding one icon (the dashboard mock's `.act`): a faint fill with the icon in a muted gray; on hover it
 * lifts 2 px, the fill turns to the theme's accent at 25 % and the icon to strong text. Clickable and focusable.
 */
internal class IconSquare(private val ic: KitIcon, side: Int) : Node() {
    init {
        width = side
        height = side
    }

    override val radius: Float get() = Tokens.Radius.CONTROL

    override fun lift(now: Long): Float = LIFT * state.hover.value(now)

    override fun drawSelf(d: KitDraw) {
        val hv = state.hover.value(d.now)
        val t = d.theme
        d.panel(x, y, x + w, y + h, radius, Lerp.color(FILL, d.color(t.accent, HOVER_FILL), hv))
        val s = iconSize(w)
        d.icon(ic, x + (w - s) / 2f, y + (h - s) / 2f, s, Lerp.color(ICON, t.textStrong, hv))
    }

    internal companion object {
        const val LIFT = 2f
        const val HOVER_FILL = 0.25f
        const val FILL = 0x0BFFFFFF
        val ICON = 0xFF9AA0AB.toInt()

        /** The icon's side for a square of [side] px: 15 px in the mock's 28 px square, scaled with it. */
        fun iconSize(side: Int): Float = side * 15f / 28f
    }
}

/**
 * A [size] px square showing only [icon] (the dashboard's activity squares): a faint fill at rest; on hover it lifts
 * 2 px, the fill turns to the theme's accent at 25 % and the icon to strong text (the icon is 15 px in the default 28 px
 * square and scales with [size]). A click, or Enter/Space while focused, runs [onClick]. [label] is the narration only;
 * add `.tooltip(label)` for a visible name. Hold a state with `force(hover = …, focus = …)`.
 */
public fun KitBuilder.iconSquare(icon: KitIcon, label: String, size: Int = 28, onClick: () -> Unit): Node =
    add(IconSquare(icon, size).also { it.label = label; it.onClick = onClick })
