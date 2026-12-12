package com.soulreturns.config.migrations

import com.soulreturns.soulkit.settings.AdoptedSettings
import com.soulreturns.soulkit.settings.SoulFont
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Version 25: the UI scale, both fonts and chroma motion and speed moved to SoulKit's settings
 * (`config/soulkit/config.json`). [extract] reads them from a version-24 file for [com.soulreturns.config.ConfigManager]
 * to hand over ([com.soulreturns.soulkit.settings.SoulKitSettings.adopt]); [migrate] drops them from Soul's file.
 * The handover is saved before Soul's file is, so a crash in between keeps the old file and repeats this harmlessly.
 */
object SoulKitHandoffMigration {
    /** The version this step migrates from. */
    const val FROM = 24

    /** The values a version-24 file stored; null where it had none (or one that does not read). */
    fun extract(root: Map<String, JsonElement>): AdoptedSettings {
        val general = root["general"] as? JsonObject
        val chroma = root["chroma"] as? JsonObject
        fun number(o: JsonObject?, key: String) = (o?.get(key) as? JsonPrimitive)?.takeUnless { it.isString }
        return AdoptedSettings(
            uiScale = number(general, "uiScale")?.floatOrNull,
            hudFont = number(general, "fontChoice")?.intOrNull?.let(SoulFont::ofIndex),
            menuFont = number(general, "menuFontChoice")?.intOrNull?.let(SoulFont::ofIndex),
            chromaMotion = (chroma?.get("motion") as? JsonPrimitive)?.takeIf { it.isString }?.content,
            chromaSpeed = number(chroma, "speed")?.floatOrNull,
        )
    }

    fun migrate(root: Map<String, JsonElement>): Map<String, JsonElement> {
        val general = root["general"] as? JsonObject
        val out = root - "chroma"
        return if (general == null) out else out + ("general" to JsonObject(general - "uiScale" - "fontChoice" - "menuFontChoice"))
    }
}
