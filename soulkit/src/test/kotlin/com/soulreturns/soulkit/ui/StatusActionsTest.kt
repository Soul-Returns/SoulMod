package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

class StatusActionsTest {
    private var now = 1000L
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    private fun tree(content: KitBuilder.() -> Unit): KitTree {
        Motion.clock = { now }
        return KitTree(content = content).also { it.metrics = metrics }
    }

    @AfterTest
    fun resetClock() = Motion.resetClock()

    @Test
    fun `narrow banner flows the actions after the full copy and keeps each hit box inside`() {
        var result = ""
        lateinit var banner: Banner
        val tree = tree {
            column {
                banner = banner("Connection interrupted", "The file settings-backup-this-week.json is still available.", icon("warn"), onDismiss = { result = "dismiss" }) {
                    button("View details") { result = "details" }
                    button("Retry upload") { result = "retry" }
                }
            }
        }
        tree.update(182, 420)
        val first = tree.focusOrder[0]
        val second = tree.focusOrder[1]
        val close = tree.focusOrder[2]
        val copy = tree.inspect().single { it.text.startsWith("The file") }
        assertTrue(copy.h > lineHeightOf(Tokens.Type.DETAIL))
        assertTrue(first.y >= copy.y + copy.h)
        assertTrue(second.y >= first.y + first.h)
        for (button in tree.focusOrder) {
            assertTrue(button.x >= banner.x && button.x + button.w <= banner.x + banner.w)
            assertTrue(button.y + button.h <= banner.y + banner.h)
        }
        assertTrue(close.narration()!!.contains("Connection interrupted"))
        tree.setFocus(second, true)
        tree.key(Keys.SPACE, 0)
        assertEquals("retry", result)
        tree.key(Keys.TAB, 0)
        tree.key(Keys.ENTER, 0)
        assertEquals("dismiss", result)
        tree.update(630, 420)
        val wideCopy = tree.inspect().single { it.text.startsWith("The file") }
        assertTrue(tree.focusOrder[0].y < wideCopy.y + wideCopy.h)
        assertTrue(tree.focusOrder[0].x + tree.focusOrder[0].w <= tree.focusOrder[1].x)
    }

    @Test
    fun `empty state wraps unbroken copy and a long action without cutting off keyboard access`() {
        var invoked = false
        lateinit var state: Flex
        val tree = tree {
            column {
                state = emptyState(icon("chest"), "No saved profiles on this device", "settings-backup-this-week.json", actionLabel = "Restore the last saved profile") { invoked = true }
            }
        }
        tree.update(156, 450)
        val copy = state.children.filterIsInstance<Flex>().single()
        for (line in copy.children) {
            assertTrue(line.h > lineHeightOf(assertIs<CenteredText>(line).style))
            assertTrue(line.x >= state.x && line.x + line.w <= state.x + state.w)
        }
        val action = tree.focusOrder.single()
        assertTrue(action.y >= copy.y + copy.h)
        assertTrue(action.x >= 0 && action.x + action.w <= 156)
        tree.key(Keys.TAB, 0)
        tree.key(Keys.ENTER, 0)
        assertTrue(invoked)
    }

    @Test
    fun `toast arrival keeps focus and keyboard inspection pauses all until escape without running the action`() {
        val toasts = KitToasts()
        var runs = 0
        val recovery = ToastAction("Undo") { runs++ }
        val tree = tree {
            stack {
                column { button(recovery.label, onClick = recovery.run) }
                toastStack(toasts)
            }
        }
        tree.update(280, 300)
        tree.key(Keys.TAB, 0)
        val persistent = tree.focused
        val a = toasts.push("First", durationMs = 1000)
        val b = toasts.push("Second", durationMs = 1000, action = recovery)
        tree.update(280, 300)
        assertSame(persistent, tree.focused)
        now += 250
        tree.key(Keys.TAB, 0)
        assertTrue(tree.focused!!.narration()!!.contains("Dismiss Second"))
        tree.key(Keys.TAB, 0)
        assertTrue(tree.focused!!.narration()!!.contains("Undo: Second"))
        tree.update(280, 300)
        now += 2000
        tree.update(280, 300)
        assertEquals(250L, a.elapsed(now))
        assertEquals(250L, b.elapsed(now))
        assertTrue(tree.key(Keys.ESCAPE, 0))
        tree.update(280, 300)
        assertEquals(0, runs)
        assertTrue(b.isLeaving)
        assertSame(persistent, tree.focused)
        tree.key(Keys.ENTER, 0)
        assertEquals(1, runs)
    }

    @Test
    fun `toast hover pauses time and releasing over a different control cancels the press`() {
        val toasts = KitToasts()
        var runs = 0
        val t = toasts.push("A long title that needs several lines", "Your changes were kept.", icon("check"), durationMs = 1000, action = ToastAction("Restore last profile") { runs++ })
        val tree = tree { toastStack(toasts, ToastCorner.BOTTOM_LEFT) }
        tree.update(192, 260)
        now += 250
        val close = tree.focusOrder.first()
        val action = tree.focusOrder.last()
        assertTrue(action.x >= 0 && action.x + action.w <= 192 && action.y + action.h <= 260)
        assertTrue(action.y > close.y + close.h)
        tree.pointerMoved(close.x + 3f, close.y + 3f)
        tree.update(192, 260)
        now += 2000
        tree.update(192, 260)
        assertEquals(250L, t.elapsed(now))
        tree.pointerDown(action.x + 3f, action.y + 3f, Keys.MOUSE_LEFT)
        tree.pointerUp(close.x + 3f, close.y + 3f, Keys.MOUSE_LEFT)
        assertEquals(0, runs)
        assertFalse(t.dismissed)
        tree.pointerLeft()
        tree.update(192, 260)
        now += 100
        assertEquals(350L, t.elapsed(now))
        tree.setFocus(action, true)
        tree.key(Keys.ENTER, 0)
        tree.key(Keys.ENTER, 0)
        assertEquals(1, runs)
        assertTrue(t.dismissed)
    }

    @Test
    fun `display only toasts fit their own HUD without stealing input or pausing under the pointer`() {
        val toasts = KitToasts(maxVisible = 1)
        val first = toasts.push("Downloading", durationMs = 1000, action = ToastAction("Cancel") { error("HUD took the click") })
        val second = toasts.push("Ready")
        lateinit var stack: ToastStack
        var clicks = 0
        val tree = tree {
            stack {
                button("Behind") { clicks++ }
                stack = toastStack(toasts, interactive = false)
            }
        }
        tree.update(220, 180)
        assertTrue(first.isShown)
        assertFalse(second.isShown)
        val card = stack.children.single()
        assertTrue(card.children.isEmpty())
        assertEquals(1, tree.focusOrder.size)
        val x = card.x + 5f
        val y = card.y + 5f
        tree.pointerDown(x, y, Keys.MOUSE_LEFT)
        tree.pointerUp(x, y, Keys.MOUSE_LEFT)
        assertEquals(1, clicks)
        tree.update(220, 180)
        now += 1000
        tree.update(220, 180)
        assertFalse(first.isShown)
        assertTrue(second.isShown)
    }

    @Test
    fun `cards waiting for vertical room keep their full time and stay out of tab order`() {
        val toasts = KitToasts()
        val a = toasts.push("First")
        val b = toasts.push("Second")
        val tree = tree { toastStack(toasts) }
        tree.update(192, 100)
        assertTrue(a.isShown)
        assertFalse(b.isShown)
        assertTrue(tree.focusOrder.single().narration()!!.contains("First"))
        now += 2000
        tree.update(192, 200)
        assertTrue(b.isShown)
        assertEquals(0L, b.elapsed(now))
        now += 100
        tree.update(192, 100)
        assertFalse(a.isShown)
        now += 4000
        tree.update(192, 200)
        assertTrue(a.isShown)
        assertEquals(2100L, a.elapsed(now))
    }
}
