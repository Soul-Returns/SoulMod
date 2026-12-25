package com.soulreturns.features.messages

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/** Opened from a chat notification or a conversation. */
class ImageViewerScreen private constructor(private val parent: Screen?, private val id: String) : KitScreen(Component.literal("Image")) {
    override val minLayoutWidth = 240
    override val minLayoutHeight = 155
    private var returningToThread = false

    override fun KitBuilder.build() {
        val scale = layoutFactor * Minecraft.getInstance().window.guiScale
        box(0f, tree.theme.surfaceScrim, horizontal = false) {
            add(MessageImage(maxScale = 2f / scale) { DmImages.attachment(id, DmImages.FULL_SIDE) })
                .alignSelf(Align.STRETCH).grow()
            text("Click or Esc to close", Tokens.Type.DETAIL, tree.theme.textSecondary)
                .alignSelf(Align.CENTER).padHV(0, 10)
        }.pad(tree.width / 20, tree.height / 20, tree.width / 20, 0).label("Close image").onClick { onClose() }
    }

    override fun onClose() {
        if (parent == null) return super.onClose()
        returningToThread = parent is MessagesScreen
        Minecraft.getInstance().setScreenAndShow(parent)
    }

    override fun removed() {
        if (returningToThread) DmImages.releaseFull(id) else DmImages.releaseAll()
        super.removed()
    }

    companion object {
        fun open(parent: Screen?, id: String) {
            val mc = Minecraft.getInstance()
            mc.execute { mc.setScreenAndShow(ImageViewerScreen(parent, id)) }
        }
    }
}
