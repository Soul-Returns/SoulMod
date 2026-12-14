package com.soulreturns.features.slayer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VoidgloomLaserTest {
    @Test
    fun phaseRunsFromTheStandsSpawnUntilItIsGone() {
        val l = VoidgloomLaser()
        assertNull(l.update(0, 0, false, 1000.0))
        // Seen two ticks late: the end counts from the stand's spawn.
        assertEquals(1000.0 - 2 + VoidgloomLaser.DURATION, l.update(7, 2, true, 1000.0))
        // The boss leaves the stand for a while (hit shield) and mounts it again: same phase, same end.
        assertEquals(998.0 + VoidgloomLaser.DURATION, l.update(0, 0, true, 1020.0))
        assertEquals(998.0 + VoidgloomLaser.DURATION, l.update(7, 40, true, 1040.0))
        assertNull(l.update(0, 0, false, 1162.0))
        // The next phase has a new stand.
        assertEquals(1300.0 + VoidgloomLaser.DURATION, l.update(9, 0, true, 1300.0))
    }
}
