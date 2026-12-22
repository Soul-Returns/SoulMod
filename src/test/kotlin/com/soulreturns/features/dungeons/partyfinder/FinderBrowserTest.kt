package com.soulreturns.features.dungeons.partyfinder

import com.soulreturns.features.dungeons.DungeonClass
import com.soulreturns.soulkit.ui.TableSort
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FinderBrowserTest {
    private val first = FinderGroup(
        10, "Zephyr", "The Catacombs", "Floor V", "Fast runs", 9, 15,
        listOf(FinderMember("Zephyr", DungeonClass.MAGE, 18), FinderMember("Nova", DungeonClass.ARCHER, 29)),
        "Class level too low",
    )
    private val second = first.copy(
        slot = 11, leader = "amber", note = "Learning secrets", cata = 21, skill = 0,
        members = listOf(FinderMember("amber", DungeonClass.TANK, 22)), reason = null,
    )
    private val third = first.copy(
        slot = 12, leader = "Moss", note = "Chill", cata = 21, skill = 9, reason = null,
        members = listOf(FinderMember("Moss", DungeonClass.UNKNOWN, 1)),
    )
    private val page = FinderPage(
        listOf(first, second, third), FinderSettings("Any", "Any", "Any", "Any", "", "Most recent"), next = 2,
    )

    @Test
    fun `only the first populated page preselects and a departed leader cannot leave a join target`() {
        val browser = FinderResults()
        browser.bind(page.copy(groups = emptyList()))
        browser.bind(page)
        assertSame(first, browser.current(page))
        browser.leader.value = second.leader
        val moved = second.copy(slot = 12, reason = "Party is full")
        val refresh = page.copy(groups = listOf(third.copy(slot = 11), moved))
        browser.bind(refresh)
        assertSame(moved, browser.current(refresh))
        assertFalse(browser.current(refresh)!!.joinable)
        val replaced = page.copy(groups = listOf(third.copy(slot = 12)))
        browser.bind(replaced)
        assertNull(browser.current(replaced))
        browser.bind(page)
        assertNull(browser.current(page))
    }

    @Test
    fun `local filters match teammate class and note and never substitute a visible party for the selection`() {
        val browser = FinderResults()
        browser.bind(page)
        for (input in listOf("  nOvA ", "Archer 29", "FAst ru", "pHyR")) {
            browser.query.value = input
            assertEquals(listOf(first), browser.rows(page))
            assertSame(first, browser.current(page))
        }
        browser.joinable.value = true
        assertTrue(browser.rows(page).isEmpty())
        assertNull(browser.current(page))
        assertFalse(browser.hasResults(page))
        browser.query.value = "  "
        assertEquals(listOf(second, third), browser.rows(page))
        assertTrue(browser.hasResults(page))
        assertNull(browser.current(page))
        browser.clearFilters()
        assertEquals(page.groups, browser.rows(page))
        assertSame(first, browser.current(page))
    }

    @Test
    fun `local sorts are numeric stable and reversible without changing the open party`() {
        val browser = FinderResults()
        browser.bind(page)
        browser.sort.value = TableSort(0, true)
        assertEquals(listOf(second, third, first), browser.rows(page))
        browser.sort.value = TableSort(2, false)
        assertEquals(listOf(second, third, first), browser.rows(page))
        browser.sort.value = TableSort(3, false)
        assertEquals(listOf(first, third, second), browser.rows(page))
        browser.sort.value = TableSort(5, true)
        assertEquals(listOf(second, third, first), browser.rows(page))
        assertSame(first, browser.current(page))
        browser.sort.value = null
        assertEquals(listOf(first, second, third), browser.rows(page))
    }

    @Test
    fun `changing server page keeps filters and sort but does not restore even a matching leader`() {
        val browser = FinderResults()
        browser.bind(page)
        browser.leader.value = second.leader
        browser.joinable.value = true
        browser.query.value = "  a  "
        browser.sort.value = TableSort(2, false)
        browser.clearSelection()
        val next = page.copy(previous = 1, next = null)
        browser.bind(next)
        assertEquals(2, next.number)
        assertNull(browser.current(next))
        assertEquals(listOf(second), browser.rows(next))
        browser.clearFilters()
        assertEquals(listOf(second, third, first), browser.rows(next))
        assertNull(browser.current(next))
    }

    @Test
    fun `unknown class is never highlighted even on a group containing unknown members`() {
        assertFalse(third.hasClass(DungeonClass.UNKNOWN))
        assertFalse(first.hasClass(null))
        assertTrue(first.hasClass(DungeonClass.ARCHER))
        assertFalse(second.hasClass(DungeonClass.ARCHER))
    }
}
