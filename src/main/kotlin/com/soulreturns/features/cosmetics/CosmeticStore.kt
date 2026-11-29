package com.soulreturns.features.cosmetics

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * What the client knows: the catalog, the loadouts of watched players and of self, the local dev
 * overrides and the name index. In memory, thread-safe, no IO: [Cosmetics] reads it per frame.
 *
 * A loadout names cosmetics by id and is resolved against the catalog on every read, so a catalog that
 * arrives (or changes) after the loadouts needs no re-application. A loadout id the catalog does not
 * hold resolves to nothing.
 */
internal class CosmeticStore {
    private val revisionCounter = AtomicInteger()

    @Volatile private var catalog: Map<String, Cosmetic> = emptyMap()

    @Volatile var catalogVersion: Long = 0
        private set

    private val loadouts = ConcurrentHashMap<UUID, Loadout>()

    /** Local dev overrides: whole cosmetics per slot, never sent anywhere. */
    private val overrides = ConcurrentHashMap<UUID, Map<String, Cosmetic>>()

    @Volatile private var names: Map<String, UUID> = emptyMap()

    val revision: Int get() = revisionCounter.get()

    fun bump() {
        revisionCounter.incrementAndGet()
    }

    // ------------------------------------------------------------------ catalog

    fun setCatalog(version: Long, entries: List<Cosmetic>) {
        val next = HashMap<String, Cosmetic>(entries.size * 2)
        for (entry in entries) next[entry.id] = entry
        if (next == catalog && version == catalogVersion) return
        catalog = next
        catalogVersion = version
        bump()
    }

    fun cosmetic(id: String): Cosmetic? = catalog[id]

    fun catalogEntries(): List<Cosmetic> = catalog.values.sortedBy { it.id }

    // ------------------------------------------------------------------ loadouts

    /** Replace [uuid]'s loadout; an empty one forgets the player. Bumps the revision only on a change. */
    fun setLoadout(uuid: UUID, loadout: Loadout) {
        val changed = if (loadout.isEmpty()) loadouts.remove(uuid) != null else loadouts.put(uuid, loadout) != loadout
        if (changed) bump()
    }

    /** Forget loadouts of [uuids] (they left the watch set). */
    fun forget(uuids: Collection<UUID>, keep: UUID?) {
        var changed = false
        for (uuid in uuids) if (uuid != keep && loadouts.remove(uuid) != null) changed = true
        if (changed) bump()
    }

    /** Forget everything except [keep]'s own loadout (leaving a server, a world change). */
    fun forgetAllBut(keep: UUID?) {
        var changed = false
        val it = loadouts.keys.iterator()
        while (it.hasNext()) {
            if (it.next() != keep) {
                it.remove()
                changed = true
            }
        }
        if (changed) bump()
    }

    fun loadout(uuid: UUID): Loadout = loadouts[uuid] ?: emptyMap()

    fun loadoutCount(): Int = loadouts.size

    // ------------------------------------------------------------------ overrides

    fun setOverride(uuid: UUID, cosmetic: Cosmetic) {
        overrides.merge(uuid, mapOf(cosmetic.slot to cosmetic)) { old, add -> old + add }
        bump()
    }

    /** Clear one slot (or every slot when [slot] is null) of [uuid]'s override; true when something was removed. */
    fun clearOverride(uuid: UUID, slot: String?): Boolean {
        val old = overrides[uuid] ?: return false
        if (slot == null) overrides.remove(uuid)
        else {
            if (slot !in old) return false
            val rest = old - slot
            if (rest.isEmpty()) overrides.remove(uuid) else overrides[uuid] = rest
        }
        bump()
        return true
    }

    fun clearAllOverrides(): Boolean {
        if (overrides.isEmpty()) return false
        overrides.clear()
        bump()
        return true
    }

    fun overrides(): Map<UUID, Map<String, Cosmetic>> = overrides.toMap()

    // ------------------------------------------------------------------ names

    /** The players the client currently knows, by exact name (tab list and level). */
    fun setNames(index: Map<String, UUID>) {
        if (index == names) return
        names = index
        bump()
    }

    fun uuidByName(name: String): UUID? = names[name]

    fun knownNames(): Map<String, UUID> = names

    // ------------------------------------------------------------------ reads

    fun equipped(uuid: UUID, slot: String): Cosmetic? {
        overrides[uuid]?.get(slot)?.let { return it }
        val id = loadouts[uuid]?.get(slot) ?: return null
        return catalog[id]
    }

    fun equippedByName(name: String, slot: String): Cosmetic? = names[name]?.let { equipped(it, slot) }
}
