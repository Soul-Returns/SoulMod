package com.soulreturns.config.migrations

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Version 23: Chat settings (mocks/chat/). The Crystal Nucleus "Hide 'There are blocks in the way!'" part is gone
 * for the Teleport blocked message hider, which hides the line everywhere: a file that had it acting (the compact
 * nucleus chat master and the part both on) gets the hider in `general.chatHiders`. `mining.nucleus.hideBlocksInWay`
 * is dropped either way.
 *
 * Channel tabs and timestamps became options (default off) that also work with Minecraft's chat; a player who had the
 * Soul chat on keeps the look they had: `general.chatTabs` on and `general.chatTimestamps` `open`.
 */
internal object ChatSettingsMigration {
    private const val TELEPORT_BLOCKED = "teleport_blocked"

    fun migrate(root: Map<String, JsonElement>): Map<String, JsonElement> {
        var out = root
        val mining = root["mining"] as? JsonObject
        val nucleus = mining?.get("nucleus") as? JsonObject
        var addHider = false
        if (mining != null && nucleus != null) {
            addHider = nucleus.flag("compactChat") && nucleus.flag("hideBlocksInWay")
            out = out + ("mining" to JsonObject(mining + ("nucleus" to JsonObject(nucleus - "hideBlocksInWay"))))
        }

        val general = (root["general"] ?: JsonObject(emptyMap())) as? JsonObject ?: return out
        var next: Map<String, JsonElement> = general
        if (general.flag("soulChat")) next = next + mapOf("chatTabs" to JsonPrimitive(true), "chatTimestamps" to JsonPrimitive("open"))
        if (addHider) {
            val hiders = (general["chatHiders"] ?: JsonArray(emptyList())) as? JsonArray
            val present = hiders?.any { ((it as? JsonObject)?.get("kind") as? JsonPrimitive)?.content == TELEPORT_BLOCKED } ?: true
            if (hiders != null && !present) {
                next = next + ("chatHiders" to JsonArray(hiders + JsonObject(mapOf("kind" to JsonPrimitive(TELEPORT_BLOCKED), "enabled" to JsonPrimitive(true)))))
            }
        }
        return if (next === general) out else out + ("general" to JsonObject(next))
    }

    private fun Map<String, JsonElement>.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull ?: false
}
