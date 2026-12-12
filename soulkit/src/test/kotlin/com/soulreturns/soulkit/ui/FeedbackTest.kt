package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.TypeStyle
import kotlin.test.Test
import kotlin.test.assertEquals

/** Time formatting, `§` parsing, face-stack overflow, progress clamping and number formats. Text is 6 px per character. */
class FeedbackTest {
    private val metrics = object : LayoutContext {
        override fun textWidth(text: String, style: TypeStyle): Float = text.length * 6f
    }

    // ---------------------------------------------------------------- time

    @Test
    fun `durations read like the dashboard countdown`() {
        assertEquals("1:05:09", TimeFormat.format(3909))
        assertEquals("5:09", TimeFormat.format(309))
        assertEquals("9s", TimeFormat.format(9))
        assertEquals("0s", TimeFormat.format(0))
        assertEquals("0s", TimeFormat.format(-5), "a negative duration reads as zero")
        assertEquals("26:00:00", TimeFormat.format(26 * 3600), "hours keep counting past a day")
        assertEquals("1:00", TimeFormat.format(60))
    }

    @Test
    fun `the clock style keeps minutes below a minute and words spell units`() {
        assertEquals("0:09", TimeFormat.format(9, TimeStyle.CLOCK))
        assertEquals("1:05:09", TimeFormat.format(3909, TimeStyle.CLOCK))
        assertEquals("1h 5m", TimeFormat.format(3909, TimeStyle.WORDS))
        assertEquals("5m 9s", TimeFormat.format(309, TimeStyle.WORDS))
        assertEquals("9s", TimeFormat.format(9, TimeStyle.WORDS))
        assertEquals("2d 4h", TimeFormat.format(2 * 86400 + 4 * 3600 + 59, TimeStyle.WORDS))
    }

    @Test
    fun `a countdown rounds up and stops at zero, a count-up rounds down`() {
        assertEquals(10, TimeFormat.remaining(10_000, 0))
        assertEquals(1, TimeFormat.remaining(10_000, 9_001), "the last partial second still shows 1s")
        assertEquals(0, TimeFormat.remaining(10_000, 10_000))
        assertEquals(0, TimeFormat.remaining(10_000, 99_000))
        assertEquals(0, TimeFormat.elapsed(10_000, 10_999))
        assertEquals(65, TimeFormat.elapsed(0, 65_400))
        assertEquals(0, TimeFormat.elapsed(10_000, 0), "a start in the future has not begun")
    }

    @Test
    fun `a timer text changes only when its second does`() {
        var now = 0L
        val timer = TimerText(3_909_000L, false, TimeStyle.COMPACT, com.soulreturns.soulkit.theme.Tokens.Type.DETAIL, null) { now }
        val first = timer.currentText()
        assertEquals("1:05:09", first)
        now = 400
        assertEquals(true, first === timer.currentText(), "the same second reuses the same string")
        now = 1_000
        assertEquals("1:05:08", timer.currentText())
    }

    // ---------------------------------------------------------------- § codes

    @Test
    fun `color codes start runs and clear the formats before them`() {
        val runs = McFormat.parse("§6§lLEGENDARY §r§7Hyperion")
        assertEquals(
            listOf(
                McRun("LEGENDARY ", McStyle(color = 0xFFAA00, bold = true)),
                McRun("Hyperion", McStyle(color = 0xAAAAAA)),
            ),
            runs,
        )
        val cleared = McFormat.parse("§l§obold §cred")
        assertEquals(McStyle(bold = true, italic = true), cleared[0].style)
        assertEquals(McStyle(color = 0xFF5555), cleared[1].style, "a color code drops bold and italic")
    }

    @Test
    fun `formats add up, reset returns to the base, unknown codes vanish`() {
        val base = McStyle(color = 0x123456)
        val runs = McFormat.parse("a§nb§mc§kd§re§zf§", base)
        assertEquals(
            listOf(
                McRun("a", base),
                McRun("b", base.copy(underline = true)),
                McRun("c", base.copy(underline = true, strikethrough = true)),
                McRun("d", base.copy(underline = true, strikethrough = true, obfuscated = true)),
                McRun("e", base),
                McRun("f", base),
            ),
            runs,
        )
        assertEquals("abcdef", McFormat.plain(runs))
        assertEquals("Hello world", McFormat.strip("§aHello §lworld§"))
    }

    @Test
    fun `hex colors read in the six-digit form and fall back to skipping when broken`() {
        assertEquals(listOf(McRun("Hex", McStyle(color = 0xFF77AA))), McFormat.parse("§x§f§f§7§7§a§aHex"))
        // Too short to be a hex color: §x is skipped as an unknown code and the rest reads as codes.
        val broken = McFormat.parse("§x§fA")
        assertEquals(listOf(McRun("A", McStyle(color = 0xFFFFFF))), broken)
    }

    @Test
    fun `obfuscated text scrambles the same way every time and keeps spaces`() {
        val a = McFormat.scramble("Secret code")
        assertEquals(a, McFormat.scramble("Secret code"))
        assertEquals("Secret code".length, a.length)
        assertEquals(' ', a[6])
    }

    @Test
    fun `minecraft text wraps at spaces and breaks at newlines`() {
        lateinit var node: MinecraftTextNode
        val t = KitTree { column(align = Align.START) { node = mcText("§aaa bb §lcc\n§rdd", wrap = true).fixedWidth(36) } }.also { it.metrics = metrics }
        t.update(400, 400)
        // "aa bb" is 30 px, "cc" does not fit after it, "dd" starts a new line by the newline.
        assertEquals(lineHeightOf(com.soulreturns.soulkit.theme.Tokens.Type.BODY) * 3, node.h)
        assertEquals("aa bb cc\ndd", node.label)
    }

    // ---------------------------------------------------------------- faces

    @Test
    fun `a face stack shows everyone that fits and gives one place to +N otherwise`() {
        assertEquals(3, FaceStack.shown(3, 4))
        assertEquals(0, FaceStack.extra(3, 4))
        assertEquals(4, FaceStack.shown(4, 4), "exactly full: no bubble")
        assertEquals(0, FaceStack.extra(4, 4))
        assertEquals(3, FaceStack.shown(5, 4))
        assertEquals(2, FaceStack.extra(5, 4), "the mock's three faces and +2")
        assertEquals(0, FaceStack.shown(9, 1), "one place holds the bubble alone")
        assertEquals(9, FaceStack.extra(9, 1))
        assertEquals(0, FaceStack.shown(0, 4))
        assertEquals(0, FaceStack.extra(-2, 4))
    }

    // ---------------------------------------------------------------- progress and numbers

    @Test
    fun `progress clamps and never reads 100 before it is done`() {
        assertEquals(0f, ProgressMath.clamp(-0.5f))
        assertEquals(1f, ProgressMath.clamp(3f))
        assertEquals(0f, ProgressMath.clamp(Float.NaN))
        assertEquals(0.4f, ProgressMath.clamp(0.4f))
        assertEquals(0f, ProgressMath.fraction(5.0, 0.0))
        assertEquals(0.5f, ProgressMath.fraction(25.0, 50.0))
        assertEquals(1f, ProgressMath.fraction(80.0, 50.0))
        assertEquals("40%", ProgressMath.percent(0.4f))
        assertEquals("99%", ProgressMath.percent(0.999f))
        assertEquals("100%", ProgressMath.percent(1f))
        assertEquals("0%", ProgressMath.percent(-1f))
        assertEquals("29%", ProgressMath.percent(0.29f), "no float error turns 29 into 28")
    }

    @Test
    fun `compact numbers round into the next unit`() {
        assertEquals("999", KitNumbers.compact(999))
        assertEquals("742.3k", KitNumbers.compact(742_300))
        assertEquals("1.2M", KitNumbers.compact(1_234_567))
        assertEquals("1M", KitNumbers.compact(999_960))
        assertEquals("3.4B", KitNumbers.compact(3_400_000_000))
        assertEquals("-1.5k", KitNumbers.compact(-1_500))
        assertEquals("1,234,567", KitNumbers.grouped(1_234_567))
    }

    @Test
    fun `a key hint joins its caps and reads as one combination`() {
        lateinit var hint: Flex
        val t = KitTree { row { hint = keyHint("Ctrl", "K") } }.also { it.metrics = metrics }
        t.update(400, 100)
        assertEquals(3, hint.children.size, "Ctrl, +, K")
        assertEquals("Ctrl+K", hint.label)
    }
}
