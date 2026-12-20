package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.icon.KitIconAtlas
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The gallery's rail: known groups in order, one page per id, and every page its own existing icon. */
class RegistryTest {
    @Test
    fun `pages are grouped in rail order with unique ids and icons`() {
        val groups = PAGES.map { it.group }
        for (g in groups) assertTrue(g in GROUPS, "unknown group $g")
        assertEquals(groups.sortedBy { GROUPS.indexOf(it) }, groups, "grouped in rail order")
        assertEquals(PAGES.size, PAGES.map { it.id }.toSet().size, "duplicate page id")
        val commands = EXAMPLES.map { it.id } + listOf("hud", "slowmo")
        for (page in PAGES) assertTrue(page.id !in commands, "/soulkit ${page.id} opens a different destination")
        val repeated = PAGES.groupBy { it.icon }.filterValues { it.size > 1 }.mapValues { (_, ps) -> ps.map { it.id } }
        assertTrue(repeated.isEmpty(), "icons used twice: $repeated")
        for (p in PAGES) assertTrue(p.icon in KitIconAtlas.NAMES, "${p.id}: no icon '${p.icon}'")
    }
}
