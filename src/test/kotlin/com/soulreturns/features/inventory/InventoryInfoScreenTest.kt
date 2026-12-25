package com.soulreturns.features.inventory

import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.KitState
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.state
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InventoryInfoScreenTest {
    @Test
    fun `moving a stat past an unknown id keeps it and changes which tile overflows`() {
        val ids = state(listOf("skyblock_level", "skill_average", "catacombs", "class_average", "future", "secrets", "profile"))
        val tree = stats(ids)
        val before = InventoryInfo.fitting(ids.peek(), bars = true, layout = 0)
        assertEquals(setOf("profile", "skyblock_level", "skill_average", "catacombs", "class_average"), before)
        val up = tree.inspect().single { it.text.substringBefore(',') == "Move Dungeon Secrets up" }
        val x = up.x + up.w / 2f
        val y = up.y + up.h / 2f
        tree.pointerDown(x, y, Keys.MOUSE_LEFT)
        tree.pointerUp(x, y, Keys.MOUSE_LEFT)
        assertTrue("future" in ids.peek())
        assertEquals(before - "class_average" + "secrets", InventoryInfo.fitting(ids.peek(), bars = true, layout = 0))
        tree.update(436, 600)
        assertTrue(tree.key(Keys.HOME, 0))
        assertEquals("secrets", ids.peek().first())
    }

    @Test
    fun `keyboard focus follows a stat between available and selected`() {
        val ids = state(listOf("profile"))
        val tree = stats(ids)
        tree.requestFocus("skill_farming", visible = true)
        tree.update(436, 600)
        assertTrue(tree.key(Keys.SPACE, 0))
        tree.update(436, 600)
        assertEquals(listOf("profile", "skill_farming"), ids.peek())
        assertEquals("skill_farming", tree.focused?.key)
        assertTrue(tree.key(Keys.SPACE, 0))
        tree.update(436, 600)
        assertEquals(listOf("profile"), ids.peek())
        assertEquals("skill_farming", tree.focused?.key)
    }

    @Test
    fun `a sixth row fits only when the five progress bars are hidden`() {
        val rows = listOf("skyblock_level", "catacombs", "selected_class", "skill_farming", "skill_mining", "profile", "secrets")
        assertEquals(rows.take(5).toSet(), InventoryInfo.fitting(rows, bars = true, layout = 1))
        assertEquals(rows.take(6).toSet(), InventoryInfo.fitting(rows, bars = false, layout = 1))
    }

    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    private fun stats(ids: KitState<List<String>>): KitTree {
        lateinit var tree: KitTree
        tree = KitTree { scope(gap = 9) { inventoryStats(tree, ids.value, layout = 0, bars = true, edit = ids::update) } }
        tree.metrics = metrics
        tree.update(436, 600)
        return tree
    }
}
