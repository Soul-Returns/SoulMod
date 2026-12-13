package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitScreen
import net.minecraft.network.chat.Component

// region screen
class HelloScreen : KitScreen(Component.literal("Hello")) {
    override fun KitBuilder.build() {
    }
}
// endregion
