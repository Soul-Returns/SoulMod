package com.soulreturns.features.dungeons.partyfinder

import com.soulreturns.features.dungeons.DungeonClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FinderNavigationTest {
    private val search = FinderSetup(FinderKind.SEARCH, listOf(
        FinderOption(11, "Dungeon", "The Catacombs"), FinderOption(10, "Floor", "Any"),
        FinderOption(15, "Search", "S+"), FinderOption(12, "Class", "5–10"),
        FinderOption(14, "Dungeon level", "5–19"), FinderOption(16, "Sort", "Largest Group Size"),
    ), 30)
    private val builder = FinderSetup(FinderKind.BUILDER, listOf(
        FinderOption(11, "Dungeon", "The Catacombs"), FinderOption(12, "Floor", "Floor V"),
        FinderOption(13, "Note", "Chill"), FinderOption(14, "Class", "21"), FinderOption(15, "Dungeon level", "Any"),
    ), 31, 32)
    private val levels = listOf(FinderOption(11, "Minimum", "5"), FinderOption(15, "Maximum", "10"))
    private val classRange = FinderSetup(FinderKind.CLASS_RANGE, levels, 30)
    private val dungeonRange = FinderSetup(FinderKind.DUNGEON_RANGE, levels, 30)
    private val keywords = lines("Enter your", "search!")

    private fun lines(a: String, b: String) = listOf("", "^^^^^^^^^^^^^^^", a, b)

    @Test
    fun `only the clicked field can claim the matching front of the received sign once`() {
        fun check(menu: FinderSetup, slot: Int, expected: FinderPrompt, text: List<String>) {
            val nav = FinderNavigation()
            val action = assertNotNull(menu.step(slot, 0))
            assertTrue(nav.begin(action, 0))
            assertFalse(nav.begin(action, 100))
            nav.signData(19)
            assertEquals(expected, nav.sign(150, 19, text))
            assertNull(nav.sign(151, 19, text))
            assertFalse(nav.busy)
        }
        val required = lines("Enter level", "requirement!")
        val min = lines("Enter", "min level!")
        val max = lines("Enter", "max level!")
        check(search, 15, FinderPrompt(FinderField.SEARCH, "S+"), keywords)
        check(builder, 14, FinderPrompt(FinderField.CLASS_REQUIRED, "21"), required)
        check(builder, 15, FinderPrompt(FinderField.DUNGEON_REQUIRED, "0"), required)
        check(classRange, 11, FinderPrompt(FinderField.CLASS_MIN, "5", 5, 10), min)
        check(classRange, 15, FinderPrompt(FinderField.CLASS_MAX, "10", 5, 10), max)
        check(dungeonRange, 11, FinderPrompt(FinderField.DUNGEON_MIN, "5", 5, 10), min)
        check(dungeonRange, 15, FinderPrompt(FinderField.DUNGEON_MAX, "10", 5, 10), max)
    }

    @Test
    fun `vanilla signs stay vanilla before a click and after expiry or an intervening response`() {
        val nav = FinderNavigation()
        fun arm() {
            assertTrue(nav.begin(search.step(15, 0)!!, 0))
            nav.signData(1)
        }
        nav.signData(1)
        assertNull(nav.sign(10, 1, keywords))
        arm()
        assertNull(nav.sign(10, 1, lines("Enter your", "bid!")))
        assertNull(nav.sign(11, 1, keywords))
        arm()
        assertNull(nav.sign(10, 1, lines("Enter", "min level!")))
        arm()
        assertNull(nav.sign(10, null, keywords))
        arm()
        assertNull(nav.sign(10, 2, keywords))
        assertTrue(nav.begin(search.step(15, 0)!!, 0))
        assertNull(nav.sign(10, 1, keywords))
        arm()
        assertNull(nav.sign(5_001, 1, keywords))
        arm()
        assertNull(nav.menu(10, false))
        assertNull(nav.sign(11, 1, keywords))
    }

    @Test
    fun `an identical note anvil only belongs to a just closed group builder after the note action`() {
        val nav = FinderNavigation()
        val action = builder.step(13, 0)!!
        assertNull(nav.menu(1, true))
        nav.begin(action, 0)
        assertFalse(nav.awaitingSign)
        assertNull(nav.menu(10, true))
        nav.begin(builder.step(14, 0)!!, 0)
        assertFalse(nav.serverClose(1))
        assertNull(nav.menu(2, true))
        nav.begin(action, 0)
        assertTrue(nav.serverClose(1))
        assertNull(nav.menu(2, false))
        assertNull(nav.menu(3, true))
        nav.begin(action, 0)
        assertTrue(nav.serverClose(1))
        assertNull(nav.menu(6_000, true))
        nav.begin(action, 0)
        assertTrue(nav.serverClose(1))
        val note = nav.menu(2, true)?.prompt
        assertEquals(FinderPrompt(FinderField.NOTE, "Chill", dungeon = "The Catacombs", floor = "Floor V"), note)
        assertNull(nav.menu(3, true))
        val result = FinderStep(FinderKind.BUILDER)
        assertTrue(nav.begin(result, 10))
        assertFalse(nav.begin(result, 11))
        assertTrue(nav.serverClose(12))
        assertEquals(FinderKind.BUILDER, nav.menu(13, false)?.next)
    }

    @Test
    fun `level selectors open a range first and common selectors return to their actual parent`() {
        assertEquals(FinderKind.CLASS_RANGE, search.step(12, 0)?.next)
        assertEquals(FinderKind.DUNGEON_RANGE, search.step(14, 0)?.next)
        assertEquals(FinderKind.SEARCH, classRange.step(30, 0)?.next)
        assertEquals(FinderKind.SORT, search.step(16, 0)?.next)
        assertEquals("Floor V", builder.step(12, 0)?.selected)
        assertEquals("Any", search.step(10, 0)?.selected)
        val chooser = FinderSetup(FinderKind.FLOOR, listOf(FinderOption(34, "Floor VII")), 48)
        assertEquals(FinderKind.SEARCH, chooser.step(34, 0, search)?.next)
        assertEquals(FinderKind.BUILDER, chooser.step(48, 0, builder)?.next)
        assertEquals("Floor VII", chooser.step(34, 0, search)?.preview?.get(1))
        assertEquals("Floor V", chooser.step(48, 0, builder)?.preview?.get(1))
        assertEquals(listOf("5", "10"), search.step(12, 0)?.preview)
        assertEquals("5–10", classRange.step(30, 0, search)?.preview?.get(3))
        assertTrue("Any" in search.step(10, 0)!!.preview)
        assertFalse("Any" in builder.step(12, 0)!!.preview)
        assertTrue(search.step(search.back, 0)!!.toBrowser)
        assertFalse(builder.step(builder.confirm!!, 0)!!.toBrowser)
        assertNull(chooser.step(34, 0))
        assertNull(search.step(13, 0))
        assertNull(builder.step(13, 1))
    }

    @Test
    fun `denied rows and missing arrows never translate to clicks and only settings can reset`() {
        val roster = FinderRoster("The Catacombs", "Floor V", "", 0, 0, listOf(FinderMember("Lark", DungeonClass.MAGE, 1)))
        val group = FinderGroup(10, "Lark", roster)
        val page = FinderPage(listOf(group, group.copy(slot = 11, reason = "Class level too low")),
            FinderSettings("Any", "Any", "Any", "Any", "", "Recently Created"), next = 2)
        assertNotNull(page.step(10, 0))
        assertNull(page.step(11, 0))
        assertNull(page.step(12, 0))
        assertNull(page.step(18, 0))
        assertNotNull(page.step(26, 0))
        assertEquals(FinderKind.SEARCH, page.step(50, 0)?.next)
        assertNull(assertNotNull(page.step(50, 1)).next)
        assertNull(page.step(50, 2))
        assertNull(page.step(10, 1))
    }

    @Test
    fun `a pending preview ends on timeout or handoff without queuing a second click`() {
        val page = FinderPage(emptyList(), FinderSettings("Any", "Floor V", "5–10", "0–50", "S+", "Recently Created"))
        val step = page.step(50, 0)!!
        val nav = FinderNavigation()
        assertTrue(nav.begin(step, 0))
        assertEquals(listOf("Any", "Floor V", "S+", "5–10", "0–50", "Recently Created"), nav.step?.preview)
        assertFalse(nav.begin(page.step(45, 0)!!, 1))
        assertTrue(nav.expire(FINDER_TIMEOUT))
        assertNull(nav.step)
        assertNull(nav.menu(FINDER_TIMEOUT + 1, false))
        assertTrue(nav.begin(step, 6000))
        assertEquals(step, nav.menu(6160, false))
        assertNull(nav.step)
        assertNull(nav.menu(6200, false))
    }

    @Test
    fun `only a selected gate class or a known profile class supplies highlighting`() {
        val gate = FinderItem("nether_star", "Dungeon Classes", listOf("Currently Selected: Archer", "Click to change!"))
        assertEquals(DungeonClass.ARCHER, gateClass(gate))
        assertNull(gateClass(gate.copy(name = "Other")))
        assertNull(gateClass(gate.copy(lore = listOf("Archer"))))
        assertEquals(DungeonClass.BERSERK, profileClass("berserk"))
        assertEquals(DungeonClass.UNKNOWN, profileClass(null))
        assertEquals(DungeonClass.UNKNOWN, profileClass("unrecognized"))
    }
}
