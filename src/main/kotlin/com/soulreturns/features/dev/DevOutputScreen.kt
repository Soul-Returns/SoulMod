package com.soulreturns.features.dev

import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Scroll
import com.soulreturns.soulkit.ui.ScrollState
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.mcText
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.window
import net.minecraft.client.Minecraft
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component

class DevOutputScreen private constructor() : KitScreen(Component.literal("Soul Dev Output")) {
    companion object {
        fun open() {
            val mc = Minecraft.getInstance()
            if (mc.gui?.screen() is DevOutputScreen) return
            mc.execute { mc.setScreenAndShow(DevOutputScreen()) }
        }
    }

    override val minLayoutWidth = 440
    override val minLayoutHeight = 240
    private var revision = -1L
    private var copiedUntil = 0L

    override fun beforeFrame() {
        val next = DevOutput.revision
        val expired = copiedUntil != 0L && System.currentTimeMillis() >= copiedUntil
        if (expired) copiedUntil = 0L
        if (expired || revision != next) {
            revision = next
            tree.invalidate()
        }
    }

    override fun KitBuilder.build() {
        val lines = DevOutput.snapshot()
        val copied = copiedUntil != 0L
        center {
            window(
                title = DevOutput.title,
                onClose = ::onClose,
                scrolls = false,
                footer = {
                    text("${lines.size} ${if (lines.size == 1) "line" else "lines"}", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
                    spacer()
                    kbd("Ctrl+C")
                    button(if (copied) "Copied!" else "Copy output", KitIcons[if (copied) "check" else "copy"], ButtonVariant.ACCENT, ::copyOutput)
                    button("Close", onClick = ::onClose)
                },
            ) {
                add(OutputScroll()) {
                    column(gap = 2) {
                        for (line in lines) mcText(line.ifEmpty { " " })
                    }.pad(0, 0, 14, 0)
                }.key("output").grow()
            }.sized((tree.width - 32).coerceIn(1, 840), (tree.height - 32).coerceIn(1, 560))
        }
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        if (!event.isCopy) return super.keyPressed(event)
        copyOutput()
        return true
    }

    private fun copyOutput() {
        minecraft?.keyboardHandler?.setClipboard(DevOutput.plainText())
        copiedUntil = System.currentTimeMillis() + 1_500L
        tree.invalidate()
    }

    internal class OutputScroll : Scroll() {
        override fun layoutContent(ctx: LayoutContext) {
            val position = state as ScrollState
            val follow = position.target >= position.max - 0.5f
            super.layoutContent(ctx)
            if (follow && position.target != position.max.toFloat()) position.jumpTo(position.max.toFloat())
        }
    }
}
