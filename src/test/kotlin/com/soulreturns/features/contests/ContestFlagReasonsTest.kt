package com.soulreturns.features.contests

import com.soulreturns.features.contests.gui.Checks
import com.soulreturns.features.contests.model.CheckReasons
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Every reason the server sends has words; one it adds later says nothing rather than something wrong. */
class ContestFlagReasonsTest {
    @Test
    fun everyKnownReasonHasWords() {
        for (reason in CheckReasons.KNOWN) assertNotNull(Checks.reason(reason), reason)
    }

    @Test
    fun priceFlagReasons() {
        assertEquals("A price here may be wrong.", Checks.reason(CheckReasons.UNRELIABLE_PRICE))
        assertNotNull(Checks.reason(CheckReasons.IMPLAUSIBLE_VALUE), "retired, still stored on older runs")
        assertNull(Checks.reason("some_future_reason"))
    }
}
