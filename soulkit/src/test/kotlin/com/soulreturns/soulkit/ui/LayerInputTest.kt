package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LayerInputTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    @Test
    fun `a button's secondary click requires release inside and never replaces normal activation`() {
        val actions = mutableListOf<String>()
        lateinit var button: Button
        val t = KitTree {
            column {
                button = button("Options") { actions.add("open") }
                button.onRightClick = { actions.add("reset") }
            }
        }
        t.metrics = metrics
        t.update(340, 220)
        fun click(which: Int, releaseY: Float = 5f) {
            t.pointerDown(5f, 5f, which)
            t.pointerUp(5f, releaseY, which)
        }

        click(Keys.MOUSE_RIGHT, 100f)
        click(Keys.MOUSE_MIDDLE)
        assertTrue(actions.isEmpty())
        click(Keys.MOUSE_RIGHT)
        click(Keys.MOUSE_LEFT)
        t.key(Keys.ENTER, 0)
        button.enabled = false
        click(Keys.MOUSE_RIGHT)
        click(Keys.MOUSE_LEFT)
        assertEquals(listOf("reset", "open", "open"), actions)
    }

    @Test
    fun `a fixed desktop layout fits both short widescreens and narrow windows`() {
        assertEquals(0.75f, layoutScaleLimit(1600, 450, 1000, 600))
        assertEquals(0.8f, layoutScaleLimit(800, 900, 1000, 600))
        assertEquals(1.6f, layoutScaleLimit(1600, 450, 1000, 0))
        assertEquals(Float.POSITIVE_INFINITY, layoutScaleLimit(1600, 450, 0, 0))
        assertEquals(Float.POSITIVE_INFINITY, layoutScaleLimit(0, 0, 1000, 600))
    }

    @Test
    fun `one physical press can dismiss or activate only one layer but arrow navigation repeats`() {
        val keys = ActivationKeys()
        for (key in listOf(Keys.ENTER, Keys.KP_ENTER, Keys.SPACE, Keys.ESCAPE)) {
            assertFalse(keys.repeated(key))
            repeat(3) {
                assertFalse(keys.repeated(Keys.DOWN))
                assertFalse(keys.repeated(Keys.BACKSPACE))
                assertTrue(keys.repeated(key))
            }
            keys.release(key)
            assertFalse(keys.repeated(key))
        }
        keys.clear()
        assertFalse(keys.repeated(Keys.ESCAPE))
    }

    @Test
    fun `keyboard help takes precedence over a stationary pointer and Esc hides only the help`() {
        var closed = false
        lateinit var focused: Button
        lateinit var hovered: Button
        val t = KitTree {
            column {
                focused = button("First") {}.tooltip("Keyboard help")
                hovered = button("Second") {}.tooltip("Mouse help")
            }
        }
        t.metrics = metrics
        t.onEscape = { closed = true }
        t.update(340, 220)
        t.pointerMoved(hovered.x + 1f, hovered.y + 1f)
        t.key(Keys.TAB, 0)
        t.updateHover(20L)
        assertEquals(focused, t.tipNode)
        assertEquals("Keyboard help", t.tip.shownText(20L))
        t.tip.present(20L) { true }
        assertTrue(t.key(Keys.ESCAPE, 0))
        t.updateHover(600L)
        assertNull(t.tip.shownText(600L))
        assertFalse(closed)
        t.pointerMoved(hovered.x + 4f, hovered.y + 1f)
        t.updateHover(620L)
        assertEquals(hovered, t.tipNode)
        t.key(Keys.ESCAPE, 0)
        assertTrue(closed)
    }

    @Test
    fun `help from an opener cannot cover a menu or take its Escape`() {
        lateinit var opener: Button
        val t = KitTree {
            column { opener = button("Sort") {}.tooltip("Sort by name") }
        }
        t.metrics = metrics
        t.update(340, 220)
        t.pointerMoved(opener.x + 2f, opener.y + 2f)
        t.updateHover()
        assertEquals(opener, t.tipNode)
        t.open(KitOverlay("sort", Placement.BELOW, anchor = opener) { button("Name") {} })
        t.update(340, 220)
        t.updateHover()
        assertNull(t.tipNode)
        assertFalse(t.ownsNativeTooltip(opener))
        assertTrue(t.key(Keys.ESCAPE, 0))
        assertFalse(t.hasOverlay)
    }

    @Test
    fun `a scope opening a drawer cancels a held press and cannot leave the covered control focused`() {
        val open = state(false)
        var presses = 0
        lateinit var opener: Button
        val t = KitTree {
            scope {
                drawerHost(open.value, { open.value = false }, drawer = { button("Close") { open.value = false } }) {
                    opener = button("Details") { presses++ }
                }.fixedHeight(300)
            }
        }
        t.metrics = metrics
        t.update(680, 300)
        val x = opener.x + 4f
        val y = opener.y + 4f
        t.pointerDown(x, y, Keys.MOUSE_LEFT)
        open.value = true
        t.update(680, 300)
        assertFalse(opener.state.pressed)
        assertFalse(opener.state.focused)
        assertEquals("Close", t.focused?.label)
        t.pointerUp(x, y, Keys.MOUSE_LEFT)
        assertEquals(0, presses)
        t.key(Keys.ESCAPE, 0)
        t.update(680, 300)
        assertEquals(opener, t.focused)
        assertFalse(t.focusVisible)
    }
}
