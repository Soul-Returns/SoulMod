package com.soulreturns.features.slayer

import net.minecraft.world.phys.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VoidgloomLaserTest {
    @Test
    fun ownerLineFollowsTheNameEvenWhenArrowsTakeInterveningIds() {
        val name = Vec3(-549.6875, 101.375, -245.125)
        val above = Vec3(-549.6875, 101.65625, -245.125)
        val other = VoidgloomOwner(4709736, "Other", above.add(2.0, 0.0, 0.0))
        for (offset in listOf(3, 4, 5, 7, 76)) {
            val mine = VoidgloomOwner(4709724 + offset, "Me", above)
            assertEquals("Me", VoidgloomOwner.find(4709725, name, listOf(other, mine)))
        }
        assertNull(VoidgloomOwner.find(4709725, name, listOf(other)))
    }

    @Test
    fun overlappingFightsWaitForSeparateLabels() {
        val a = VoidgloomOwner(104, "Alice", Vec3(0.1, 0.3, 0.0))
        val b = VoidgloomOwner(109, "Bob", Vec3(0.0, 0.3, 0.0))
        assertNull(VoidgloomOwner.find(101, Vec3.ZERO, listOf(a, b)))
        assertEquals("Bob", VoidgloomOwner.find(106, Vec3.ZERO, listOf(a, b)))
    }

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
