package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.settings.AdoptedSettings
import com.soulreturns.soulkit.settings.ChromaSettings
import com.soulreturns.soulkit.settings.SoulFont
import com.soulreturns.soulkit.settings.SoulKitSettings
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.DropdownOption
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.dropdown
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.slider

// The samples of settings.md.

// region read
fun scaledWidth(px: Int): Float =
    // Read at the point of use, every time: never keep SoulKitSettings.current (or a part of it) in a field.
    px * SoulUi.scale

fun chromaIsTogether(): Boolean = SoulKitSettings.current.chroma.motion == ChromaSettings.TOGETHER
// endregion

// region rows
private val FONTS = SoulFont.entries.map { DropdownOption(it, it.label) }

// SoulKit's settings are no KitState: after a change, rebuild the tree yourself.
fun KitBuilder.interfaceRows(tree: KitTree) {
    row(gap = 10) {
        text("Reduce motion", Tokens.Type.BODY).grow()
        toggle(SoulKitSettings.current.reduceMotion, "Reduce motion") { on ->
            SoulKitSettings.update { it.copy(reduceMotion = on) }
            tree.invalidate()
        }
    }
    row(gap = 10) {
        text("HUD font", Tokens.Type.BODY).grow()
        dropdown(SoulKitSettings.current.hudFont, FONTS, "HUD font") { font ->
            SoulKitSettings.update { it.copy(hudFont = font) }
            tree.invalidate()
        }
    }
    row(gap = 10) {
        text("Chroma speed", Tokens.Type.BODY).grow()
        val speed = SoulKitSettings.current.chroma.speed.toDouble()
        slider(speed, ChromaSettings.MIN_SPEED.toDouble(), ChromaSettings.MAX_SPEED.toDouble(), step = 0.5, label = "Chroma speed") { v ->
            SoulKitSettings.update { it.copy(chroma = it.chroma.copy(speed = v.toFloat())) }
            tree.invalidate()
        }
    }
}
// endregion

// region listen
fun watchSettings(relayout: () -> Unit) {
    // Every change, from your rows, another mod's or a reload; on the thread that made it.
    SoulKitSettings.addListener { old, new ->
        if (old.uiScale != new.uiScale || old.hudFont != new.hudFont) relayout()
    }
}
// endregion

// region adopt
/** What your mod stored before SoulKit kept these settings. */
class OldInterfaceConfig(val scale: Float?, val font: String?, val chromaSpeed: Float?)

fun handOverInterface(old: OldInterfaceConfig): Boolean =
    // Takes each value only where SoulKit's file has none; false = not saved, keep yours and try again next start.
    SoulKitSettings.adopt(
        AdoptedSettings(
            uiScale = old.scale,
            hudFont = old.font?.let { SoulFont.ofId(it) },
            chromaSpeed = old.chromaSpeed,
        ),
    )
// endregion
