package com.soulreturns.soulkit.hud

import org.slf4j.LoggerFactory
import java.lang.management.ManagementFactory
import java.util.Locale

/**
 * The HUD layer's own cost per frame (time and bytes allocated on the render thread), logged every 5 s as
 * `[SoulKit/HudFrame] …` while the JVM runs with `-Dsoulkit.hudFrameLog=true` (the test client's frame checks).
 */
internal object HudFrameCost {
    private val enabled = java.lang.Boolean.getBoolean("soulkit.hudFrameLog")
    private val bean = ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean
    private val log = LoggerFactory.getLogger("SoulKit/HudFrame")
    private var frames = 0
    private var nanos = 0L
    private var maxNanos = 0L
    private var bytes = 0L
    private var since = System.currentTimeMillis()

    fun allocated(): Long = if (enabled) bean?.currentThreadAllocatedBytes ?: 0L else 0L

    fun add(ns: Long, allocated: Long) {
        if (!enabled) return
        frames++
        nanos += ns
        bytes += allocated
        if (ns > maxNanos) maxNanos = ns
        val now = System.currentTimeMillis()
        if (now - since < 5000) return
        log.info(
            String.format(
                Locale.ROOT, "[SoulKit/HudFrame] avg %.3f ms (max %.3f) · %.0f B/frame · %d frames",
                nanos / 1e6 / frames, maxNanos / 1e6, bytes.toDouble() / frames, frames,
            ),
        )
        frames = 0
        nanos = 0
        maxNanos = 0
        bytes = 0
        since = now
    }
}
