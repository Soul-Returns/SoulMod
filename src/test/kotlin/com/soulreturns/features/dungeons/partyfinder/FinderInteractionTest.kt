package com.soulreturns.features.dungeons.partyfinder

import com.soulreturns.features.dungeons.DungeonClass
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.LayoutContext
import net.minecraft.SharedConstants
import net.minecraft.core.component.DataComponentMap
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.CustomData
import net.minecraft.world.item.component.ResolvableProfile
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FinderInteractionTest {
    private val clicks = mutableListOf<Pair<Int, Int>>()
    private val browser = FinderBrowser()
    private val settings = FinderSettings("The Catacombs", "Floor V", "0–50", "0–50", "", "Recently Created")

    private fun tree(page: FinderPage) = KitTree {
        browser.build(this, page, DungeonClass.ARCHER, false, { slot, button -> clicks.add(slot to button) },
            { error("Unexpected close") }, { slot -> ResolvableProfile.createUnresolved(page.groups.first { it.slot == slot }.leader) })
    }.also {
        it.metrics = object : LayoutContext {
            override fun textWidth(text: String, style: TypeStyle) = text.length * 6f
        }
        it.update(994, 566)
    }

    private fun KitTree.click(label: String, button: Int = Keys.MOUSE_LEFT) {
        val node = inspect().first { it.visible && it.text.substringBefore(',') == label }
        val x = node.x + node.w / 2f
        val y = node.y + node.h / 2f
        pointerDown(x, y, button)
        pointerUp(x, y, button)
        update(994, 566)
    }

    @BeforeTest
    fun bootstrap() {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
    }

    private fun stack(item: Item): ItemStack {
        val holder = item.builtInRegistryHolder()
        if (!holder.areComponentsBound()) holder.bindComponents(DataComponentMap.EMPTY)
        return ItemStack(item)
    }

    @Test
    fun `ordinary paper and unmarked lookalikes cannot acknowledge the note draft`() {
        val paper = stack(Items.PAPER)
        assertNull(paper.finderNoteText())
        val marker = CustomData.of(CompoundTag().apply { putBoolean("AnvilUIBlockDrop", true) })
        paper.set(DataComponents.CUSTOM_DATA, marker)
        assertEquals("", paper.finderNoteText())
        paper.set(DataComponents.CUSTOM_NAME, Component.literal("§rS+ runs"))
        assertEquals("S+ runs", paper.finderNoteText())
        val other = stack(Items.BOOK)
        other.set(DataComponents.CUSTOM_DATA, marker)
        assertNull(other.finderNoteText())
    }

    @Test
    fun `selecting a matching class does not join and a locked party cannot be joined`() {
        val locked = FinderGroup(10, "Dawn", FinderRoster("The Catacombs", "Floor V", "Fast", 35, 0,
            listOf(FinderMember("Dawn", DungeonClass.MAGE, 40))), "Requires Catacombs Level 35!")
        val free = FinderGroup(11, "Night", FinderRoster("The Catacombs", "Floor V", "Learning", 0, 0,
            listOf(FinderMember("Night", DungeonClass.ARCHER, 20))))
        val t = tree(FinderPage(listOf(locked, free), settings))
        t.click("Join party")
        t.click("Learning")
        assertTrue(t.inspect().any { it.visible && it.text == "Archer in party" })
        assertTrue(clicks.isEmpty())
        t.click("Join party")
        assertEquals(listOf(11 to 0), clicks)
    }

    @Test
    fun `reset needs confirmation and cancellation leaves the settings action intact`() {
        val t = tree(FinderPage(emptyList(), settings))
        t.click("Search settings", Keys.MOUSE_RIGHT)
        assertTrue(t.hasOverlay)
        t.key(Keys.ESCAPE, 0)
        t.update(994, 566)
        assertTrue(clicks.isEmpty())
        t.click("Search settings")
        t.click("Search settings", Keys.MOUSE_RIGHT)
        t.click("Reset settings")
        assertEquals(listOf(50 to 0, 50 to 1), clicks)
    }
}
