package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.theme.KitTheme
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.textColorOf
import net.minecraft.network.chat.Component

// region accent
/** Your mod's color: SoulKit derives the light, label, hover and dim accents from it. */
val GREEN_THEME: KitTheme = KitTheme.DEFAULT.withAccent(0xFF22C55E.toInt())

class GreenScreen : KitScreen(Component.literal("Green"), GREEN_THEME) {
    override fun KitBuilder.build() {
        center { button("Accent buttons, toggles and focus rings are green now") {} }
    }
}
// endregion

// region copy
/** Any color can be replaced too: KitTheme is a data class. */
val WARM_THEME: KitTheme = KitTheme.DEFAULT
    .withAccent(0xFFF59E0B.toInt())
    .copy(stateDanger = 0xFFEF4444.toInt(), textDim = 0xFF9A9A9A.toInt())
// endregion

// region switch
class ThemedScreen : KitScreen(Component.literal("Themed")) {
    override fun KitBuilder.build() {
        center {
            button("Use violet") {
                // Changing the theme redraws every node; no rebuild needed.
                tree.theme = KitTheme.DEFAULT.withAccent(Tokens.Tint.VIOLET)
            }
        }
    }
}
// endregion

// region read
/** A component of your own reads colors from the tree's theme (d.theme), sizes from Tokens. */
class Meter(private val fraction: Float) : Node() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(120, 6)

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val fill = Lerp.color(t.stateOk, t.stateWarn, 1f - fraction)
        d.panel(x, y, x + w, y + h, Tokens.Radius.PILL, t.surfaceControl)
        d.panel(x, y, x + Math.round(w * fraction), y + h, Tokens.Radius.PILL, fill)
        d.text("${Math.round(fraction * 100)} %", (x + w + Tokens.Space.S6).toFloat(), y - 4f, Tokens.Type.SMALL, t.textColorOf(Tokens.Type.SMALL))
    }
}
// endregion
