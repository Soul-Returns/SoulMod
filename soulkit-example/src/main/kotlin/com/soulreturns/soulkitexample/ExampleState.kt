package com.soulreturns.soulkitexample

import com.soulreturns.soulkit.ui.state
import net.minecraft.client.Minecraft

/**
 * The example's settings. Each value is a SoulKit `KitState`: the screen's controls bind to it (`toggle(state, …)`,
 * `slider(state, …)`) and the HUD reads it with `peek()` when it draws, so a change shows in both at once.
 * They live in memory only; a real mod would also save them (SoulKit has no settings store for mods).
 */
object ExampleSettings {
    /** Whether the tracker is on the HUD. */
    val hudOn = state(true)

    /** Whether the tracker draws a card behind its content. */
    val background = state(true)

    /** The card's opacity, percent. */
    val opacity = state(85.0)

    /** How the tracker orders its rows: "Count" or "Name". */
    val sortBy = state("Count")

    /** Whether time spent in the air is counted. */
    val countAir = state(true)

    /** Puts every value back to its default. */
    fun reset() {
        hudOn.value = true
        background.value = true
        opacity.value = 85.0
        sortBy.value = "Count"
        countAir.value = true
    }
}

/** What the tracker counts: seconds sprinting, seconds in the air (client ticks) and clicks on the screen's button. */
object ExampleCounters {
    private const val TICKS_PER_SECOND = 20L

    @Volatile
    private var sprintTicks = 0L

    @Volatile
    private var airTicks = 0L

    /** Clicks on "Count a click"; a state so the screen shows the number live. */
    val clicks = state(0)

    /** Seconds spent sprinting. */
    fun sprintSeconds(): Long = sprintTicks / TICKS_PER_SECOND

    /** Seconds spent in the air. */
    fun airSeconds(): Long = airTicks / TICKS_PER_SECOND

    /** Called every client tick. */
    fun tick(mc: Minecraft) {
        val player = mc.player ?: return
        if (player.isSprinting) sprintTicks++
        if (ExampleSettings.countAir.peek() && !player.onGround()) airTicks++
    }

    /** Back to zero (the tracker's Reset button). */
    fun reset() {
        sprintTicks = 0
        airTicks = 0
        clicks.value = 0
    }
}
