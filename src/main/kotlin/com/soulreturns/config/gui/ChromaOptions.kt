package com.soulreturns.config.gui

import com.soulreturns.config.gui.model.CycleOption
import com.soulreturns.config.gui.model.SliderOption
import com.soulreturns.soulkit.settings.ChromaSettings
import com.soulreturns.soulkit.settings.SoulKitSettings

/**
 * The global chroma rows (SoulKit's [ChromaSettings], drawn by SoulKit's `Chroma`): Settings › Interface › Chroma, and
 * any other page that wants the same two controls (the scoreboard's Look). Each call returns a fresh option, so two
 * pages never share widget state.
 */
object ChromaOptions {
    private val ids = listOf(ChromaSettings.SCREEN, ChromaSettings.TOGETHER)

    fun motion(): CycleOption =
        CycleOption(
            "Chroma motion", "Across the screen: one rainbow over the whole screen, every chroma color lines up with its neighbors. All together: one color at a time",
            { ids.indexOf(SoulKitSettings.current.chroma.motion).coerceAtLeast(0) },
            { i -> SoulKitSettings.update { it.copy(chroma = it.chroma.copy(motion = ids[i.coerceIn(0, ids.size - 1)])) } },
            listOf("Across the screen", "All together"), 0,
        )

    fun speed(): SliderOption =
        SliderOption(
            "Chroma speed", "How fast every chroma color moves",
            { SoulKitSettings.current.chroma.speed.toDouble() },
            { v -> SoulKitSettings.update { it.copy(chroma = it.chroma.copy(speed = v.toFloat())) } },
            ChromaSettings.DEFAULT_SPEED.toDouble(), ChromaSettings.MIN_SPEED.toDouble(), ChromaSettings.MAX_SPEED.toDouble(), 0.5,
        )
}
