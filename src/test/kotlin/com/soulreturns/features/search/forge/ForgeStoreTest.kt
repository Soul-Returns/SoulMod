package com.soulreturns.features.search.forge

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The `forge` stats payload: version 3 adds the per-goal marks; a real version 2 bucket loads and keeps everything. */
class ForgeStoreTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun v2() = json.decodeFromString(ForgeProfileData.serializer(), javaClass.getResource("/forge/forge-profile-v2.json")!!.readText())

    @Test
    fun aVersion2BucketMigratesToVersion3WithNoMarksAndNothingElseChanged() {
        val old = v2()
        assertEquals(2, old.version)
        assertEquals(7, old.slots.size)
        assertTrue(old.marks.isEmpty())
        val migrated = old.migrated()
        assertEquals(ForgeProfileData.VERSION, migrated.version)
        assertEquals(3, migrated.version)
        assertEquals(old.copy(version = 3), migrated)
        assertSame(migrated, migrated.migrated())
        // Slots written before keep their meaning (version 2 rows: stored end times and sources).
        assertEquals(old.slots, migrated.slots)
        assertTrue(migrated.slots.all { it.source == ForgeProcesses.API })
    }

    @Test
    fun marksArePerGoalAndRoundTrip() {
        val data = v2().migrated()
            .withMark("SAPPHIRE_POLISHED_DRILL_ENGINE", "RUBY_POLISHED_DRILL_ENGINE", 1)
            .withMark("SAPPHIRE_POLISHED_DRILL_ENGINE", "DRILL_ENGINE", 2)
            .withMark("TITANIUM_DRILL_4", "DRILL_ENGINE", 7)
        assertEquals(mapOf("RUBY_POLISHED_DRILL_ENGINE" to 1L, "DRILL_ENGINE" to 2L), data.marks["SAPPHIRE_POLISHED_DRILL_ENGINE"])
        assertEquals(mapOf("DRILL_ENGINE" to 7L), data.marks["TITANIUM_DRILL_4"])
        // Picking another goal keeps the old goal's marks.
        val other = data.copy(goal = "TITANIUM_DRILL_4")
        assertEquals(data.marks, other.marks)
        val round = json.decodeFromString(ForgeProfileData.serializer(), json.encodeToString(ForgeProfileData.serializer(), other))
        assertEquals(other, round)
        // 0 clears a mark; a goal without marks leaves the map.
        val cleared = data.withMark("TITANIUM_DRILL_4", "DRILL_ENGINE", 0).withMark("SAPPHIRE_POLISHED_DRILL_ENGINE", "DRILL_ENGINE", 0)
        assertEquals(setOf("SAPPHIRE_POLISHED_DRILL_ENGINE"), cleared.marks.keys)
        assertEquals(mapOf("RUBY_POLISHED_DRILL_ENGINE" to 1L), cleared.marks["SAPPHIRE_POLISHED_DRILL_ENGINE"])
    }

    @Test
    fun aVersion1FileMigratesToo() {
        val v1 = json.decodeFromString(ForgeProfileData.serializer(), javaClass.getResource("/forge/forge-profile-v1.json")!!.readText())
        assertEquals(1, v1.version)
        val migrated = v1.migrated()
        assertEquals(3, migrated.version)
        assertEquals(v1.slots, migrated.slots) // version 1 rows (empty source) keep loading as approximations
        assertTrue(migrated.marks.isEmpty())
    }
}
