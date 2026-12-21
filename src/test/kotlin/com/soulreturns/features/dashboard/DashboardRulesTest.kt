package com.soulreturns.features.dashboard

import com.soulreturns.features.contests.ContestConnection
import com.soulreturns.features.contests.model.Friend
import com.soulreturns.features.contests.model.FriendRequestRow
import com.soulreturns.features.contests.model.FriendsBody
import com.soulreturns.features.contests.model.Presence
import com.soulreturns.features.messages.DmMerge
import com.soulreturns.features.messages.LocalConversation
import com.soulreturns.features.messages.LocalDm
import com.soulreturns.platform.updater.ReleaseNote
import com.soulreturns.platform.updater.UpdateError
import com.soulreturns.platform.updater.UpdateNotice
import com.soulreturns.platform.updater.UpdatePhase
import com.soulreturns.platform.updater.UpdateRelease
import com.soulreturns.platform.updater.UpdateSnapshot
import com.soulreturns.platform.updater.UpdatedInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The dashboard's tile states, scene choice and texts for the states the live sources can be in. */
class DashboardRulesTest {
    private val now = 1_800_000_000_000L

    @Test
    fun welcomeOnlyShowsOnTheFirstVisit() {
        assertTrue(DashboardRules.fresh(onboardingDone = false, dashboardUsed = false))
        assertFalse(DashboardRules.fresh(onboardingDone = true, dashboardUsed = false))
        assertFalse(DashboardRules.fresh(onboardingDone = false, dashboardUsed = true))
    }

    @Test
    fun linkStates() {
        assertEquals(Link.OFFLINE, DashboardRules.link(ContestConnection.OFFLINE, loadedOnce = true, loading = false, available = true))
        assertEquals(Link.LIVE, DashboardRules.link(ContestConnection.LIVE, loadedOnce = false, loading = false, available = true))
        assertEquals(Link.UNAVAILABLE, DashboardRules.link(ContestConnection.RECONNECTING, loadedOnce = false, loading = false, available = false))
        assertEquals(Link.UNAVAILABLE, DashboardRules.link(ContestConnection.OFFLINE, loadedOnce = false, loading = false, available = false))
        assertEquals(Link.CONNECTING, DashboardRules.link(ContestConnection.RECONNECTING, loadedOnce = false, loading = true, available = true))
        // Data seen once stays shown, without the LIVE marks.
        assertEquals(Link.STALE, DashboardRules.link(ContestConnection.RECONNECTING, loadedOnce = true, loading = false, available = false))
    }

    @Test
    fun greetingAndLocation() {
        assertEquals("Good night", DashboardRules.greeting(2))
        assertEquals("Good morning", DashboardRules.greeting(5))
        assertEquals("Good afternoon", DashboardRules.greeting(12))
        assertEquals("Good evening", DashboardRules.greeting(18))
        assertEquals("Not on SkyBlock", DashboardRules.location(false, "Hub", null))
        assertEquals("Crystal Hollows · Jungle", DashboardRules.location(true, "Crystal Hollows", "Jungle"))
        assertEquals("Hub", DashboardRules.location(true, "Hub", "Hub"))
        assertEquals("Nothing on yet", DashboardRules.featuresSub(0, 212))
        assertEquals("38 of 212 on", DashboardRules.featuresSub(38, 212))
    }

    @Test
    fun requestsAndPresenceAreOnlyLiveWhileConnected() {
        assertEquals(TileKind.AWAY, DashboardRules.friends(null, false, null, Link.OFFLINE, now).kind)
        assertEquals(TileKind.LOADING, DashboardRules.friends(null, true, null, Link.CONNECTING, now).kind)
        assertEquals(TileKind.ERROR, DashboardRules.friends(null, false, "error", Link.LIVE, now).kind)
        val requests = FriendsBody(incoming = listOf(FriendRequestRow("x", "X"), FriendRequestRow("y", "Y")))
        val empty = DashboardRules.friends(requests, false, null, Link.LIVE, now)
        assertEquals(TileKind.EMPTY, empty.kind)
        assertEquals(2, empty.requests)
        assertEquals("X", empty.request?.name)
        val body = requests.copy(friends = listOf(
            Friend("t", "Tarnished", presence = Presence(online = true, area = "Dungeon Hub")),
            Friend("h", "Hidden", presence = Presence(online = true, areaHidden = true, area = "Private Island")),
        ) + (7 downTo 1).map { Friend("p$it", "P$it", presence = Presence(online = false, lastOnlineAt = now - it * 60_000L)) })
        val live = DashboardRules.friends(body, false, null, Link.LIVE, now)
        assertEquals("2 online", live.sub)
        assertEquals(listOf("Hidden", "Tarnished", "P1", "P2", "P3", "P4"), live.faces.map { it.name })
        assertEquals(listOf("Online", "Dungeon Hub", "1 min ago"), live.faces.take(3).map { it.status })
        val stale = DashboardRules.friends(body, false, null, Link.STALE, now, now - 120_000L)
        assertEquals("Last synced 2 min ago", stale.sub)
        assertTrue(stale.stale)
        assertNull(stale.request)
        assertEquals(0, stale.requests)
        assertEquals("Area not shared", stale.faces.first().status)
    }

    @Test
    fun messagesKeepTheNewestFourButCountUnreadInOlderThreads() {
        val chats = (1..5).map { i ->
            val local = LocalConversation("P$i", "", listOf(LocalDm(false, "message $i", now - i * 60_000L)), if (i == 5) 3 else 0)
            DmMerge.Partner(null, local.name, null, local)
        }
        val off = DashboardRules.messages(false, false, true, Link.LIVE, chats, now)
        val locked = DashboardRules.messages(true, true, true, Link.LIVE, chats, now)
        assertEquals(MessagesView.OFF, off.state)
        assertEquals(MessagesView.LOCKED, locked.state)
        assertTrue(off.rows.isEmpty() && locked.rows.isEmpty())
        assertEquals(0, locked.unread)
        val live = DashboardRules.messages(true, false, true, Link.LIVE, chats, now)
        assertEquals("3 unread", live.sub)
        assertEquals(listOf("P1", "P2", "P3", "P4"), live.rows.map { it.name })
        assertEquals("1 min", live.rows.first().ago)
        val paused = DashboardRules.messages(true, false, false, Link.OFFLINE, chats, now)
        assertTrue(paused.offline)
        assertEquals("Hypixel /msg", paused.rows.first().source)
        assertEquals(TileKind.LOADING, DashboardRules.messages(true, false, false, Link.CONNECTING, emptyList(), now).kind)
        assertEquals(TileKind.ERROR, DashboardRules.messages(true, false, false, Link.LIVE, emptyList(), now, failed = true).kind)
        assertEquals(TileKind.AWAY, DashboardRules.messages(true, false, false, Link.UNAVAILABLE, emptyList(), now).kind)
        assertEquals(TileKind.EMPTY, DashboardRules.messages(true, false, true, Link.LIVE, emptyList(), now).kind)
    }

    @Test
    fun updateBanner() {
        val notes = listOf(ReleaseNote("0.3.6", changelog = "## New\n- **Ghost Vision**: see ghosts\n- **Dark Mist**: black floor\n## Fixed\n- a\n- b\n- c\n- d"))
        val release = UpdateRelease("0.3.6", "stable", notes, null, 1)
        assertNull(DashboardRules.update(UpdateSnapshot(), "0.3.5"))
        assertNull(DashboardRules.update(UpdateSnapshot(phase = UpdatePhase.AVAILABLE, release = release, skipped = true), "0.3.5"))
        val offer = DashboardRules.update(UpdateSnapshot(phase = UpdatePhase.AVAILABLE, release = release), "0.3.6-beta.1")!!
        assertEquals(UpdateBannerKind.AVAILABLE, offer.kind)
        assertEquals("Soul 0.3.6 is available", offer.title)
        assertEquals("Ghost Vision, Dark Mist and 4 fixes · you are on 0.3.6-beta.1", offer.text)
        assertEquals(UpdateBannerKind.DOWNLOADING, DashboardRules.update(UpdateSnapshot(phase = UpdatePhase.DOWNLOADING, release = release, progress = 0.46f), "x")!!.kind)
        assertEquals(UpdateBannerKind.RESTART, DashboardRules.update(UpdateSnapshot(phase = UpdatePhase.READY_RESTART, release = release), "x")!!.kind)
        assertEquals(
            UpdateBannerKind.CANT_INSTALL,
            DashboardRules.update(UpdateSnapshot(phase = UpdatePhase.ERROR, release = release, error = "needs Loader", errorKind = UpdateError.INCOMPATIBLE), "x")!!.kind,
        )
        assertEquals(UpdateBannerKind.UPDATED, DashboardRules.update(UpdateSnapshot(phase = UpdatePhase.UPDATED, updated = UpdatedInfo("0.3.5", "0.3.6")), "x")!!.kind)
        // A withdrawn version wins over everything else.
        val urgent = DashboardRules.update(UpdateSnapshot(phase = UpdatePhase.AVAILABLE, release = release, notices = listOf(UpdateNotice(UpdateNotice.REVOKED, "m"))), "0.3.5")!!
        assertEquals(UpdateBannerKind.URGENT, urgent.kind)
    }

    @Test
    fun releaseSummaryAndNews() {
        assertEquals("", DashboardRules.summary(emptyList()))
        assertEquals("2 fixes", DashboardRules.summary(listOf("## Fixes\n- a\n- b")))
        assertEquals("A, B, 1 more change and 1 fix", DashboardRules.summary(listOf("## New\n- **A**: x\n- **B**: y\n- **C**: z\n## Fixed\n- f")))
        assertEquals("Ghost Vision" to ": see the ghosts", DashboardRules.noteParts("Ghost Vision: see the ghosts"))
        assertEquals("" to "No colon here", DashboardRules.noteParts("No colon here"))
    }
}
