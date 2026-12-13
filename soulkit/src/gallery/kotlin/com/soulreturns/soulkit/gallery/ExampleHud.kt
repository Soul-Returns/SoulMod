package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitHud
import com.soulreturns.soulkit.ui.KitNumbers
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.TimeStyle
import com.soulreturns.soulkit.ui.Toast
import com.soulreturns.soulkit.ui.countdown
import com.soulreturns.soulkit.ui.elapsedTime
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.progressBar
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component

/**
 * The HUD example: a tracker panel at the left edge (title, rows with icons and values, a progress bar, a run timer
 * and a countdown) added to [KitHud] as a part, and a HUD toast. `/soulkit hud-parts` toggles both, `/soulkit hud-off`
 * removes them.
 */
internal object HudExample {
    private const val KEY = "soulkit-example-tracker"

    private var on = false
    private var toast: Toast? = null

    /** Adds the panel and the toast, or removes them when they are shown. */
    fun toggle() {
        if (on) remove() else add()
    }

    private fun add() {
        on = true
        val started = System.currentTimeMillis()
        val ends = started + RUN_MS
        KitHud.add(KEY) { tracker(started, ends) }
        toast = KitHud.toasts.push(
            "HUD example on",
            "A tracker panel at the left. /soulkit hud-parts again (or /soulkit hud-off) removes it.",
            icon("monitor"),
            Tokens.Tint.VIOLET,
            durationMs = 8000,
        )
    }

    /** Removes the panel and dismisses the toast (nothing happens when they are not shown). */
    fun remove() {
        on = false
        KitHud.remove(KEY)
        toast?.dismiss()
        toast = null
    }

    private fun KitBuilder.tracker(started: Long, ends: Long) {
        stack(alignX = Align.START, alignY = Align.CENTER) {
            surface(SurfaceStyle.WINDOW, gap = 8) {
                row(gap = 8) {
                    icon(icon("pick"), 15, Tokens.Tint.VIOLET)
                    text("Nucleus run", Tokens.Type.TITLE).grow()
                    chip("Live", Tokens.Tint.AMBER, dot = true)
                }
                for (r in ROWS) {
                    row(gap = 8) {
                        icon(icon(r.icon), 13, r.tint)
                        text(r.label, Tokens.Type.BODY, Tokens.Text.SECONDARY).grow()
                        text(r.value, Tokens.Type.BODY, r.valueColor)
                    }
                }
                progressBar(0.6f, "Crystals 3 / 5", Tokens.Tint.VIOLET)
                row(gap = 8) {
                    icon(icon("clock"), 13, Tokens.Text.DIM)
                    text("Run time", Tokens.Type.BODY, Tokens.Text.SECONDARY).grow()
                    elapsedTime(started, TimeStyle.CLOCK, Tokens.Type.BODY, Tokens.Text.STRONG)
                }
                row(gap = 8) {
                    icon(icon("bell"), 13, Tokens.Tint.AMBER)
                    text("Pass closes in", Tokens.Type.BODY, Tokens.Text.SECONDARY).grow()
                    countdown(ends, TimeStyle.CLOCK, Tokens.Type.BODY, Tokens.Tint.AMBER)
                }
                text("/soulkit hud-off removes this", Tokens.Type.SMALL, Tokens.Text.FAINT)
            }.pad(14, 12, 14, 12).fixedWidth(236)
        }.pad(14, 0, 0, 0)
    }

    private class Row(val icon: String, val tint: Int, val label: String, val value: String, val valueColor: Int)

    private const val RUN_MS = 10 * 60 * 1000L

    private val ROWS = listOf(
        Row("gem", Tokens.Tint.GREEN, "Jade crystal", "Placed", Tokens.State.OK),
        Row("gem", Tokens.Tint.AMBER, "Amber crystal", "Placed", Tokens.State.OK),
        Row("gem", Tokens.Tint.CYAN, "Sapphire crystal", "Missing", Tokens.State.DANGER),
        Row("pick", Tokens.Tint.BLUE, "Gemstone powder", "+" + KitNumbers.grouped(12_480L), Tokens.Text.STRONG),
        Row("coins", Tokens.Tint.AMBER, "Profit", KitNumbers.grouped(1_420_000L), Tokens.Text.STRONG),
    )

    /**
     * What the `hud-parts` example opens: nothing to see; it closes itself on the next client tick, so the world shows with
     * the HUD parts over it (from the gallery too).
     */
    class Closer : KitScreen(Component.literal("SoulKit HUD example")) {
        private var gone = false
        private var scheduled = false

        override val backdrop: Boolean = false

        override fun KitBuilder.build() {}

        override fun extractBlurredBackground(g: GuiGraphicsExtractor) {
            // Nothing over the world for the frame it is open.
        }

        override fun init() {
            super.init()
            if (scheduled) return
            scheduled = true
            Minecraft.getInstance().schedule { if (!gone) onClose() }
        }

        override fun removed() {
            gone = true
            super.removed()
        }
    }
}
