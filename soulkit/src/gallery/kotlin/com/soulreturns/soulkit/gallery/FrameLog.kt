package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.ui.KitScreen
import org.slf4j.LoggerFactory
import java.util.Locale

/**
 * Logs a gallery screen's library frame cost every 5 s as `[SoulKit/Frame] page=<what> …` (frame time, max, bytes
 * allocated per frame, nodes drawn and replayed): the numbers the gallery's checks read from `latest.log`.
 */
internal class FrameLog(private val what: () -> String) {
    private var last = Motion.now()

    /** Call from the screen's `tick()`. */
    fun tick(screen: KitScreen) {
        val now = Motion.now()
        val d = screen.tree.drawer
        val stats = screen.stats
        if (d.probe == null) d.probe = stats::allocated
        if (now - last < 5000 || stats.windowFrames < 60) return
        last = now
        LOG.info(
            String.format(
                Locale.ROOT,
                "[SoulKit/Frame] page=%s scale=%.2f avg %.3f ms (max %.3f) · %.0f B/frame avg · %d/%d frames allocated nothing" +
                    " · last frame: %d nodes drawn, %d replayed, %d B allocated while replaying",
                what(), SoulUi.scale, stats.averageMs, stats.maxMs, stats.averageBytes, stats.zeroAllocFrames, stats.windowFrames,
                d.recordedNodes, d.replayedNodes, d.replayBytes,
            ),
        )
    }

    private companion object {
        val LOG = LoggerFactory.getLogger("SoulKit/Gallery")
    }
}
