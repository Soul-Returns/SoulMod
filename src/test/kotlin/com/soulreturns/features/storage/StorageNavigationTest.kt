package com.soulreturns.features.storage

import com.soulreturns.features.storage.StorageNavigation.Target
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StorageNavigationTest {
    private val first = StoragePageId("ender", 1)
    private val next = StoragePageId("backpack", 2)

    @Test
    fun resyncOfTheSourceMenuDoesNotFinishAnOpeningRequest() {
        val navigation = StorageNavigation<Any>()
        val source = Any()
        val target = Target.Page(next)
        assertTrue(navigation.begin(target, source, now = 100))
        assertNull(navigation.reply(source, first))
        assertFalse(navigation.begin(Target.Management, source, now = 102))
        assertEquals(target, navigation.target)
        assertEquals(StorageNavigation.Reply(target, true), navigation.reply(Any(), next))
        assertNull(navigation.target)
    }

    @Test
    fun timeoutReleasesTheRequestAndAllowsRetryAfterTheSourceClosed() {
        val navigation = StorageNavigation<Any>(timeoutMs = 100)
        val target = Target.Page(next)
        navigation.begin(target, Any(), now = 500)
        assertNull(navigation.expire(599))
        assertEquals(target, navigation.expire(600))
        assertNull(navigation.expire(900))
        assertTrue(navigation.begin(target, source = null, now = 900))
        assertEquals(StorageNavigation.Reply(target, true), navigation.reply(Any(), next))
    }

    @Test
    fun managementRequiresAValidatedOverviewAndAnUnexpectedPageDoesNotKeepInputBlocked() {
        val navigation = StorageNavigation<Any>()
        navigation.begin(Target.Management, Any(), now = 100)
        assertEquals(StorageNavigation.Reply(Target.Management, false), navigation.reply(Any(), next))
        assertNull(navigation.target)
        assertTrue(navigation.begin(Target.Management, Any(), now = 200))
        assertEquals(StorageNavigation.Reply(Target.Management, true), navigation.reply(Any(), null))
    }
}
