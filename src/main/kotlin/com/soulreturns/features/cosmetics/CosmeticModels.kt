package com.soulreturns.features.cosmetics

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** An image the backend serves for a cosmetic: content-addressed, so the hash is also the file name. */
@Serializable
data class CosmeticAsset(val sha256: String, val size: Long)

/**
 * One catalog entry (`GET /cosmetics/catalog`). [kind] picks the renderer, [slot] where it goes; both are
 * open sets, so a cosmetic of a kind or slot this build does not know is kept and simply never drawn.
 * [params] is kind-specific (rule://cosmetics), [assets] maps a key a kind's params refer to onto an image.
 */
@Serializable
data class Cosmetic(
    val id: String,
    val kind: String,
    val slot: String,
    val name: String,
    val description: String = "",
    val params: JsonObject = JsonObject(emptyMap()),
    val assets: Map<String, CosmeticAsset> = emptyMap(),
    /** One short line on how to get it; null or blank = not obtainable (hand-granted): not listed to players who lack it. */
    val unlock: String? = null,
)

/** Where a cosmetic goes. One equipped cosmetic per slot; an open set (strings). */
object CosmeticSlots {
    const val NAME_EFFECT = "name_effect"
    const val BADGE = "badge"
    const val CAPE = "cape"
    const val COMPANION = "companion"

    /** The slots this build knows, in the order the player command and the wardrobe rail list them. */
    val KNOWN = listOf(NAME_EFFECT, BADGE, CAPE, COMPANION)

    fun label(slot: String): String = when (slot) {
        NAME_EFFECT -> "Name effect"
        BADGE -> "Badge"
        CAPE -> "Cape"
        COMPANION -> "Companion"
        else -> slot.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
}

/** Which renderer draws a cosmetic. An open set; see `how to add a kind` in rule://cosmetics. */
object CosmeticKinds {
    const val NAME_GLINT = "name_glint"
    const val BADGE = "badge"
    const val HEAD_CHAIN = "head_chain_companion"
    const val CAPE_TEXTURE = "cape_texture"
}

/** `{slot: cosmeticId}` of one player; empty = wears nothing. */
typealias Loadout = Map<String, String>
