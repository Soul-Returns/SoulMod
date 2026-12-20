package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeedbackMotionTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float =
            text.fold(0f) { width, char -> width + if (char == '8') 9f else 4f }
    }

    @Test
    fun `retry keeps the known amount and unknown progress does not announce a percentage`() {
        val retrying = state(false)
        lateinit var progress: ProgressBar
        val tree = KitTree {
            scope {
                val status = if (retrying.value) "Reconnecting" else "Preparing items"
                progress = progressBar(8f / 24, status).label("Prepared items").key("work")
            }
        }.also { it.metrics = metrics }

        tree.update(400, 200)
        val amount = (progress.state as ProgressState).follow(8f / 24, now = 0L, reduced = false)
        assertEquals(8f / 24, amount, "known partial progress does not grow in from zero")
        retrying.value = true
        tree.update(400, 200)
        assertEquals(amount, (progress.state as ProgressState).follow(8f / 24, now = 10L, reduced = true))
        tree.pointerMoved(progress.x + 1f, progress.y + 1f)
        tree.updateHover(now = 10L)
        assertEquals("Prepared items, progress bar, 33%", tree.hoverNode?.narration())

        val ring = ProgressRing(null, 32, 3f, null, false).label("Reconnecting")
        assertEquals("Reconnecting, progress ring, in progress, amount unknown", ring.narration())
    }

    @Test
    fun `an amount just below a whole percent does not borrow from the next percent`() {
        assertEquals(32, ProgressMath.percentOf(Math.nextDown(0.33f)))
        assertEquals(33, ProgressMath.percentOf(0.33f))
        assertEquals(99, ProgressMath.percentOf(Math.nextDown(1f)))
    }

    @Test
    fun `reduced motion presents the exact count including a new target`() {
        val count = CountState()
        assertEquals(Long.MAX_VALUE, count.follow(Long.MAX_VALUE, fromZero = true, now = 0L, reduced = true))
        assertEquals(Long.MIN_VALUE, count.follow(Long.MIN_VALUE, fromZero = true, now = 1L, reduced = true))
        assertEquals(Long.MIN_VALUE, count.follow(Long.MIN_VALUE, fromZero = true, now = 5000L, reduced = false))
        assertFalse(count.running(1L))
    }

    @Test
    fun `elapsed timer grows before the boundary frame is drawn and reserves room for wider digits`() {
        var now = 59_000L
        lateinit var timer: TimerText
        lateinit var suffix: TextNode
        val tree = KitTree {
            row(gap = 4) {
                timer = add(TimerText(0L, true, TimeStyle.COMPACT, Tokens.Type.DETAIL, null) { now }).label("Task")
                suffix = text("Since start")
            }
        }.also { it.metrics = metrics }

        tree.update(400, 200)
        val secondsX = suffix.x
        now = 60_000L
        assertEquals("Task, elapsed time, 1:00", timer.narration())
        tree.update(400, 200)
        val minutesX = suffix.x
        assertTrue(minutesX > secondsX, "reading narration must not swallow the size change")

        now = 68_000L
        tree.update(400, 200)
        assertEquals("1:08", timer.currentText())
        assertEquals(minutesX, suffix.x)
        tree.invalidate()
        tree.update(400, 200)
        assertEquals("1:08", timer.currentText(), "rebuilding does not reset elapsed time")
    }

    @Test
    fun `timer rounding does not wrap across epoch extremes`() {
        assertEquals(18_446_744_073_709_551L, TimeFormat.elapsed(Long.MIN_VALUE, Long.MAX_VALUE))
        assertEquals(18_446_744_073_709_552L, TimeFormat.remaining(Long.MAX_VALUE, Long.MIN_VALUE))
    }

    @Test
    fun `a reduced flash stays solid until the original deadline even after rebuild`() {
        val tree = KitTree { }
        val first = FlashBox("revealed-item", 8f).also { it.retained = FlashState() }
        first.sync(tree, metrics, 0L)
        val rebuilt = FlashBox("revealed-item", 8f).also { it.retained = first.state }
        rebuilt.sync(tree, metrics, 700L)

        val end = FlashBox.FLASH_MS
        assertEquals(1f, FlashBox.strength(end - 1L, reduced = true))
        assertEquals(0f, FlashBox.strength(end, reduced = true))
        assertTrue(rebuilt.dynamic(end - 1L), "the original reveal is still visible")
        assertFalse(rebuilt.dynamic(end), "rebuilding did not extend the reveal")
    }
}
