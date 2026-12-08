package com.soulreturns.config.migrations

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Version 22: the dungeon map redesign (S-123, mocks/dungeon-map/). Room labels lay themselves out (one centered
 * block that always fits), so the placement and fitting options are gone: `mapRoundedCorners`,
 * `mapSecretsPosition`, `mapNamePosition`, `mapCenterPair`, `mapSecretsAboveName`, `mapCenterNamelessRooms`,
 * `mapAutoScaleNames`. Your own marker is always an arrow (`mapPlayerHeadSelf` is gone, its look is the new
 * `mapSelfStyle`). Secret sync is always on, so `secretsSyncEnabled` is gone.
 *
 * `mapTextScale` used to act only with auto-scale off; it now always applies, so a scale stored while auto-scale
 * was on (inert, the player saw 1×) becomes 1 and the map keeps the size the player saw.
 */
internal object DungeonMapRedesignMigration {
    private val RETIRED = listOf(
        "mapRoundedCorners", "mapSecretsPosition", "mapNamePosition", "mapCenterPair", "mapSecretsAboveName",
        "mapCenterNamelessRooms", "mapAutoScaleNames", "mapPlayerHeadSelf", "secretsSyncEnabled",
    )

    fun migrate(root: Map<String, JsonElement>): Map<String, JsonElement> {
        val dungeons = root["dungeons"] as? JsonObject ?: return root
        var next: Map<String, JsonElement> = dungeons
        val autoScale = (dungeons["mapAutoScaleNames"] as? JsonPrimitive)?.booleanOrNull ?: true
        if (autoScale && "mapTextScale" in dungeons) next = next + ("mapTextScale" to JsonPrimitive(1.0))
        next = next - RETIRED.toSet()
        return root + ("dungeons" to JsonObject(next))
    }
}
