package com.soulreturns.features.dev

import com.soulreturns.api.LocationApi
import com.soulreturns.features.dungeons.DungeonRunState
import com.soulreturns.features.dungeons.map.DungeonGrid
import com.soulreturns.features.dungeons.map.DungeonMapItemScanner
import com.soulreturns.features.party.PartyManager
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

/**
 * What the dev-only `soul-devbridge` mod reads from Soul: what Soul's features think (party and dungeon roster,
 * dungeon rooms and map markers, [DevState] providers). The bridge runs without Soul and reads everything else
 * itself; this is optional context it shows when Soul is installed. That jar is installed once while Soul updates
 * itself, so this stays small and stable: any removed or changed member or meaning bumps [VERSION], and a bridge built
 * for another version leaves Soul's state out instead of crashing the game. Adding a member keeps the version.
 * Nothing here reads state until called.
 */
object DevBridgeApi {
    /** Read reflectively by the bridge at startup (a `const` would be inlined into its own jar). 2: the bridge reads packets, text, items and places itself. */
    const val VERSION = 2

    private fun dump(value: Any?): JsonElement = PacketJson.dump(value)

    /**
     * Party as Soul knows it: the dungeon roster (tab order, class, dead, last map-marker position
     * in world coordinates and when it was read) and the Hypixel party. Client thread.
     */
    fun party(): JsonElement {
        val now = System.currentTimeMillis()
        val roster =
            DungeonRunState.players.filterNotNull().map { p ->
                linkedMapOf(
                    "name" to p.name,
                    "uuid" to p.uuid?.toString(),
                    "class" to p.dungeonClass.displayName,
                    "dead" to p.isDead,
                    "map" to p.mapWorld?.let { w -> linkedMapOf("x" to w[0], "z" to w[1], "yaw" to w[2], "age_ms" to now - p.mapAt) },
                )
            }
        val party = PartyManager.getPartyState()
        return dump(
            linkedMapOf(
                "in_dungeon" to LocationApi.inDungeon,
                "floor" to DungeonRunState.floor.shortName.ifEmpty { null },
                "in_run" to DungeonRunState.inRun,
                "dungeon_roster" to roster,
                "in_party" to (party != null),
                "leader" to party?.leader?.name,
                "members" to PartyManager.getMemberNames(),
            ),
        )
    }

    /** The identified dungeon room at a world position, or null. Client thread. */
    fun dungeonRoom(x: Double, z: Double): JsonElement {
        if (!LocationApi.inDungeon) return JsonNull
        val room = DungeonGrid.roomAtWorld(x, z) ?: return JsonNull
        return dump(linkedMapOf("name" to room.roomName, "id" to room.roomId, "type" to room.type.name, "explored" to room.explored))
    }

    /** The dungeon map item's decorations, or null without a map. Client thread. */
    fun mapMarkers(): JsonElement = dump(DungeonMapItemScanner.markerSnapshot())

    fun stateNames(): List<String> = DevState.names()

    /** One [DevState] provider as JSON. Client thread. */
    fun state(name: String): JsonElement = dump(DevState.read(name))
}
