package com.soulreturns.features.cosmetics

import kotlinx.serialization.json.JsonObject
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CosmeticStoreTest {
    private val me = UUID(0x4000L, 1)
    private val other = UUID(0x4000L, 2)
    private val stranger = UUID(0x4000L, 3)

    private fun cosmetic(id: String, slot: String = CosmeticSlots.BADGE, kind: String = CosmeticKinds.BADGE) =
        Cosmetic(id, kind, slot, id.uppercase(), "", JsonObject(emptyMap()), emptyMap())

    private fun store(): CosmeticStore = CosmeticStore().also {
        it.setCatalog(1, listOf(cosmetic("badge_dev"), cosmetic("glint_ender", CosmeticSlots.NAME_EFFECT, CosmeticKinds.NAME_GLINT)))
    }

    @Test
    fun `loadouts resolve against the catalog on every read`() {
        val s = CosmeticStore()
        s.setLoadout(other, mapOf("badge" to "badge_dev"))
        assertNull(s.equipped(other, "badge"), "catalog not here yet")
        s.setCatalog(1, listOf(cosmetic("badge_dev")))
        assertEquals("badge_dev", s.equipped(other, "badge")?.id)
        assertNull(s.equipped(other, "name_effect"))
        assertNull(s.equipped(stranger, "badge"))
    }

    @Test
    fun `a loadout naming an unknown cosmetic or slot is harmless`() {
        val s = store()
        s.setLoadout(other, mapOf("badge" to "gone_forever", "hat" to "badge_dev"))
        assertNull(s.equipped(other, "badge"))
        assertEquals("badge_dev", s.equipped(other, "hat")?.id, "unknown slots are kept")
    }

    @Test
    fun `revision moves only when something changed`() {
        val s = store()
        val r0 = s.revision
        s.setLoadout(other, mapOf("badge" to "badge_dev"))
        val r1 = s.revision
        assertNotEquals(r0, r1)
        s.setLoadout(other, mapOf("badge" to "badge_dev"))
        assertEquals(r1, s.revision)
        s.setLoadout(stranger, emptyMap())
        assertEquals(r1, s.revision, "nothing to forget")
        s.setNames(mapOf("Steve" to other))
        val r2 = s.revision
        assertNotEquals(r1, r2)
        s.setNames(mapOf("Steve" to other))
        assertEquals(r2, s.revision)
        s.setCatalog(1, s.catalogEntries())
        assertEquals(r2, s.revision)
    }

    @Test
    fun `by name finds only players the client currently knows`() {
        val s = store()
        s.setLoadout(other, mapOf("badge" to "badge_dev"))
        assertNull(s.equippedByName("Steve", "badge"))
        s.setNames(mapOf("Steve" to other))
        assertEquals("badge_dev", s.equippedByName("Steve", "badge")?.id)
        assertNull(s.equippedByName("steve", "badge"), "exact name")
        s.setNames(emptyMap())
        assertNull(s.equippedByName("Steve", "badge"))
    }

    @Test
    fun `forget keeps the own loadout`() {
        val s = store()
        s.setLoadout(me, mapOf("badge" to "badge_dev"))
        s.setLoadout(other, mapOf("badge" to "badge_dev"))
        s.forget(listOf(me, other), keep = me)
        assertEquals("badge_dev", s.equipped(me, "badge")?.id)
        assertNull(s.equipped(other, "badge"))
        s.forgetAllBut(null)
        assertNull(s.equipped(me, "badge"))
    }

    @Test
    fun `an override beats the loadout per slot and clears cleanly`() {
        val s = store()
        s.setLoadout(other, mapOf("badge" to "badge_dev", "name_effect" to "glint_ender"))
        s.setOverride(other, cosmetic("local_badge"))
        assertEquals("local_badge", s.equipped(other, "badge")?.id)
        assertEquals("glint_ender", s.equipped(other, "name_effect")?.id)
        assertFalse(s.clearOverride(other, "name_effect"))
        assertTrue(s.clearOverride(other, "badge"))
        assertEquals("badge_dev", s.equipped(other, "badge")?.id)
        s.setOverride(me, cosmetic("a"))
        assertTrue(s.clearAllOverrides())
        assertTrue(s.overrides().isEmpty())
    }
}

class LoadoutSyncTest {
    private val me = UUID(0x4000L, 1)
    private val watchedPlayer = UUID(0x4000L, 2)
    private val stranger = UUID(0x4000L, 3)
    private var now = 1_000L
    private val store = CosmeticStore().also {
        it.setCatalog(1, listOf(
            Cosmetic("a", "badge", "badge", "A", "", JsonObject(emptyMap()), emptyMap()),
            Cosmetic("b", "badge", "badge", "B", "", JsonObject(emptyMap()), emptyMap()),
        ))
    }
    private val sync = LoadoutSync(store) { now }
    private val watched = setOf(watchedPlayer)

    @Test
    fun `events apply for self and watched players only`() {
        assertTrue(sync.onEvent(me, mapOf("badge" to "a"), me) { it in watched })
        assertTrue(sync.onEvent(watchedPlayer, mapOf("badge" to "b"), me) { it in watched })
        assertFalse(sync.onEvent(stranger, mapOf("badge" to "a"), me) { it in watched })
        assertEquals("a", store.equipped(me, "badge")?.id)
        assertEquals("b", store.equipped(watchedPlayer, "badge")?.id)
        assertNull(store.equipped(stranger, "badge"))
    }

    @Test
    fun `an empty event unequips`() {
        sync.onEvent(watchedPlayer, mapOf("badge" to "a"), me) { true }
        sync.onEvent(watchedPlayer, emptyMap(), me) { true }
        assertNull(store.equipped(watchedPlayer, "badge"))
    }

    @Test
    fun `a watch response sets added players and clears the absent ones`() {
        store.setLoadout(watchedPlayer, mapOf("badge" to "a"))
        val request = WatchPlanner.Request(listOf(watchedPlayer, stranger), emptyList(), reset = false)
        sync.onWatchResponse(request, startedAt = 2_000, loadouts = mapOf(stranger to mapOf("badge" to "b")), previouslyWatched = emptySet(), self = me)
        assertNull(store.equipped(watchedPlayer, "badge"), "absent means nothing equipped")
        assertEquals("b", store.equipped(stranger, "badge")?.id)
    }

    @Test
    fun `a response already on the wire does not overwrite a newer event`() {
        now = 5_000
        sync.onEvent(watchedPlayer, mapOf("badge" to "b"), me) { true }
        val request = WatchPlanner.Request(listOf(watchedPlayer), emptyList(), reset = false)
        sync.onWatchResponse(request, startedAt = 4_000, loadouts = mapOf(watchedPlayer to mapOf("badge" to "a")), previouslyWatched = emptySet(), self = me)
        assertEquals("b", store.equipped(watchedPlayer, "badge")?.id)
    }

    @Test
    fun `removed players are forgotten and a reset forgets the old set`() {
        val old = UUID(0x4000L, 7)
        store.setLoadout(old, mapOf("badge" to "a"))
        store.setLoadout(me, mapOf("badge" to "a"))
        sync.onWatchResponse(WatchPlanner.Request(listOf(watchedPlayer), emptyList(), reset = true), 2_000, emptyMap(), previouslyWatched = setOf(old, me), self = me)
        assertNull(store.equipped(old, "badge"))
        assertEquals("a", store.equipped(me, "badge")?.id, "own loadout stays")
        store.setLoadout(stranger, mapOf("badge" to "a"))
        sync.onWatchResponse(WatchPlanner.Request(emptyList(), listOf(stranger), reset = false), 3_000, emptyMap(), emptySet(), me)
        assertNull(store.equipped(stranger, "badge"))
    }

    @Test
    fun `own state from me is not newer than an equip answer`() {
        now = 9_000
        sync.markFresh(me)
        store.setLoadout(me, mapOf("badge" to "b"))
        sync.applyOwn(me, startedAt = 8_000, loadout = mapOf("badge" to "a"))
        assertEquals("b", store.equipped(me, "badge")?.id)
        sync.applyOwn(me, startedAt = 9_500, loadout = mapOf("badge" to "a"))
        assertEquals("a", store.equipped(me, "badge")?.id)
    }
}
