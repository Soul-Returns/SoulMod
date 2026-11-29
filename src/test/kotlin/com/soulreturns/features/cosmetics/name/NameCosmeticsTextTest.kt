package com.soulreturns.features.cosmetics.name

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.resources.Identifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NameCosmeticsTextTest {
    private val ender = GlintParams(base = 0xB36BFF, highlight = 0xFFE9FF, periodMs = 2400, pauseMs = 600, bandWidth = 3.5)

    // ------------------------------------------------------------------ glint math

    @Test
    fun `params parse the contract's example and keep a null base`() {
        val p = GlintParams.parse(Json.parseToJsonElement(
            """{"base":"#B36BFF","highlight":"#FFE9FF","periodMs":2400,"pauseMs":600,"bandWidth":3.5}""",
        ) as JsonObject)
        assertEquals(ender, p)
        val noBase = GlintParams.parse(Json.parseToJsonElement("""{"base":null,"highlight":"#FFFFFF"}""") as JsonObject)
        assertNull(noBase.base)
        assertEquals(GlintParams.DEFAULT.periodMs, noBase.periodMs)
    }

    @Test
    fun `no letter is highlighted during the pause or at the very start and end of a sweep`() {
        val len = 10
        for (t in listOf(0L, 2400L, 2500L, 2999L, 3000L, 3000L * 7 + 2450)) {
            for (i in 0 until len) assertEquals(0.0, GlintMath.weight(i, len, t, ender), 1e-9, "t=$t i=$i")
        }
        for (i in 0 until len) assertEquals(ender.base, GlintMath.color(i, len, 2700, ender, own = 0x123456))
    }

    @Test
    fun `the band sweeps left to right and reaches every letter fully`() {
        val len = 10
        var lastPeak = -1
        val reached = DoubleArray(len)
        for (t in 0L until 2400L step 20) {
            val w = DoubleArray(len) { GlintMath.weight(it, len, t, ender) }
            for (i in 0 until len) reached[i] = maxOf(reached[i], w[i])
            val peak = w.indices.maxBy { w[it] }
            if (w[peak] > 0.99) {
                assertTrue(peak >= lastPeak, "band moved backwards at t=$t: $peak < $lastPeak")
                lastPeak = peak
            }
        }
        assertEquals(len - 1, lastPeak)
        for (i in 0 until len) assertEquals(1.0, reached[i], 1e-6, "letter $i")
        // Mid-sweep the middle letters are the highlight, the far ones the base, the edge in between.
        val mid = 1200L
        assertEquals(ender.highlight, GlintMath.color(5, len, mid, ender, own = 0))
        assertEquals(ender.base, GlintMath.color(0, len, mid, ender, own = 0))
        val edge = (0 until len).map { GlintMath.weight(it, len, mid, ender) }.filter { it > 0.01 && it < 0.99 }
        assertTrue(edge.isNotEmpty(), "smooth falloff at the band edges")
        // Periodic.
        assertEquals(GlintMath.color(3, len, 700, ender, 0), GlintMath.color(3, len, 700 + 3000 * 5, ender, 0))
    }

    @Test
    fun `a null base keeps each letter's own color outside the band`() {
        val p = ender.copy(base = null)
        assertEquals(0x55FFFF, GlintMath.color(0, 10, 1200, p, own = 0x55FFFF))
        assertEquals(0xFFAA00, GlintMath.color(9, 10, 2800, p, own = 0xFFAA00))
        assertEquals(p.highlight, GlintMath.color(5, 10, 1200, p, own = 0xFFAA00))
    }

    // ------------------------------------------------------------------ name matching

    private fun chars(c: Component) = StyledChars.of(c.visualOrderText)
    private fun text(s: StyledChars) = String(s.cps, 0, s.cps.size)

    @Test
    fun `names are found word-bounded in a styled chat line, never inside other words`() {
        val line = Component.literal("[MVP+] ").withStyle(ChatFormatting.AQUA)
            .append(Component.literal("Soul").withStyle(ChatFormatting.GOLD))
            .append(Component.literal(": SoulTester Soul_x souls xSoul Soul! (Soul) Bob"))
        val c = chars(line)
        assertEquals("[MVP+] Soul: SoulTester Soul_x souls xSoul Soul! (Soul) Bob", text(c))
        val known = setOf("Soul", "Bob")
        val found = NameMatcher.tokens(c.cps) { it.takeIf { n -> n in known } }
        assertEquals(listOf(7, 43, 50, 56), found.map { it.start })
        assertTrue(found.all { text(c).substring(it.start, it.start + it.length) == it.value })
        assertEquals(TextColorOf(ChatFormatting.GOLD), c.styles[7].color?.value)
    }

    @Test
    fun `legacy section codes are resolved before matching`() {
        val c = chars(Component.literal("§7[§b280§7] §6Soul§f: hi Soul"))
        assertEquals("[280] Soul: hi Soul", text(c))
        assertEquals(6, NameMatcher.find(c.cps, "Soul"))
        assertEquals(TextColorOf(ChatFormatting.GOLD), c.styles[6].color?.value)
        assertEquals(-1, NameMatcher.find(c.cps, "Sou"))
        assertEquals(-1, NameMatcher.find(chars(Component.literal("SoulTester")).cps, "Soul"))
    }

    @Test
    fun `tokens longer than a Minecraft name are skipped`() {
        val c = chars(Component.literal("Abcdefghijklmnopq Abc"))
        assertEquals(listOf(18), NameMatcher.tokens(c.cps) { it }.map { it.start })
    }

    // ------------------------------------------------------------------ decoration

    @Test
    fun `a badge is one character in front of the name and the rest of the line is unchanged`() {
        val line = Component.literal("[VIP] ").withStyle(ChatFormatting.GREEN)
            .append(Component.literal("Soul").withStyle(Style.EMPTY.withBold(true).withColor(ChatFormatting.GOLD)))
            .append(Component.literal(": hi"))
        val src = chars(line)
        val badge = BadgeFont("ab".repeat(32), Identifier.fromNamespaceAndPath("soul", "cosmetics/badge/test"))
        val out = DecoratedText.build(src, listOf(NameSpan(6, 4, ender, badge)))
        assertEquals("[VIP] \u00A0Soul: hi", String(out.cps, 0, out.cps.size))
        assertEquals(badge, out.styles[6].font)
        assertEquals(null, out.styles[6].color)

        val drawn = ArrayList<Pair<Style, Int>>()
        out.accept { _, style, cp -> drawn += style to cp; true }
        assertEquals(out.cps.toList(), drawn.map { it.second })
        for (i in 7..10) {
            assertTrue(drawn[i].first.isBold, "bold kept on glint letter $i")
            assertEquals(src.styles[i - 1].withColor(drawn[i].first.color), drawn[i].first, "only the color changes")
        }
        for (i in (0..5) + (11 until drawn.size)) assertEquals(out.styles[i], drawn[i].first, "untouched at $i")

        val name = DecoratedName(out)
        assertEquals("[VIP] \u00A0Soul: hi", name.string)
    }

    // ------------------------------------------------------------------ badge baking

    /** A [size]x[size] checkerboard of [cell]-px squares in two opaque colors. */
    private fun checker(size: Int, cell: Int, a: Int, b: Int) =
        IntArray(size * size) { if (((it % size) / cell + (it / size) / cell) % 2 == 0) a else b }

    @Test
    fun `a 2x downscale averages every 2x2 block and drops nothing`() {
        val red = 0xFFFF0000.toInt(); val blue = 0xFF0000FF.toInt()
        // 1-px checkerboard: nearest sampling would keep only one color, the area average gives the mix everywhere.
        val out = BadgeBake.resample(checker(32, 1, red, blue), 32, 32, 16, 16)
        assertTrue(out.all { it == 0xFF800080.toInt() }, "every pixel the even mix")
        // 2-px cells land exactly on target pixels: the image is kept.
        assertEquals(checker(16, 1, red, blue).toList(), BadgeBake.resample(checker(32, 2, red, blue), 32, 32, 16, 16).toList())
    }

    @Test
    fun `integer upscales are exact nearest neighbor and sizes up to 64 bake at every GUI scale`() {
        val red = 0xFFFF0000.toInt(); val clear = 0
        val src = checker(16, 1, red, clear)
        assertEquals(checker(32, 2, red, clear).toList(), BadgeBake.resample(src, 16, 16, 32, 32).toList())
        assertEquals(src.toList(), BadgeBake.resample(src, 16, 16, 16, 16).toList())
        for (source in listOf(8, 16, 32, 64)) for (scale in 1..4) {
            val out = BadgeBake.resample(checker(source, 4, red, red), source, source, 8 * scale, 8 * scale)
            assertEquals(64 * scale * scale, out.size)
            assertTrue(out.all { it == red }, "uniform stays uniform at $source px / scale $scale")
        }
    }

    @Test
    fun `transparent pixels do not darken their neighbors`() {
        val src = intArrayOf(0xFFFFFFFF.toInt(), 0x00000000, 0x00000000, 0xFFFFFFFF.toInt())
        val out = BadgeBake.resample(src, 2, 2, 1, 1)
        assertEquals(0xFFFFFF, out[0] and 0xFFFFFF, "color is white, not gray")
        assertEquals(128, out[0] ushr 24)
    }

    private fun TextColorOf(f: ChatFormatting): Int = net.minecraft.network.chat.TextColor.fromLegacyFormat(f)!!.value
}
