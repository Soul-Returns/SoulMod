package com.soulreturns.features.slayer

import com.soulreturns.features.slayer.PackmasterModel.Wolf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
        assertEquals("SoulReturns", PackmasterFights.labelOwner("SoulReturns' SLAYER BOSS"))
        assertEquals("xd_squid", PackmasterFights.labelOwner("xd_squid's SLAYER BOSS"))
        assertNull(PackmasterFights.labelOwner("SLAYER MINIBOSS"))
    }

    @Test
    fun ownFightWinsThenTheFollowedOneThenTheNearestInRange() {
        assertEquals("Me", PackmasterFights.pickOwner("Me", "Carried", mapOf("Carried" to 2.0, "Me" to 20.0)))
        assertEquals("Carried", PackmasterFights.pickOwner("Me", "Carried", mapOf("Carried" to 20.0, "Other" to 2.0)))
        assertEquals("Other", PackmasterFights.pickOwner("Me", null, mapOf("Far" to 40.0, "Other" to 10.0)))
        assertNull(PackmasterFights.pickOwner("Me", null, mapOf("Far" to 40.0)))
    }

    /** Entities by id: wolves (with x) and named stands (with x), as a recording shows them. */
    private class Ids : PackmasterFights.Entities {
        val wolves = HashMap<Int, Double>()
        val stands = HashMap<Int, Pair<String, Double>>()
        fun wolf(id: Int, name: String, x: Double = 0.0) { wolves[id] = x; stands[id + 1] = name to x }
        override fun isWolf(id: Int) = id in wolves
        override fun name(id: Int) = stands[id]?.first
        override fun xz(id: Int) = (wolves[id] ?: stands[id]?.second)?.let { doubleArrayOf(it, 0.0) }
    }

    /** One fight as Hypixel spawns it: boss, name stand, head stand, four chiefs right after the head, then their stands. */
    private fun Ids.fight(boss: Int, head: Int, owner: String, x: Double, chiefStands: Int = head + 9) {
        wolf(boss, "[Lv512] ☠ Packmaster Soul 60M/60M❤", x)
        stands[head] = "$owner's SLAYER BOSS" to x
        listOf("Warrior", "Ranger", "Howling", "Explosive").forEachIndexed { i, kind -> wolf(head + 1 + 2 * i, "[Lv356] ☠ $kind Wolf 8M/8M❤", x + i) }
        for (i in 0 until 4) stands[chiefStands + i] = "$owner's SLAYER BOSS" to x + i
    }

    @Test
    fun fightByIdsEvenWhileTheBossSitsOnAChief() {
        val e = Ids().apply { fight(1437144, 1437147, "SoulReturns", 0.0) }
        val f = PackmasterFights.fight(1437147, e)!!
        assertEquals("SoulReturns", f.owner)
        assertEquals(1437144, f.boss)
        assertEquals(listOf(1437148, 1437150, 1437152, 1437154), f.chiefs)
        // The chiefs' own owner stands are no fight heads.
        assertNull(PackmasterFights.fight(1437156, e))
    }

    @Test
    fun twoFightsFromOneMinibossInterleaveTheirIds() {
        // Recording 2026-12-12_12-29-31: bosses 266194 (Dream5) and 266197 (ClocksGPT), heads 266209 and 266200.
        val e = Ids().apply {
            fight(266197, 266200, "ClocksGPT", 0.0, chiefStands = 266219)
            fight(266194, 266209, "Dream5", 0.0, chiefStands = 266223)
        }
        // Spawned on one spot: the chiefs are known, the boss not yet.
        assertEquals(listOf(266210, 266212, 266214, 266216), PackmasterFights.fight(266209, e)!!.chiefs)
        assertNull(PackmasterFights.fight(266209, e)!!.boss)
        // Apart: each head stand rides its own boss.
        e.wolves[266194] = 10.0
        e.stands[266209] = "Dream5's SLAYER BOSS" to 10.0
        assertEquals(266194, PackmasterFights.fight(266209, e)!!.boss)
        assertEquals(266197, PackmasterFights.fight(266200, e)!!.boss)
    }

    @Test
    fun theBossSplitsFromItsChiefOnlyOnceTheyAreApart() {
        // Recorded right after possessions end: the boss sits 0.2-1.39 blocks from the chief it left.
        assertFalse(PackmasterModel.split(w(1, 0.0), w(2, 0.2)))
        assertFalse(PackmasterModel.split(w(1, 0.0), w(2, 1.0, z = 1.0)))
        assertTrue(PackmasterModel.split(w(1, 0.0), w(2, 2.5)))
    }
}
