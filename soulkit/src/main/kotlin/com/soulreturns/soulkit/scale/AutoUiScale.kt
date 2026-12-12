package com.soulreturns.soulkit.scale

import com.soulreturns.soulkit.settings.SoulKitSettings
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents
import net.minecraft.client.Minecraft
import org.slf4j.LoggerFactory
import kotlin.math.roundToInt

/**
 * Picks [SoulUi.scale] from the monitor the game window is on, once.
 *
 * [com.soulreturns.soulkit.settings.KitSettings.uiScale] is null in settings that never chose a size. The first client
 * start (the window exists by then, the settings load before it) writes [forMonitorHeight] of the monitor into it, so
 * from then on it is an ordinary fixed number: resizing, fullscreen or another monitor never change it. Settings that
 * already hold a value are untouched; an "Auto" button may re-run the pick ([applyPick]).
 */
public object AutoUiScale {
    /** What [SoulUi.scale] returns while nothing is chosen yet, and when no monitor can be read. */
    public const val FALLBACK: Float = 2f

    /** Monitor height in pixels that maps to scale 1. */
    private const val REFERENCE_HEIGHT = 720f

    private const val STEP = 0.25f

    // Logged at info: this line is the only record of a pick.
    private val logger by lazy { LoggerFactory.getLogger("SoulKit/UiScale") }

    /** [monitorHeightPx] / 720 to the nearest 0.25, within [SoulUi.MIN_SCALE]..[SoulUi.MAX_SCALE]. */
    public fun forMonitorHeight(monitorHeightPx: Int): Float =
        ((monitorHeightPx / REFERENCE_HEIGHT / STEP).roundToInt() * STEP).coerceIn(SoulUi.MIN_SCALE, SoulUi.MAX_SCALE)

    /** First start only; later starts find a value and keep it. SoulKit's entrypoint registers this. */
    internal fun register() {
        ClientLifecycleEvents.CLIENT_STARTED.register { pickIfUnchosen() }
    }

    /** Picks and stores a scale when none is chosen (after the settings were read again, e.g. on a reload). */
    public fun pickIfUnchosen() {
        if (SoulKitSettings.current.uiScale == null) applyPick()
    }

    /** Pick for the current monitor and store it as the player's value. */
    public fun applyPick() {
        val scale = forCurrentMonitor(log = true)
        SoulKitSettings.update { it.copy(uiScale = scale) }
    }

    /** Pick for the monitor the window is on now, [FALLBACK] when it cannot be read. Stores nothing. */
    public fun forCurrentMonitor(log: Boolean = false): Float {
        val monitor = Minecraft.getInstance()?.window?.findBestMonitor()
        val mode = monitor?.currentMode()
        if (monitor == null || mode == null || mode.height <= 0) {
            if (log) logger.warn("[SoulKit/UiScale] No monitor height available; UI scale set to $FALLBACK")
            return FALLBACK
        }
        val scale = forMonitorHeight(mode.height)
        if (log) logger.info("[SoulKit/UiScale] UI scale $scale picked from monitor '${monitor.monitorName()}' (${mode.width}x${mode.height})")
        return scale
    }
}
