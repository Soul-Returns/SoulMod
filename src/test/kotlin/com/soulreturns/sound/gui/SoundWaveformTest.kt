package com.soulreturns.sound.gui

import com.soulreturns.sound.DecodedClip
import kotlin.test.Test
import kotlin.test.assertContentEquals

class SoundWaveformTest {
    @Test
    fun stereoPeaksUseBothChannelsAndTreatNegativeFullScaleAsLoudest() {
        val stereo = DecodedClip(48_000, 2, shortArrayOf(0, 0, 0, Short.MIN_VALUE, 16_384, 0, 0, 1))
        assertContentEquals(floatArrayOf(1f, 0.5f), peaks(stereo, 2))
    }

    @Test
    fun veryShortClipsFillTheStripWithoutBleedingAcrossFrames() {
        val tiny = DecodedClip(48_000, 1, shortArrayOf(0, 7))
        assertContentEquals(floatArrayOf(0f, 0f, 1f, 1f), peaks(tiny, 4))
        val silent = DecodedClip(48_000, 1, shortArrayOf(0, 0, 0))
        assertContentEquals(floatArrayOf(0f, 0f), peaks(silent, 2))
    }
}
