package com.soulreturns.features.mining

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Positions from the Mist world capture of 2026-12-07 (floor glass y 69..75, carpet 64/68; ghosts stand at y 76). */
class MistTest {
    @Test
    fun darkMistCoversTheFloorOnly() {
        assertTrue(DarkMist.inFloor(132, 75, 97))   // top glass layer under the player
        assertTrue(DarkMist.inFloor(-65, 69, 35))   // floor corners
        assertTrue(DarkMist.inFloor(176, 64, 157))
        assertFalse(DarkMist.inFloor(132, 77, 97))  // above the floor: walls, decorations
        assertFalse(DarkMist.inFloor(0, 128, 181))  // the white glass up in the Mines proper
        assertFalse(DarkMist.inFloor(200, 75, 97))
        assertFalse(DarkMist.inFloor(132, 75, 0))
    }

    @Test
    fun ghostsAreDwarvenMinesCreepersBelowY100() {
        assertTrue(GhostVision.isGhost("Dwarven Mines", 76.0))
        assertFalse(GhostVision.isGhost("Dwarven Mines", 140.0))
        assertFalse(GhostVision.isGhost("Hub", 76.0))
        assertFalse(GhostVision.isGhost(null, 76.0))
    }
}
