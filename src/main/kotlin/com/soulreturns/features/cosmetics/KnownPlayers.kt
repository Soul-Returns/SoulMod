package com.soulreturns.features.cosmetics

import net.minecraft.client.Minecraft
import java.util.UUID

/**
 * The players the client currently knows: entities in the level and every tab-list entry (also unlisted
 * ones). Client thread only.
 *
 * @property inLevel uuid to name of the player entities in the level.
 * @property tabOnly uuid to name of tab entries that have no entity (far away, other instance of a lobby).
 */
internal class KnownPlayers(val inLevel: Map<UUID, String>, val tabOnly: Map<UUID, String>, val self: UUID?, val selfName: String?) {

    /** Real players only (uuid version 4), in the level first: what the watch tracker asks the backend about. */
    fun watchOrder(): List<UUID> = inLevel.keys.filter(::isRealPlayer) + tabOnly.keys.filter(::isRealPlayer)

    /** Exact name to uuid of the real players, plus self whatever its uuid version (an offline test account is not v4). */
    fun nameIndex(): Map<String, UUID> {
        val out = HashMap<String, UUID>()
        for ((uuid, name) in tabOnly) if (isRealPlayer(uuid)) out[name] = uuid
        for ((uuid, name) in inLevel) if (isRealPlayer(uuid)) out[name] = uuid
        if (self != null && selfName != null) out[selfName] = self
        return out
    }

    /** Every known player of any uuid version (Hypixel NPCs are v2), by lower-case name, for the dev override. */
    fun anyByName(name: String): UUID? {
        val lower = name.lowercase()
        for ((uuid, n) in inLevel) if (n.lowercase() == lower) return uuid
        for ((uuid, n) in tabOnly) if (n.lowercase() == lower) return uuid
        if (selfName?.lowercase() == lower) return self
        return null
    }

    fun nameOf(uuid: UUID): String? = inLevel[uuid] ?: tabOnly[uuid] ?: if (uuid == self) selfName else null

    companion object {
        fun isRealPlayer(uuid: UUID): Boolean = uuid.version() == 4

        fun collect(mc: Minecraft): KnownPlayers {
            val inLevel = LinkedHashMap<UUID, String>()
            mc.level?.let { level -> for (p in level.players()) inLevel[p.uuid] = p.gameProfile.name }
            val tabOnly = LinkedHashMap<UUID, String>()
            mc.player?.connection?.onlinePlayers?.let { entries ->
                for (info in entries) {
                    val uuid = info.profile.id
                    if (uuid !in inLevel) tabOnly[uuid] = info.profile.name
                }
            }
            return KnownPlayers(inLevel, tabOnly, mc.user?.profileId, mc.user?.name)
        }
    }
}
