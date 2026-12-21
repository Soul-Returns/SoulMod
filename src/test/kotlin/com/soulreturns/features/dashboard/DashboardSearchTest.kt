package com.soulreturns.features.dashboard

import com.soulreturns.config.gui.ConfigRegistry
import com.soulreturns.config.gui.menu.MenuSearch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The dashboard palette: what it lists, in which order, what Enter does, and what never shows. */
class DashboardSearchTest {
    private val index by lazy { MenuSearch.index(ConfigRegistry.cards, ConfigRegistry.settingsTabs.filter { it.id != "dev" }, ConfigRegistry.optionSynonyms) }

    private fun search(q: String, dev: Boolean = false, rightNow: List<String> = emptyList()) =
        DashboardSearch.entries(q, index, rightNow.mapNotNull { ConfigRegistry.card(it) }, dev, { false }, ConfigRegistry::pathOf)

    @Test
    fun emptyQueryListsTheSwitchesHereThenEveryPlace() {
        val rows = search("", rightNow = listOf("nucleus"))
        assertEquals(DashboardSearch.NOW, rows.first().group)
        assertEquals(SearchEntry.FEATURE, rows.first().kind)
        assertEquals("Nucleus run tracker", rows.first().title)
        assertEquals("Off · Mining › Crystal Hollows", rows.first().sub)
        assertTrue(rows.any { it.title == "Edit HUD" && it.kind == SearchEntry.OPEN })
        assertTrue(rows.none { it.group == DashboardSearch.DEV })
    }

    @Test
    fun toolsAndContestsRemainDirectlySearchableWithoutOpeningASubmenu() {
        for (title in listOf("More tools", "Scoreboard", "Sounds", "Search everywhere", "Chat settings", "Dragon loot", "Sound replacer", "Wardrobe", "Contests")) {
            val result = search(title).first()
            assertEquals(title, result.title)
            assertEquals(SearchEntry.OPEN, result.kind)
        }
    }

    @Test
    fun aStrongToolMatchLeadsAFeatureMatchOpensItsCard() {
        val keys = search("keybinds")
        assertEquals("Keybinds", keys.first().title)
        assertEquals(DashboardSearch.JUMP, keys.first().group)
        val sprint = search("sprint")
        val first = sprint.first()
        assertEquals("Toggle sprint", first.title)
        assertEquals(SearchEntry.FEATURE, first.kind)
        assertEquals(DashboardSearch.FEATURES, first.group)
        // Settings rows jump; groups stay together.
        assertTrue(search("gui scale").any { it.kind == SearchEntry.JUMP && it.title == "UI Scale" && it.group == DashboardSearch.SETTINGS })
        val groups = search("e").map { it.group }
        assertEquals(groups.distinct().size - 1, groups.zipWithNext().count { it.first != it.second })
    }

    @Test
    fun aSettingNamedByTheQueryLeadsAFeatureThatOnlyHasItAsAKeyword() {
        // Enter on the first row would otherwise open the whole Chat feature instead of the setting.
        val first = search("timestamps").first()
        assertEquals("Timestamps", first.title)
        assertEquals(SearchEntry.JUMP, first.kind)
    }

    @Test
    fun aToolShowsOnceNotAlsoAsItsFeatureCard() {
        val rows = search("inventory buttons")
        assertEquals(1, rows.count { it.title.equals("Inventory Buttons", ignoreCase = true) })
    }

    @Test
    fun playerLookup() {
        assertEquals("Look up Kibo_", search("Kibo_").last().title)
        assertEquals(SearchEntry.LOOKUP, search("Kibo_").last().kind)
        assertEquals("Kibo_", DashboardSearch.lookupName("/sp Kibo_"))
        assertEquals("Kibo_", DashboardSearch.lookupName("sp Kibo_"))
        assertNull(DashboardSearch.lookupName("two words"))
        assertNull(DashboardSearch.lookupName("seventeen_letters"))
    }

    @Test
    fun hiddenEntriesStayHidden() {
        // Developer entries only with developer access.
        assertTrue(search("backend diagnostics").none { it.group == DashboardSearch.DEV })
        assertTrue(search("backend diagnostics", dev = true).any { it.group == DashboardSearch.DEV })
        // Auto meow is a secret until found: neither its card nor its settings show, whatever is typed.
        for (q in listOf("meow", "auto meow", "cat", "secret", "")) {
            val leaks = search(q, dev = true).filter { it.card?.id == "meow" || it.title.contains("Auto meow", ignoreCase = true) || it.sub.orEmpty().contains("Auto meow", ignoreCase = true) }
            assertTrue(leaks.isEmpty(), "$q: " + leaks.joinToString { "${it.group}/${it.title}/${it.sub}" })
        }
    }
}
