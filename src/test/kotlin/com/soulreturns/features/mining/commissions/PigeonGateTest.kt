package com.soulreturns.features.mining.commissions

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PigeonGateTest {
    @Test fun toggleOffShows() = assertTrue(Commissions.pigeonGate(false, false))
    @Test fun onWithPigeonShows() = assertTrue(Commissions.pigeonGate(true, true))
    @Test fun onWithoutPigeonHides() = assertFalse(Commissions.pigeonGate(true, false))
}
