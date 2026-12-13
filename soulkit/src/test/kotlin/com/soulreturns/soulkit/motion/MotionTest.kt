package com.soulreturns.soulkit.motion

import java.lang.management.ManagementFactory
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MotionTest {
    @AfterTest
    fun restore() = Motion.resetClock()

    @Test
    fun `now reads the clock and the system clock moves forward`() {
        Motion.clock = { 4242L }
        assertEquals(4242L, Motion.now())
        Motion.resetClock()
        val a = Motion.now()
        Thread.sleep(5)
        assertTrue(Motion.now() > a)
    }

    @Test
    fun `slow motion keeps the clock continuous and runs it slower`() {
        try {
            // Bounds come from the real time that passed, so a stalled machine cannot fail them.
            val start = System.nanoTime()
            val before = Motion.now()
            Motion.timeScale = 50f
            val at = Motion.now()
            assertTrue(at >= before && at - before <= (System.nanoTime() - start) / 1_000_000 + 1, "no jump when the scale changes: $before -> $at")
            Thread.sleep(200)
            val slow = Motion.now() - at
            val real = (System.nanoTime() - start) / 1_000_000
            assertTrue(slow in 3..real / 50 + 1, "200 ms at 50x slower is about 4 ms: $slow of $real")
            Motion.timeScale = 1f
            assertTrue(Motion.now() >= at)
        } finally {
            Motion.timeScale = 1f
        }
    }

    @Test
    fun `loop is a sawtooth and ping pong goes there and back`() {
        assertEquals(0f, Motion.loop(1000, 0), 0f)
        assertEquals(0.25f, Motion.loop(1000, 250), 1e-6f)
        assertEquals(0.25f, Motion.loop(1000, 5250), 1e-6f)
        assertEquals(0.75f, Motion.loop(1000, -250), 1e-6f)
        assertEquals(0f, Motion.loop(0, 100), 0f)
        assertEquals(0f, Motion.pingPong(1000, 0), 0f)
        assertEquals(1f, Motion.pingPong(1000, 500), 1e-5f)
        assertEquals(0.5f, Motion.pingPong(1000, 250), 1e-4f)
        assertEquals(0.5f, Motion.pingPong(1000, 750), 1e-4f)
        assertEquals(0f, Motion.pingPong(1000, 1000), 1e-5f)
        Motion.clock = { 250L }
        assertEquals(0.25f, Motion.loop(1000), 1e-6f)
    }

    @Test
    fun `reduced motion snaps every animation and stops the loops`() = withReducedMotion {
        assertTrue(Motion.reduced)
        assertEquals(0f, Motion.loop(1000, 250), 0f)
        assertEquals(0f, Motion.pingPong(1000, 500), 0f)

        val tw = Tween(0f)
        tw.to(1f, 500, now = 0)
        assertEquals(1f, tw.value(0), 0f)
        assertFalse(tw.running(0))

        val sp = Spring(0f)
        sp.to(1f, 0)
        assertEquals(1f, sp.value(0), 0f)
        assertFalse(sp.running(0))

        val ct = ColorTween(0xFF000000.toInt())
        ct.to(0xFFFFFFFF.toInt(), 500, now = 0)
        assertEquals(0xFFFFFFFF.toInt(), ct.value(0))

        val cu = CountUp(1234)
        cu.start(0)
        assertEquals(1234L, cu.value(0))
        assertFalse(cu.running(0))
    }

    @Test
    fun `the setting is read on every call`() {
        assertFalse(Motion.reduced)
        withReducedMotion { assertTrue(Motion.reduced) }
        assertFalse(Motion.reduced)
        val tw = Tween(0f)
        tw.to(1f, 500, now = 0)
        assertTrue(tw.running(0))
    }

    @Test
    fun `stagger spaces items from the base delay`() {
        val st = Stagger(40, 140)
        assertEquals(140, st.delay(0))
        assertEquals(220, st.delay(2))
        assertEquals(140, st.delay(-3))
        assertEquals(0, Stagger(40).delay(0))
    }

    @Test
    fun `count up waits then counts to the target`() {
        val c = CountUp(1000)
        assertEquals(0L, c.value(0))
        assertFalse(c.running(0))
        c.start(10_000)
        assertTrue(c.running(10_000))
        assertEquals(0L, c.value(10_000))
        assertEquals(0L, c.value(10_300))
        assertEquals(Math.round(1000.0 * Easings.OUT_CUBIC.ease(0.5f)), c.value(10_000 + 300 + 350))
        var last = 0L
        for (ms in 0..1100) {
            val v = c.value(10_000L + ms)
            assertTrue(v >= last && v <= 1000, "at $ms: $v after $last")
            last = v
        }
        assertEquals(1000L, c.value(11_000))
        assertTrue(c.running(10_999))
        assertFalse(c.running(11_000))
    }

    @Test
    fun `count up of zero or a negative number stays inside its range`() {
        val z = CountUp(0)
        z.start(0)
        assertEquals(0L, z.value(500))
        val n = CountUp(-100, 100, 0, Easings.LINEAR)
        n.start(0)
        assertEquals(-50L, n.value(50))
        assertEquals(-100L, n.value(100))
    }

    /** Applies the same retargets at the same stamps; sampling more often or at odd instants must not change a single value. */
    @Test
    fun `values do not depend on how often or when they are read`() {
        val events = listOf(0L to 1f, 100L to -0.5f, 300L to 2f, 304L to 2.5f)
        val frameRates = listOf(4L, 5L, 16L, 7L)
        val rnd = Random(7)

        fun tweenAt(t: Long): Float {
            val tw = Tween(0f)
            for ((at, to) in events) if (at <= t) tw.to(to, 400, now = at)
            return tw.value(t)
        }

        fun springAt(t: Long): Float {
            val s = Spring(0f)
            for ((at, to) in events) if (at <= t) s.to(to, at)
            return s.value(t)
        }

        val schedules = frameRates.map { step -> (0L..1500L step step).toList() } +
            listOf(generateSequence(0L) { it + rnd.nextLong(1, 25) }.takeWhile { it <= 1500 }.toList())
        for (frames in schedules) {
            val tw = Tween(0f)
            val sp = Spring(0f)
            val times = (frames + events.map { it.first }).distinct().sorted()
            for (t in times) {
                for ((at, to) in events) if (at == t) {
                    tw.to(to, 400, now = at)
                    sp.to(to, at)
                }
                assertEquals(tweenAt(t), tw.value(t), 0f, "tween at $t")
                assertEquals(springAt(t), sp.value(t), 0f, "spring at $t")
            }
        }
    }

    @Test
    fun `reading and retargeting allocate nothing`() {
        val bean = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        if (!bean.isThreadAllocatedMemorySupported) return
        val tw = Tween(0f)
        val sp = Spring(0f)
        val ct = ColorTween(0xFF000000.toInt())
        val cu = CountUp(500)
        cu.start(0)
        val easing = Easings.STANDARD
        var sink = 0f

        fun work(rounds: Int) {
            for (i in 0 until rounds) {
                val t = i.toLong() * 7L
                tw.to((i and 1).toFloat(), 300, easing, 0, t)
                sp.to((i and 1).toFloat(), t)
                ct.to(if (i and 1 == 0) 0xFF000000.toInt() else 0xFF3B82F6.toInt(), 300, easing, 0, t)
                sink += tw.value(t + 20) + sp.value(t + 20) + sp.velocity(t + 20) + ct.value(t + 20) + cu.value(t) +
                    Motion.loop(900, t) + Motion.pingPong(900, t) + Easings.POP.ease((i % 100) / 100f)
            }
        }
        work(20_000)
        val id = Thread.currentThread().threadId()
        val before = bean.getThreadAllocatedBytes(id)
        work(50_000)
        val used = bean.getThreadAllocatedBytes(id) - before
        assertTrue(used < 4096, "allocated $used bytes (sink $sink)")
    }
}
