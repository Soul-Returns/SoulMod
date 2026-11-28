package com.soulreturns.features.scoreboard

import com.soulreturns.config.ScoreboardLook
import com.soulreturns.features.scoreboard.lines.NewLinesLine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Real sidebars from dev-bridge recordings, with the location each record had (`recorded-sidebars.json`). */
class ScoreboardRecordedTest {
    @BeforeTest
    fun resetGainTrackers() = com.soulreturns.features.scoreboard.lines.GainTracker.resetAll()

    private val fixtures: Map<String, JsonObject> =
        Json.parseToJsonElement(javaClass.getResource("/scoreboard/recorded-sidebars.json")!!.readText()).jsonObject["sidebars"]!!.jsonArray
            .associate { it.jsonObject["name"]!!.jsonPrimitive.content to it.jsonObject }

    private fun snapshot(name: String, hypixel: Boolean? = null): ScoreboardSnapshot {
        val o = fixtures.getValue(name)
        fun s(k: String) = o[k]?.takeIf { it !is JsonNull }?.jsonPrimitive?.contentOrNull
        return ScoreboardSnapshot(
            onSkyblock = o["onSkyblock"]!!.jsonPrimitive.boolean,
            hypixel = hypixel ?: o["hypixel"]!!.jsonPrimitive.boolean,
            title = SourceLine.of(s("title") ?: ""),
            sidebar = o["lines"]!!.jsonArray.map { SourceLine.of(it.jsonPrimitive.content) },
            area = s("area"),
            mode = s("mode"),
            serverId = s("serverId"),
        )
    }

    private fun text(lines: List<BuiltLine>) = lines.map { LegacyText.strip(it.text).trim() }

    private val dungeonRuns =
        listOf(
            "dungeon-closing-2026-11-11", "dungeon-starting-2026-11-11", "dungeon-run-m7-2026-11-12", "dungeon-solo-f7-2026-11-12",
            "m7-power-dragon-2026-11-12", "m7-no-alive-dragons-2026-11-12",
        )

    @Test
    fun everyRecordedHypixelSkyblockLineIsKnown() {
        for (name in dungeonRuns + listOf("crystal-hollows-torn-2026-11-21", "crystal-hollows-torn-date-2026-11-21")) {
            val s = snapshot(name)
            assertEquals(emptyList(), NewLinesLine.unknown(s).map { it.text }, name)
        }
    }

    /** Party rows, keys, time, cleared, solo, the countdowns and the M7 dragons all draw in the Dungeons setup. */
    @Test
    fun theDungeonsSetupDrawsEveryRunRow() {
        val entries = ScoreboardDefaults.dungeonEntries()
        val expected =
            mapOf(
                "dungeon-closing-2026-11-11" to listOf("Party (5)", "[A] lv101turtle [Lv39]", "Auto-closing in: 1:55"),
                "dungeon-starting-2026-11-11" to listOf("Starting in: 0:04"),
                "dungeon-run-m7-2026-11-12" to listOf("Keys: ■ ✗ ■ 0x", "Time Elapsed: 00s", "Cleared: 0% (0)", "Party (4)", "[H] go9o 14,666❤"),
                "dungeon-solo-f7-2026-11-12" to listOf("Solo"),
                "m7-power-dragon-2026-11-12" to listOf("- Power Dragon 253.5M", "Time Elapsed: 05m 24s"),
                "m7-no-alive-dragons-2026-11-12" to listOf("No Alive Dragons", "Cleared: 100% (302)"),
            )
        for ((name, rows) in expected) {
            val drawn = text(ScoreboardBuilder.build(entries, snapshot(name), ScoreboardLook(), 0L, ScoreboardActivities.DUNGEONS))
            for (row in rows) assertTrue(drawn.any { it.endsWith(row) }, "$name: '$row' missing from\n" + drawn.joinToString("\n"))
        }
    }

    /** DungeonSim's address is its footer; off Hypixel and outside SkyBlock nothing is a new line. */
    @Test
    fun otherServersAndLobbiesHaveNoNewLines() {
        for (name in listOf("dungeonsim-run-2026-11-11", "dungeonsim-hub-2026-11-11")) {
            val s = snapshot(name)
            assertEquals(s.sidebar.lastIndex, s.fields.footerIndex, name)
            assertTrue(NewLinesLine.unknown(s).isEmpty(), name)
            // Even if it counted as Hypixel, the address would be claimed by the Footer.
            assertEquals(emptyList(), NewLinesLine.unknown(snapshot(name, hypixel = true)).map { it.text }, name)
        }
        for (name in listOf("hypixel-lobby-2026-11-21", "alpha-lobby-2026-11-17")) {
            assertTrue(NewLinesLine.unknown(snapshot(name)).isEmpty(), name)
        }
    }

    /** A sidebar caught mid-update: every copy of the date, SkyBlock date and clock rows is claimed; the block is not settled. */
    @Test
    fun tornSidebarsClaimEveryDateRow() {
        val time = snapshot("crystal-hollows-torn-2026-11-21").fields
        assertEquals(listOf(2, 4), time.skyblockDateLines)
        assertEquals(listOf(3, 5), time.timeLines)
        assertFalse(time.settled)
        val date = snapshot("crystal-hollows-torn-date-2026-11-21").fields
        assertEquals(listOf(0, 1), date.dateLines)
        assertFalse(date.settled)
        assertTrue(snapshot("dungeon-run-m7-2026-11-12").fields.settled, "a run without its date row still settles")
        assertTrue(snapshot("m7-power-dragon-2026-11-12").fields.settled, "the boss fight keeps only the date row")
    }

    // ------------------------------------------------------------------ the chat note rule

    private fun withLine(name: String, line: String): ScoreboardSnapshot {
        val s = snapshot(name)
        val lines = s.sidebar.dropLast(1) + SourceLine.of(line) + s.sidebar.last()
        return ScoreboardSnapshot(onSkyblock = true, hypixel = true, title = s.title, sidebar = lines, area = s.area, mode = s.mode)
    }

    @Test
    fun aNewLineIsToldOnceItStays() {
        val notes = NewLineNotes(stableMs = 3_000, gapMs = 60_000)
        val a = withLine("dungeon-run-m7-2026-11-12", "§7Mystery: §a1")
        assertNull(notes.next(a, 0, emptyList()))
        assertNull(notes.next(a, 2_999, emptyList()))
        // A new read with the line still there keeps the run going.
        val b = withLine("dungeon-run-m7-2026-11-12", "§7Mystery: §a2")
        assertNull(notes.next(b, 2_000, emptyList()))
        val told = assertNotNull(notes.next(b, 3_000, emptyList()))
        assertEquals("Mystery: 2", told.text)
        assertEquals("Mystery: #", NewLineNotes.shape(told))
    }

    @Test
    fun aToldShapeIsNeverToldAgain() {
        val notes = NewLineNotes(stableMs = 3_000, gapMs = 0)
        val a = withLine("dungeon-run-m7-2026-11-12", "§7Mystery: §a5")
        notes.next(a, 0, listOf("Mystery: #"))
        assertNull(notes.next(a, 10_000, listOf("Mystery: #")))
    }

    @Test
    fun aGapOrATornReadRestartsTheRun() {
        val notes = NewLineNotes(stableMs = 3_000, gapMs = 0)
        val a = withLine("dungeon-run-m7-2026-11-12", "§7Mystery: §a1")
        notes.next(a, 0, emptyList())
        notes.next(snapshot("dungeon-run-m7-2026-11-12"), 1_000, emptyList()) // gone for a read
        val again = withLine("dungeon-run-m7-2026-11-12", "§7Mystery: §a1")
        assertNull(notes.next(again, 3_500, emptyList()))
        // A torn read (doubled clock) in between breaks it too.
        val torn = withLine("crystal-hollows-torn-2026-11-21", "§7Mystery: §a1")
        assertNull(notes.next(torn, 4_000, emptyList()))
        val settled = withLine("dungeon-run-m7-2026-11-12", "§7Mystery: §a1")
        assertNull(notes.next(settled, 4_100, emptyList()))
        assertNull(notes.next(settled, 7_099, emptyList()))
        assertNotNull(notes.next(settled, 7_100, emptyList()))
    }

    @Test
    fun onlyOneNotePerGap() {
        val notes = NewLineNotes(stableMs = 0, gapMs = 60_000)
        val s = withLine("dungeon-run-m7-2026-11-12", "§7Mystery: §a1").let { m ->
            ScoreboardSnapshot(onSkyblock = true, hypixel = true, sidebar = m.sidebar.dropLast(1) + SourceLine.of("§7Other: §a1") + m.sidebar.last(), area = m.area, mode = m.mode)
        }
        assertNotNull(notes.next(s, 0, emptyList()))
        assertNull(notes.next(s, 59_999, emptyList()))
        assertNotNull(notes.next(s, 60_000, emptyList()))
    }
}
