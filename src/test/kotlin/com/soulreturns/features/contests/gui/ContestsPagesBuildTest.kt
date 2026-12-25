package com.soulreturns.features.contests.gui

import com.soulreturns.features.contests.ActionResult
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.LayoutContext
import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

class ContestsPagesBuildTest {
    @BeforeTest
    fun bootstrap() {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
    }

    private fun paint(name: String, mainW: Int): String {
        val (src, nav) = ContestsFixtures.build(name) ?: fail("no fixture $name")
        val host = FixtureHost(src, nav, mainW)
        val tree = KitTree { socialWindow(host, mainW + 70, 720) {} }
        tree.metrics = object : LayoutContext {
            override fun textWidth(text: String, style: TypeStyle) = text.length * 6f
        }
        tree.update(mainW + 70, if (mainW < 700) 390 else 720)
        return tree.inspect().joinToString(" ") { it.text }.replace(Regex("\\s+"), " ")
    }

    private class FixtureHost(
        override val src: ContestsSource,
        override val nav: ContestsNavState,
        override val mainW: Int,
    ) : ContestsHost {
        override val nowMs get() = src.contests().fetchedAt
        override fun field(key: String) = ""
        override fun go(page: String, contestId: Long?, player: String?, fromHistory: Boolean) = fail(page)
        override fun refresh() = fail()
        override fun setField(key: String, value: String) = fail(key)
        override fun resetCreate() = fail()
        override fun menu(title: String, items: List<Pair<String, () -> Unit>>) = fail(title)
        override fun info(title: String, message: String) = fail(title)
        override fun confirm(title: String, message: String, label: String, action: () -> Unit) = fail(title)
        override fun prompt(title: String, message: String, label: String, initial: String, action: (String) -> Unit) = fail(title)
        override fun act(call: (Done) -> Unit, then: (ActionResult) -> Unit) = fail()
        override fun openProfile(name: String) = fail(name)
        override fun openChat(text: String) = fail(text)
    }

    private val expect = mapOf(
        "home" to listOf("Running", "Invitations", "Upcoming", "Past contests", "Sunday Sprint"),
        "home-empty" to listOf("No contests yet", "Find friends"),
        "friends" to listOf("Online · ", "Offline · ", "Requests", "Blocked", "Share my location"),
        "friends-empty" to listOf("No Soul friends yet"),
        "friends-down" to listOf("You're offline", "Try again"),
        "friends-added" to listOf("Request sent to Shale_Sam"),
        "create" to listOf("New contest", "Invite Soul friends", "Prices freeze at the start", "Create and invite"),
        "lobby-owner" to listOf("People", "Rules", "Start now", "Cancel contest", "Declined"),
        "lobby-manager" to listOf("Only the owner can make managers."),
        "lobby-participant" to listOf("Waiting for"),
        "lobby-spectator" to listOf("You're watching"),
        "running-owner" to listOf("Leaderboard", "Live feed", "Projected finish", "asks to join"),
        "running-manager" to listOf("Leaderboard", "Manage"),
        "running-participant" to listOf("Leaderboard", "Live feed"),
        "running-spectator" to listOf("You're watching", "Ask to play"),
        "running-reconnecting" to listOf("Live updates paused.", "as of"),
        "running-offline" to listOf("You're offline.", "will be sent when Soul reconnects"),
        "running-back" to listOf("Back online."),
        "player" to listOf("Remove from contest", "without a price", "Median time", "Projected"),
        "player-me-offline" to listOf("Not sent yet", "not sent yet"),
        "finished" to listOf("Per player", "Final standings", "Play again with the same people", "Disqualified"),
        "finished-tie" to listOf("Tie decided by the best run"),
        "finished-shared" to listOf("Shared place"),
        "finished-updated" to listOf("Standings updated at"),
        "canceled" to listOf("Contest canceled", "Hypixel went down for maintenance."),
        "past" to listOf("History", "Final standings"),
        "history" to listOf("Warm-up Ten", "Saturday Nucleus"),
        "checks" to listOf("Your game reports each run", "The server prices the loot", "What the check proves"),
    )

    @Test
    fun everyFixtureBuildsAtBothWidths() {
        val missing = ArrayList<String>()
        for (name in ContestsFixtures.NAMES) {
            for (w in listOf(894, 494)) {
                val text = try {
                    paint(name, w)
                } catch (e: Throwable) {
                    throw AssertionError("$name at $w threw: $e", e)
                }
                for (s in expect[name].orEmpty()) if (!text.contains(s, ignoreCase = true)) missing += "$name@$w: \"$s\""
            }
        }
        assertTrue(missing.isEmpty(), "missing texts:\n" + missing.joinToString("\n"))
    }

    @Test
    fun everyFixtureHasExpectations() {
        assertTrue(ContestsFixtures.NAMES.all { it in expect }, (ContestsFixtures.NAMES - expect.keys).toString())
    }

    /** The screens render the contest type from its descriptor: no Nucleus wording outside the fixtures. */
    @Test
    fun noTypeWordingInScreens() {
        val dir = File("src/main/kotlin/com/soulreturns/features/contests/gui")
        val hits = dir.listFiles()!!.filter { it.name != "ContestsFixtures.kt" }.flatMap { f ->
            f.readLines().withIndex().filter { (_, l) -> l.contains("ucleus") }.map { "${f.name}:${it.index + 1}" }
        }
        assertTrue(hits.isEmpty(), hits.joinToString())
    }
}
