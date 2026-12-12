package com.soulreturns.features.dashboard

import com.soulreturns.features.contests.ContestConnection
import com.soulreturns.features.contests.model.ContestInfo
import com.soulreturns.features.contests.model.ContestSnapshot
import com.soulreturns.features.contests.model.ContestStates
import com.soulreturns.features.contests.model.ContestSummary
import com.soulreturns.features.contests.model.ContestsBody
import com.soulreturns.features.contests.model.Friend
import com.soulreturns.features.contests.model.FriendContest
import com.soulreturns.features.contests.model.FriendRequestRow
import com.soulreturns.features.contests.model.FriendsBody
import com.soulreturns.features.contests.model.Goal
import com.soulreturns.features.contests.model.Presence
import com.soulreturns.features.contests.model.Roles
import com.soulreturns.features.contests.model.SnapshotMe
import com.soulreturns.features.contests.model.StandingRow
import com.soulreturns.features.contests.model.SummaryMe
import com.soulreturns.features.contests.model.TopRow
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
    private val units: (String) -> Pair<String, String> = { "run" to "runs" }
    private val plain: (String, Long) -> String = { _, v -> v.toString() }

    private fun contests(body: ContestsBody?, link: Int = Link.LIVE, loading: Boolean = false, error: String? = null, self: String? = "me") =
        DashboardRules.contests(body, loading, error, link, self, units, plain, now)

    private fun running(me: SummaryMe, top: List<TopRow>, endsAt: Long? = now + 60_000) = ContestsBody(
        active = listOf(
            ContestSummary(id = 7, type = "nucleus", name = "Nucleus profit", state = ContestStates.RUNNING, goal = Goal(units = 50), players = 5, me = me, top = top, endsAt = endsAt),
        ),
    )

    @Test
    fun sceneFollowsFirstStartThenTheConnection() {
        assertTrue(DashboardRules.fresh(onboardingDone = false, dashboardUsed = false))
        assertFalse(DashboardRules.fresh(onboardingDone = true, dashboardUsed = false))
        assertFalse(DashboardRules.fresh(onboardingDone = false, dashboardUsed = true))
        assertEquals(Scene.FIRST, DashboardRules.scene(true, Link.OFFLINE))
        assertEquals(Scene.OFFLINE, DashboardRules.scene(false, Link.OFFLINE))
        assertEquals(Scene.HOME, DashboardRules.scene(false, Link.STALE))
    }

    @Test
    fun linkStates() {
        assertEquals(Link.OFFLINE, DashboardRules.link(ContestConnection.OFFLINE, loadedOnce = true, loading = false, available = true))
        assertEquals(Link.LIVE, DashboardRules.link(ContestConnection.LIVE, loadedOnce = false, loading = false, available = true))
        assertEquals(Link.UNAVAILABLE, DashboardRules.link(ContestConnection.RECONNECTING, loadedOnce = false, loading = false, available = false))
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
    fun contestTileStates() {
        assertEquals(TileKind.LOADING, contests(null, loading = true).kind)
        assertEquals(TileKind.ERROR, contests(null, error = "boom").kind)
        assertEquals(TileKind.AWAY, contests(running(SummaryMe(), emptyList()), link = Link.OFFLINE).kind)
        val unavailable = contests(null, link = Link.UNAVAILABLE)
        assertEquals(TileKind.AWAY, unavailable.kind)
        assertEquals(DashboardRules.UNAVAILABLE_TEXT, unavailable.message)
        val none = contests(ContestsBody(invitations = listOf(ContestSummary(id = 3))))
        assertEquals(TileKind.EMPTY, none.kind)
        assertEquals(1, none.invites)
    }

    @Test
    fun runningContestReadsPlaceGapAndBoard() {
        val top = listOf(
            TopRow("kibo", "Kibo_", 1, total = 1_200_000),
            TopRow("me", "Soul", 2, total = 742_300),
            TopRow("lumiya", "Lumiya", 3, total = 610_400),
        )
        val c = contests(running(SummaryMe(rank = 2, units = 12, total = 742_300), top))
        assertEquals(TileKind.READY, c.kind)
        assertEquals("Nucleus profit · 50 runs", c.sub)
        assertEquals(2, c.place)
        assertEquals("of 5 players · 12/50 runs", c.line1)
        assertEquals("742300 · 457700 behind Kibo_", c.line2)
        assertEquals(listOf("Kibo_", "You", "Lumiya"), c.board.map { it.name })
        assertEquals(listOf(false, true, false), c.board.map { it.you })
        assertEquals(1f, c.board[0].fraction)
        assertTrue(c.live)
        // Leading: the gap to the second.
        val lead = contests(running(SummaryMe(rank = 1, units = 3, total = 900), listOf(TopRow("me", "Soul", 1, total = 900), TopRow("kibo", "Kibo_", 2, total = 400))))
        assertEquals("900 · 500 ahead of Kibo_", lead.line2)
        // Ended clocks are not shown as a countdown; a stale stream drops LIVE.
        assertNull(contests(running(SummaryMe(rank = 2), top, endsAt = now - 1)).endsAt)
        assertFalse(contests(running(SummaryMe(rank = 2), top), link = Link.STALE).live)
    }

    @Test
    fun heldSnapshotWinsOverTheOlderListAndSpectatorsWatch() {
        val list = running(SummaryMe(role = Roles.SPECTATOR), listOf(TopRow("a", "SimMiner1", 1, total = 184_200), TopRow("b", "SimMiner2", null)))
        val snap = ContestSnapshot(
            rev = 9,
            contest = ContestInfo(id = 7, state = ContestStates.RUNNING),
            me = SnapshotMe(role = Roles.SPECTATOR),
            standings = listOf(StandingRow("b", "SimMiner2", rank = 1, total = 6_500_000), StandingRow("a", "SimMiner1", rank = 2, total = 4_200_000)),
        )
        val c = DashboardRules.contests(list, false, null, Link.LIVE, "me", units, plain, now, held = { if (it == 7L) snap else null })
        assertEquals(listOf("SimMiner2", "SimMiner1"), c.board.map { it.name })
        assertEquals(0, c.place)
        assertEquals("Watching · 5 players", c.line1)
        assertEquals("SimMiner2 leads with 6500000", c.line2)
        // A list newer than the held snapshot is the truth.
        val newer = list.copy(active = list.active.map { it.copy(rev = 10) })
        assertEquals(listOf("SimMiner1"), DashboardRules.contests(newer, false, null, Link.LIVE, "me", units, plain, now, held = { snap }).board.map { it.name })
    }

    @Test
    fun boardKeepsYouWhenYouAreNotInTheTopThree() {
        val ranked = listOf(
            BoardLine("a", "A", 1, 1000, 0f, false),
            BoardLine("b", "B", 2, 500, 0f, false),
            BoardLine("c", "C", 3, 10, 0f, false),
        )
        val rows = DashboardRules.board(ranked, "me", 0, 5)
        assertEquals(listOf("A", "B", "You"), rows.map { it.name })
        assertEquals(5, rows[2].rank)
        // A zero total has no bar; a small one keeps a sliver.
        assertEquals(0f, rows[2].fraction)
        assertEquals(0.04f, DashboardRules.board(ranked.map { it.copy(you = it.uuid == "a") }, "a", 1000, 1)[2].fraction)
    }

    @Test
    fun friendsTileStates() {
        assertEquals(TileKind.AWAY, DashboardRules.friends(FriendsBody(), false, null, Link.OFFLINE, null, now).kind)
        assertEquals(TileKind.LOADING, DashboardRules.friends(null, true, null, Link.CONNECTING, null, now).kind)
        val lonely = DashboardRules.friends(FriendsBody(incoming = listOf(FriendRequestRow("x", "X"))), false, null, Link.LIVE, null, now)
        assertEquals(TileKind.EMPTY, lonely.kind)
        assertEquals(1, lonely.requests)
        val body = FriendsBody(
            friends = listOf(
                Friend("t", "Tarnished", presence = Presence(online = true, area = "Dungeon Hub")),
                Friend("k", "Kibo_", presence = Presence(online = true, area = "Crystal Hollows"), contests = listOf(FriendContest(id = 7))),
                Friend("m", "Mirabel", presence = Presence(online = false, lastOnlineAt = now - 12 * 60_000)),
                Friend("h", "Hidden", presence = Presence(online = true, areaHidden = true, area = "Private Island")),
            ),
        )
        val f = DashboardRules.friends(body, false, null, Link.LIVE, 7, now)
        assertEquals(TileKind.READY, f.kind)
        assertEquals("3 online", f.sub)
        assertEquals(listOf("Hidden", "Kibo_", "Tarnished", "Mirabel"), f.faces.map { it.name })
        assertEquals("1 in your contest", f.headline)
        // A hidden area stays hidden.
        assertEquals("Kibo_ · Hidden, Tarnished in Dungeon Hub", f.line)
        val nobody = DashboardRules.friends(FriendsBody(friends = listOf(body.friends[2])), false, null, Link.LIVE, null, now)
        assertEquals("1 friend", nobody.sub)
        assertEquals("Nobody online", nobody.headline)
        assertEquals("Mirabel was online 12 min ago", nobody.line)
    }

    @Test
    fun messagesTileStates() {
        val chats = listOf(
            DashboardRules.Chat("l", "Lumiya", "nice run!", 2, now - 120_000),
            DashboardRules.Chat(null, "Odo", "hi", 1, now - 600_000),
        )
        assertEquals(MessagesView.OFF, DashboardRules.messages(false, false, true, Link.LIVE, chats, now).state)
        assertEquals(MessagesView.LOCKED, DashboardRules.messages(true, true, true, Link.LIVE, chats, now).state)
        val m = DashboardRules.messages(true, false, true, Link.LIVE, chats, now)
        assertEquals(TileKind.READY, m.kind)
        assertEquals(3, m.unread)
        assertEquals("Lumiya", m.name)
        assertEquals("2 min", m.ago)
        assertEquals(TileKind.LOADING, DashboardRules.messages(true, false, false, Link.CONNECTING, emptyList(), now).kind)
        // Off Hypixel the Soul side never loads: no endless skeleton.
        assertEquals(TileKind.EMPTY, DashboardRules.messages(true, false, false, Link.UNAVAILABLE, emptyList(), now).kind)
        assertEquals(TileKind.AWAY, DashboardRules.messages(true, false, true, Link.OFFLINE, emptyList(), now).kind)
    }

    @Test
    fun updateBanner() {
        val notes = listOf(ReleaseNote("0.3.6", changelog = "## New\n- **Ghost Vision**: see ghosts\n- **Dark Mist**: black floor\n## Fixed\n- a\n- b\n- c\n- d"))
        val release = UpdateRelease("0.3.6", "stable", notes, null, 1)
        assertNull(DashboardRules.update(UpdateSnapshot(), "0.3.5"))
        assertNull(DashboardRules.update(UpdateSnapshot(phase = UpdatePhase.AVAILABLE, release = release, skipped = true), "0.3.5"))
        val offer = DashboardRules.update(UpdateSnapshot(phase = UpdatePhase.AVAILABLE, release = release), "0.3.6-beta.1")!!
        assertEquals(UpdateBannerKind.AVAILABLE, offer.kind)
        assertEquals("Soul 0.3.6 is ready", offer.title)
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
    fun releaseSummaryAndTicker() {
        assertEquals("", DashboardRules.summary(emptyList()))
        assertEquals("2 fixes", DashboardRules.summary(listOf("## Fixes\n- a\n- b")))
        assertEquals("A, B, 1 more change and 1 fix", DashboardRules.summary(listOf("## New\n- **A**: x\n- **B**: y\n- **C**: z\n## Fixed\n- f")))
        assertEquals("Ghost Vision" to ": see the ghosts", DashboardRules.tickerParts("Ghost Vision: see the ghosts"))
        assertEquals("" to "No colon here", DashboardRules.tickerParts("No colon here"))
    }
}
