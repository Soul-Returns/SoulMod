package com.soulreturns.soulkit.samples

// region screen
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.state
import net.minecraft.network.chat.Component

class HelloScreen : KitScreen(Component.literal("Hello")) {
    private val greet = state(true)

    override fun KitBuilder.build() {
        center {
            surface(SurfaceStyle.WINDOW, gap = 12) {
                text("Hello, SoulKit", Tokens.Type.TITLE)
                toggle(greet, "Greet me")
                scope { text(if (greet.value) "Hello to you too." else "Quiet it is.", Tokens.Type.DETAIL) }
                button("Close", variant = ButtonVariant.ACCENT) { onClose() }
            }.pad(20).fixedWidth(240)
        }
    }
}
// endregion
