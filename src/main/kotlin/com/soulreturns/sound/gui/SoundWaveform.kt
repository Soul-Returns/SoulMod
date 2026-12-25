package com.soulreturns.sound.gui

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitState
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.state
import com.soulreturns.sound.CustomClips
import com.soulreturns.sound.CustomSound
import com.soulreturns.sound.DecodedClip
import kotlin.math.abs
import kotlin.math.roundToInt

internal class SoundWaveform {
    private val cache = HashMap<String, KitState<FloatArray?>>()

    fun remove(id: String) {
        cache.remove(id)
    }

    fun strip(ui: KitBuilder, sound: CustomSound?) {
        val data = sound?.let {
            cache.getOrPut(it.id) {
                val levels = state<FloatArray?>(null)
                CustomClips.get(it.id)?.thenAccept { clip -> levels.value = peaks(clip, BARS) }
                levels
            }
        }
        ui.scope {
            val levels = data?.value
            custom(244, 46, Redraw.ON_CHANGE) { d, node ->
                val mid = node.y + node.h / 2
                d.panel(node.x, node.y, node.x + node.w, node.y + node.h, Tokens.Radius.CONTROL, d.theme.surfaceField)
                if (levels == null) {
                    d.panel(node.x + 12, mid - 1, node.x + node.w - 12, mid + 1, 1f, d.theme.surfaceControlHover)
                } else {
                    val start = node.x + (node.w - BARS * 3) / 2
                    val height = node.h / 2 - 6
                    for (i in 0 until BARS) {
                        val x = start + i * 3
                        val half = (levels[i] * height).roundToInt().coerceAtLeast(1)
                        d.panel(x, mid - half, x + 2, mid + half, 1f, d.theme.accentLight)
                    }
                }
            }.label(if (levels == null) "Sound level" else "Sound waveform")
        }
    }

    private companion object {
        const val BARS = 74
    }
}

/** Sample a bounded number of frames per bar, including both channels of a stereo clip. */
internal fun peaks(clip: DecodedClip, bars: Int): FloatArray {
    val levels = FloatArray(bars)
    if (clip.frames == 0) return levels
    var max = 1
    for (bar in levels.indices) {
        val first = bar * clip.frames / bars
        val end = maxOf(first + 1, (bar + 1) * clip.frames / bars)
        val step = (end - first + 255) / 256
        var peak = 0
        for (frame in first until end step step) {
            for (channel in 0 until clip.channels) {
                peak = maxOf(peak, abs(clip.pcm[frame * clip.channels + channel].toInt()))
            }
        }
        levels[bar] = peak.toFloat()
        max = maxOf(max, peak)
    }
    for (i in levels.indices) levels[i] /= max.toFloat()
    return levels
}
