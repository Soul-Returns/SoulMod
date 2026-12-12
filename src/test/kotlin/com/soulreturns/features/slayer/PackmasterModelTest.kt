package com.soulreturns.features.slayer

import com.soulreturns.features.slayer.PackmasterModel.Wolf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PackmasterModelTest {
    private fun w(id: Int, x: Double, z: Double = 0.0, stunned: Boolean = false) = Wolf(id, x, 0.0, z, stunned)

    @Test
    fun visibleBossIsTheTargetUnlessFlying() {
        val m = PackmasterModel()
        assertEquals(1, m.update(w(1, 0.0), invisible = false, noGravity = false, chiefs = listOf(w(2, 5.0))))
        assertNull(m.update(w(1, 0.0), invisible = false, noGravity = true, chiefs = listOf(w(2, 5.0))))
    }

    @Test
    fun glidingBossMarksTheNearestChiefOnItsHeading() {
        val m = PackmasterModel()
        // Chief 3 lies behind chief 2 on the same line, chief 4 off to the side.
        val chiefs = listOf(w(3, 20.0), w(2, 4.6), w(4, 12.0, z = 8.0))
        // Hovering: no movement, nothing marked.
        assertNull(m.update(w(1, 0.0), invisible = false, noGravity = true, chiefs = chiefs))
        assertNull(m.update(w(1, 0.0), false, true, chiefs))
        // Chiefs still hidden after the reshuffle: nothing marked although the boss moves.
        assertNull(m.update(w(1, 0.5), false, true, chiefs.map { Wolf(it.id, it.x, 0.0, it.z, false, hidden = true) }))
        assertEquals(2, m.update(w(1, 1.0), false, true, chiefs))
    }

    @Test
    fun possessionLocksOnTheChiefTheBossSitsOnEvenWhenGyroPilesThemUp() {
        val m = PackmasterModel()
        // Still gliding in: no chief close enough yet.
        assertNull(m.update(w(1, 3.0), true, false, listOf(w(2, 0.0), w(3, 9.0))))
        assertEquals(2, m.update(w(1, 0.1), true, false, listOf(w(2, 0.0), w(3, 9.0))))
        // Gyro: chief 3 is now nearer to the boss than the possessed one; the lock holds.
        assertEquals(2, m.update(w(1, 0.2), true, false, listOf(w(2, 0.3), w(3, 0.2))))
    }

    @Test
    fun stunnedChiefOrVisibleBossEndsThePossession() {
        val m = PackmasterModel()
        m.update(w(1, 0.0), true, false, listOf(w(2, 0.0), w(3, 9.0)))
        assertNull(m.update(w(1, 0.0), true, false, listOf(w(2, 0.0, stunned = true), w(3, 9.0))))
        assertEquals(1, m.update(w(1, 0.0), false, false, listOf(w(2, 0.0), w(3, 9.0))))
        assertNull(m.possessed)
    }

    @Test
    fun labelOwnerWithAndWithoutTheS() {
        assertEquals("SoulReturns", PackmasterTarget.labelOwner("SoulReturns' SLAYER BOSS"))
        assertEquals("xd_squid", PackmasterTarget.labelOwner("xd_squid's SLAYER BOSS"))
        assertNull(PackmasterTarget.labelOwner("SLAYER MINIBOSS"))
    }

    @Test
    fun ownFightWinsThenTheFollowedOneThenTheNearestInRange() {
        assertEquals("Me", PackmasterTarget.pickOwner("Me", "Carried", mapOf("Carried" to 2.0, "Me" to 20.0)))
        assertEquals("Carried", PackmasterTarget.pickOwner("Me", "Carried", mapOf("Carried" to 20.0, "Other" to 2.0)))
        assertEquals("Other", PackmasterTarget.pickOwner("Me", null, mapOf("Far" to 40.0, "Other" to 10.0)))
        assertNull(PackmasterTarget.pickOwner("Me", null, mapOf("Far" to 40.0)))
    }
}
