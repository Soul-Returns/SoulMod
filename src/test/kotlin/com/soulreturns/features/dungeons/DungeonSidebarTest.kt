package com.soulreturns.features.dungeons

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DungeonSidebarTest {
    @Test
    fun readsTheTeammateLinesOfALiveRun() {
        // F7 2026-12-04: zAmaziingCrime dead while the tab list still showed `(Archer XXXIII)`.
        val alive = DungeonSidebar.mate("[M] Luckyking110 11,437")!!
        assertEquals(DungeonClass.MAGE, alive.cls)
        assertFalse(alive.dead)
        assertTrue(alive.matches("Luckyking1105"))
        val dead = DungeonSidebar.mate("[A] zAmaziingCri DEAD")!!
        assertTrue(dead.dead)
        assertTrue(dead.matches("zAmaziingCrime"))
        assertFalse(dead.matches("zAmaziingCrowd"))
    }

    @Test
    fun aShortNameMatchesOnlyItself() {
        val m = DungeonSidebar.mate("[H] go9o 2,100")!!
        assertTrue(m.matches("go9o"))
        assertFalse(m.matches("go9o_alt"))
    }

    @Test
    fun otherLinesAreNotTeammates() {
        assertNull(DungeonSidebar.mate("Cleared: 44% (72)"))
        assertNull(DungeonSidebar.mate("The Catacombs (F7)"))
        assertNull(DungeonSidebar.mate("Keys: ■ ✗ ■ 0x"))
    }
}
