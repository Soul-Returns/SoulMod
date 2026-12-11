package com.soulreturns.config.migrations

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Version 24: the owner's chat defaults (2026-12-11), applied once to every existing player as well: timestamps off,
 * channel tabs, right-click copy and compact chat (60 s) on, 100,000 messages kept, sending through Soul and the
 * Messages window on, and the Teleport blocked hider present and on. The Soul chat switch keeps the player's choice;
 * chat heights are Minecraft's own options and stay as they are.
 */
internal object ChatDefaultsMigration {
    private const val TELEPORT_BLOCKED = "teleport_blocked"

    fun migrate(root: Map<String, JsonElement>): Map<String, JsonElement> {
        val general = (root["general"] as? JsonObject) ?: JsonObject(emptyMap())
        val hiders = (general["chatHiders"] as? JsonArray)?.filterNot { it.kind() == TELEPORT_BLOCKED } ?: emptyList()
        val teleport = JsonObject(mapOf("kind" to JsonPrimitive(TELEPORT_BLOCKED), "enabled" to JsonPrimitive(true)))
        val nextGeneral = general + mapOf(
            "chatTimestamps" to JsonPrimitive("off"),
            "chatTabs" to JsonPrimitive(true),
            "chatCopy" to JsonPrimitive(true),
            "compactChat" to JsonPrimitive(true),
            "compactChatSeconds" to JsonPrimitive(60),
            "chatHistory" to JsonPrimitive(100_000),
            "chatHiders" to JsonArray(listOf(teleport) + hiders),
        )
        val messages = (root["messages"] as? JsonObject) ?: JsonObject(emptyMap())
        val nextMessages = messages + mapOf("throughSoul" to JsonPrimitive(true), "window" to JsonPrimitive(true))
        return root + mapOf("general" to JsonObject(nextGeneral), "messages" to JsonObject(nextMessages))
    }

    private fun JsonElement.kind(): String? = ((this as? JsonObject)?.get("kind") as? JsonPrimitive)?.content
}
