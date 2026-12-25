package com.soulreturns.features.search

import com.soulreturns.features.islandchests.StoredChestItem
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.*
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SearchSectionsTest {
    private val source = object : SearchSource by StorageSource {
        override fun section(item: StoredChestItem, itemKey: String, hits: List<SearchHit>) = SearchSection(
            "1 page", null, "Cannot travel here", true,
            listOf(HitCard("E2", "Ender Chest 2", hits.single().count, "Remembered")), false,
        )
    }

    @Test
    fun `closed sources retain their warning and expansion survives a refresh but not a profile reset`() {
        val place = object : SearchPlace { override val key = "e2" }
        val item = StoredChestItem("minecraft:iron_ingot", "IRON_INGOT", "Iron", emptyList(), 16)
        val row = SearchRow("iron", item, "Iron", "iron", mapOf(source.id to listOf(SearchHit(place, 16, 1))))
        val sections = SearchSections(state("iron"))
        val tree = KitTree { column { sections.build(this, row, listOf(source)) } }
        tree.metrics = object : LayoutContext {
            override fun textWidth(text: String, style: TypeStyle) = text.length * 6f
        }
        fun shown(label: String) = tree.inspect().any { it.visible && it.text == label }
        tree.update(360, 240)
        assertTrue(shown("Cannot travel here"))
        assertFalse(shown("Ender Chest 2"))
        val title = tree.inspect().first { it.visible && it.text == source.label }
        val x = title.x + title.w / 2f
        val y = title.y + title.h / 2f
        tree.pointerDown(x, y, Keys.MOUSE_LEFT)
        tree.pointerUp(x, y, Keys.MOUSE_LEFT)
        tree.update(360, 240)
        assertTrue(shown("Ender Chest 2"))
        tree.invalidate()
        tree.update(360, 240)
        assertTrue(shown("Ender Chest 2"))
        sections.reset()
        tree.update(360, 240)
        assertFalse(shown("Ender Chest 2"))
        assertTrue(shown("Cannot travel here"))
    }
}
