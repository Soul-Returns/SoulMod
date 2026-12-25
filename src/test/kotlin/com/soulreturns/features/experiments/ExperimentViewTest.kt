package com.soulreturns.features.experiments

import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.NodeInfo
import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.ItemStack
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExperimentViewTest {
    @BeforeTest
    fun bootstrap() {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
    }

    private data class Press(val slot: Int, val click: Experiments.Click, val judged: Boolean)

    private class Page(menu: ExpFlow.Menu) {
        val presses = mutableListOf<Press>()
        val view = ExperimentView(menu, Array(menu.size) { ItemStack.EMPTY }, emptyMap(), { error("Not a slot click") }) { slot, click, judged ->
            presses += Press(slot, click, judged)
            true
        }
        val tree = KitTree { experiment(view) }.apply {
            metrics = object : LayoutContext {
                override fun textWidth(text: String, style: TypeStyle) = text.length * 6f
            }
        }

        fun frame(now: Long = 0L) {
            if (view.sync(now, warn = true, needMeter = false)) tree.invalidate()
            tree.update(view.minWidth, view.minHeight)
        }

        fun press(node: NodeInfo, button: Int, expected: Press?) {
            assertTrue(node.visible && node.interactive, node.text)
            val x = node.x + node.w / 2f
            val y = node.y + node.h / 2f
            val before = presses.toList()
            tree.pointerDown(x, y, button)
            val after = if (expected == null) before else before + expected
            assertEquals(after, presses, "${node.text} on down")
            tree.pointerUp(x, y, button)
            assertEquals(after, presses, "${node.text} on release")
        }
    }

    @Test
    fun `only practice converts primary and secondary presses into the right-click play variant`() {
        val flow = ExpFlow()
        val menus = HashMap<String, ExpFlow.Menu>()
        ExpReplay.feed(flow, ExpReplay.events("menus")) { event ->
            val menu = flow.menu ?: return@feed
            if (event.k == "content") menus[menu.title] = menu
        }
        val table = Page(menus.getValue("Experimentation Table"))
        table.frame()
        val practice = table.tree.inspect().first { it.text.startsWith("Practice") && it.interactive }
        val action = Press(29, Experiments.PRACTICE_CLICK, false)
        table.press(practice, Keys.MOUSE_MIDDLE, null)
        table.press(practice, Keys.MOUSE_RIGHT, action)
        table.frame()
        table.press(practice, Keys.MOUSE_LEFT, action)

        val stakes = Page(menus.getValue("Superpairs ➜ Stakes"))
        stakes.frame()
        val row = stakes.tree.inspect().first { it.interactive && it.text.startsWith("Transcendent,") }
        stakes.press(row, Keys.MOUSE_RIGHT, null)
        stakes.press(row, Keys.MOUSE_LEFT, Press(31, Experiments.MENU_CLICK, false))
        val back = stakes.tree.inspect().first { it.text.startsWith("Go Back") && it.interactive }
        stakes.press(back, Keys.MOUSE_LEFT, Press(48, Experiments.MENU_CLICK, false))
        val result = Page(menus.getValue("Experiment Over"))
        result.frame()
        val decline = result.tree.inspect().first { it.interactive && it.text == "Decline rewards" }
        result.press(decline, Keys.MOUSE_RIGHT, null)
        result.press(decline, Keys.MOUSE_LEFT, Press(15, Experiments.MENU_CLICK, false))
        val rewards = Page(menus.getValue("Superpairs Rewards"))
        rewards.frame()
        assertTrue(rewards.tree.inspect().none { it.text.startsWith("Decline") })
        val claim = rewards.tree.inspect().first { it.interactive && it.text.startsWith("Claim rewards") }
        val rewardSlot = checkNotNull(rewards.view.menu.rewards()).slot
        rewards.press(claim, Keys.MOUSE_LEFT, Press(rewardSlot, Experiments.MENU_CLICK, false))
    }

    @Test
    fun `a pling opens input before the clock and a conflicting echo removes guidance without a slot packet`() {
        val flow = ExpFlow()
        val board = MutableList<ExpItem?>(54) { ExpItem("black_stained_glass_pane") }
        board[4] = ExpItem("bookshelf", 1, "Round: 1")
        board[49] = ExpItem("glowstone", 1, "Remember the pattern!")
        val colors = listOf("Red", "Blue", "Lime", "Yellow", "Aqua", "Green", "Cyan", "Orange", "Purple", "Pink")
        for ((i, name) in colors.withIndex()) {
            val top = 9 + i / 5 * 18 + i % 5
            val dye = if (name == "Aqua") "light_blue" else name.lowercase()
            val glass = ExpItem("${dye}_stained_glass", 1, name)
            board[top] = glass
            board[top + 9] = glass
        }
        flow.open(4, "Chronomatron (Metaphysical)", 6, 0)
        flow.contents(4, board, 0)
        val page = Page(checkNotNull(flow.menu))
        page.frame()
        assertTrue(page.tree.inspect().any { it.visible && it.text == "Watch" })
        flow.press(9, 20)
        page.frame(20)
        assertTrue(page.tree.inspect().any { it.visible && it.text.startsWith("Blocked · Watching") })
        flow.sound(ChronoModel.PLING, 0.5556f, 750)
        page.frame(750)
        val red = page.tree.inspect().first { it.interactive && it.text.startsWith("Red, next") }
        page.press(red, Keys.MOUSE_RIGHT, null)
        page.press(red, Keys.MOUSE_LEFT, Press(9, Experiments.CHRONO_CLICK, true))
        flow.sound(ChronoModel.PLING, 0.6190f, 800)
        page.frame(800)
        val after = page.tree.inspect()
        assertTrue(after.any { it.visible && it.text == "Solver off" })
        assertTrue(after.none { it.text.startsWith("Red, next") })
        page.frame(1821)
        assertTrue(page.tree.inspect().any { it.visible && it.text.contains("Hypixel echoed") })
    }

    @Test
    fun `every row of the captured grids uses the server order including the gaps in superpairs`() {
        for (capture in listOf("exp-30", "exp-36")) {
            val flow = ExpFlow()
            var checked = false
            ExpReplay.feed(flow, ExpReplay.events(capture)) { event ->
                if (checked) return@feed
                val menu = flow.menu ?: return@feed
                if (menu.state != ExpFlow.State.ACTIVE || menu.model == null) return@feed
                val page = Page(menu)
                page.frame(event.t)
                val cells = page.tree.inspect().filter { it.kind == "GameCell" }.sortedWith(compareBy({ it.y }, { it.x }))
                val pairs = capture == "exp-36"
                val expected = if (pairs) (1..4).flatMap { row -> (1..7).map { col -> row * 9 + col } } else (9..44).toList()
                val click = if (pairs) Experiments.SUPERPAIRS_CLICK else Experiments.ULTRA_CLICK
                assertEquals(expected.size, cells.size)
                for ((i, slot) in expected.withIndex()) page.press(cells[i], Keys.MOUSE_LEFT, Press(slot, click, true))
                checked = true
            }
            assertTrue(checked, capture)
        }
    }
}
