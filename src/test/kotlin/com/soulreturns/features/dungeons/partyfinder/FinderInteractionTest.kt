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
    private val browser = FinderBrowser("Scout") { null }
    private val settings = FinderSettings("The Catacombs", "Floor V", "0–50", "0–50", "", "Recently Created")

    private fun tree(page: FinderPage) = tree { page }

    private fun tree(current: () -> FinderPage) = KitTree {
        val page = current()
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
        val t = tree(FinderPage(listOf(locked, other), settings))
        t.click("Join party")
        t.click("Learning")
        assertTrue(t.inspect().any { it.visible && it.text == "Archer in party" })
        assertTrue(clicks.isEmpty())
        t.click("Join party")
        assertEquals(listOf(other.slot to 0), clicks)
    }

    private val mine = FinderRoster("The Catacombs", "Floor VII", "No duplicates", 31, 30, listOf(
        FinderMember("Ember", DungeonClass.HEALER, 30), FinderMember("Scout", DungeonClass.ARCHER, 32),
        FinderMember("Sky", DungeonClass.MAGE, 34), FinderMember("Oak", DungeonClass.TANK, 30),
    ))
    private val other = FinderGroup(12, "Night", FinderRoster("The Catacombs", "Floor V", "Learning", 0, 0,
        listOf(FinderMember("Night", DungeonClass.ARCHER, 20))))

    private fun KitTree.shows(label: String, kind: String? = null) =
        inspect().any { it.visible && (kind == null || it.kind == kind) && it.text.substringBefore(',') == label }

    @Test
    fun `pinned party is read only and remains reachable while comparing and filtering`() {
        val t = tree(FinderPage(listOf(other), settings, yourParty = mine))
        assertTrue(t.shows("You") && t.shows("1 open spot") && t.shows("1 other party"))
        assertTrue(t.inspect().single { it.kind == "ListRow" }.text.endsWith(", selected"))
        assertTrue(!t.shows("Leader", "Chip") && !t.shows("Join party"))
        t.click("Learning")
        assertTrue(t.shows("Join party") && t.shows("Leader", "Chip") && t.shows("Your Party", "ListRow"))
        t.click("Your Party")
        assertTrue(t.shows("You") && !t.shows("Join party"))
        t.click("Joinable only")
        t.click("Filter this page")
        t.char('z'.code)
        t.update(994, 566)
        assertTrue(t.shows("No matches on this page") && t.shows("Your Party") && t.shows("You"))
        t.click("Clear filters")
        assertTrue(clicks.isEmpty())
        t.click("Learning")
        t.click("Join party")
        assertEquals(listOf(12 to 0), clicks)
    }

    @Test
    fun `an empty search still shows the live roster and never retains it after leaving`() {
        var page = FinderPage(emptyList(), settings, yourParty = mine)
        val t = tree { page }
        assertTrue(t.shows("No other parties found") && t.shows("4/5"))
        t.click("Refresh")
        val full = mine.copy(members = mine.members + FinderMember("Leaf", DungeonClass.BERSERK, 33))
        page = page.copy(groups = listOf(other), yourParty = full)
        t.invalidate()
        t.update(994, 566)
        assertTrue(t.shows("5/5") && t.shows("Leaf") && !t.shows("0 open spots") && !t.shows("Join party"))
        t.click("Learning")
        t.click("Refresh")
        page = page.copy(groups = emptyList())
        t.invalidate()
        t.update(994, 566)
        assertTrue(t.shows("Leaf") && !t.shows("Join party"))
        page = page.copy(groups = listOf(other), yourParty = null)
        t.invalidate()
        t.update(994, 566)
        assertTrue(t.shows("Current search") && !t.shows("Your Party") && !t.shows("Leaf") && !t.shows("Join party"))
        assertEquals(listOf(46 to 0, 46 to 0), clicks)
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
