package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ResolvableProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MinecraftDataTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    @Test
    fun `grid focus stays in its column without changing selection or marks`() {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
        val stacks = List(5) { ItemStack.EMPTY }
        val selected = state(2)
        lateinit var grid: Grid
        lateinit var done: Button
        val tree = KitTree {
            column(align = Align.START) {
                scope(align = Align.START) {
                    grid = itemGrid(stacks, columns = 3, selectedIndex = selected.value, markOf = { i ->
                        if (i == 4) Tokens.State.OK else 0
                    }) { selected.value = it }
                    grid.children[0].enabled = false
                }
                done = button("Done") {}
            }
        }.also { it.metrics = metrics }
        tree.update(140, 120)
        val pointer = grid.children[1]
        tree.pointerMoved(pointer.x + 1f, pointer.y + 1f)
        tree.updateHover()
        assertTrue(tree.ownsNativeTooltip(pointer))

        tree.key(Keys.TAB, 0)
        assertSame(grid.children[1], tree.focused)
        tree.key(Keys.RIGHT, 0)
        tree.key(Keys.DOWN, 0)
        assertSame(grid.children[2], tree.focused, "no slot below this column in a partial row")
        tree.key(Keys.HOME, 0)
        assertSame(grid.children[1], tree.focused, "Home skips disabled slots")
        tree.key(Keys.DOWN, 0)
        assertSame(grid.children[4], tree.focused)
        tree.key(Keys.DOWN, 0)
        assertSame(grid.children[4], tree.focused, "arrows do not leak to the button below the grid")
        assertEquals(2, selected.peek())
        assertEquals("Empty slot, selected", grid.children[2].narration())
        assertEquals("Empty slot, marked", grid.children[4].narration())

        tree.key(Keys.SPACE, 0)
        tree.update(140, 120)
        assertEquals(4, selected.peek())
        assertSame(grid.children[4], tree.focused)
        assertEquals("Empty slot, marked, selected", grid.children[4].narration())
        assertEquals("Empty slot", grid.children[2].narration())
        tree.updateHover()
        assertTrue(tree.ownsNativeTooltip(grid.children[4]))
        assertFalse(tree.ownsNativeTooltip(grid.children[1]))
        tree.pointerMoved(pointer.x + 2f, pointer.y + 1f)
        tree.updateHover()
        assertTrue(tree.ownsNativeTooltip(grid.children[1]))
        assertFalse(tree.ownsNativeTooltip(grid.children[4]))
        tree.key(Keys.HOME, 0)
        tree.key(Keys.END, 0)
        assertSame(grid.children[4], tree.focused)
        tree.key(Keys.TAB, 0)
        assertSame(done, tree.focused)
    }

    @Test
    fun `narrow rank keeps the You cue and full total beside the clipped name`() {
        val name = "AReallyLongPlayerName"
        lateinit var row: Node
        val tree = KitTree {
            column {
                row = rankRow(0, 123, null, name, 1234L, 1f, highlight = true, format = KitNumbers::grouped)
            }
        }.also { it.metrics = metrics }
        tree.update(126, 40)
        val identity = row.children.single { it.children.isNotEmpty() }
        val username = identity.children[0]
        val cue = identity.children[1]
        val total = row.children.last()
        assertTrue(username.w < name.length * 6)
        assertTrue(username.x + username.w <= cue.x)
        assertTrue(cue.x + cue.w <= total.x)
        assertEquals("you", cue.narration()?.lowercase())
        assertEquals(30, total.w)
        assertEquals(row.contentX + row.contentW, total.x + total.w)
        assertEquals("123, $name, you, 1,234", row.narration())
    }

    @Test
    fun `face stack gives the full hidden count when only the bubble fits`() {
        val profile = ResolvableProfile.createUnresolved("Meadow")
        lateinit var single: Flex
        lateinit var group: Flex
        val tree = KitTree {
            column(align = Align.START) {
                single = faceStack(listOf(profile), size = 18)
                group = faceStack(List(104) { profile }, size = 18, max = 1)
            }
        }.also { it.metrics = metrics }
        tree.update(100, 50)
        val bubble = group.children.single()
        assertEquals("1 player", single.narration())
        assertEquals("104 players", group.narration())
        assertEquals("104 more", bubble.narration())
        assertTrue(bubble.w > metrics.textWidth("+104", Tokens.Type.SMALL))
    }

    @Test
    fun `formatted text measures spaces and empty lines rather than collapsing them`() {
        val node = formatted("  §nA  §rB\n\nC\n", wrap = false)
        node.measure(200, 200, metrics)
        assertEquals(36, node.mw)
        assertEquals(4 * lineHeightOf(node.style), node.mh)
    }

    @Test
    fun `a color change only splits a word that cannot fit on a line`() {
        val short = formatted("AAA §aAB§bCD")
        short.measure(36, 200, metrics)
        assertEquals(24, short.mw, "the second word moves together")
        assertEquals(2 * lineHeightOf(short.style), short.mh)

        val long = formatted("§aABC§bDEFGH")
        long.measure(24, 200, metrics)
        assertEquals(24, long.mw, "a long word uses the available width instead of overflowing")
        assertEquals(2 * lineHeightOf(long.style), long.mh)
    }

    private fun formatted(text: String, wrap: Boolean = true) =
        MinecraftTextNode(McFormat.parse(text), Tokens.Type.BODY, color = null, wrap = wrap, shadow = false)
}
