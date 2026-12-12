package com.soulreturns.soulkit.text

import com.soulreturns.soulkit.color.Chroma
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FontDescription
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import java.util.Optional
import kotlin.math.roundToInt

/**
 * Draws a styled Minecraft [Component] (colors, bold, underline, strikethrough, legacy `§` codes
 * inside the text) with Soul's MSDF fonts, laid out like vanilla text: same top-left origin,
 * baseline and nominal size as [SoulText].
 *
 * **Codepoints no MSDF family has are drawn with the Minecraft font**, in place and on the same
 * baseline: Hypixel's stat icons (`❤ ❈ ✎ ⸕ ☠ …`) and resource-pack glyphs would otherwise draw
 * nothing at all. With the Minecraft font chosen the whole component goes through vanilla.
 *
 * Build [Span]s once per changed component ([spans]), then measure and draw them per frame.
 */
public object SoulRichText {
    private const val LEGACY_COLORS = "0123456789abcdef"

    /** Vanilla's RGB for the sixteen legacy color codes, in [LEGACY_COLORS] order. */
    private val LEGACY_RGB =
        intArrayOf(
            0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
            0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF,
        )

    /**
     * A run of text with one style. [color] is RGB, or null for the caller's default color. [style] is the source
     * style (click, hover, insertion, font); a run in a font other than the default draws through vanilla.
     */
    public class Span(
        /** The run's text. */
        public val text: String,
        /** RGB, or null for the caller's default color. */
        public val color: Int?,
        /** Drawn in the semibold weight. */
        public val bold: Boolean,
        /** Underlined. */
        public val underline: Boolean,
        /** Struck through. */
        public val strikethrough: Boolean,
        /** The source style. */
        public val style: Style = Style.EMPTY,
    )

    /** Flatten [component] into styled runs, applying legacy `§` codes found inside its text. */
    public fun spans(component: Component): List<Span> {
        val out = ArrayList<Span>()
        component.visit(
            FormattedText.StyledContentConsumer<Unit> { style, text ->
                legacy(style, text, out)
                Optional.empty()
            },
            Style.EMPTY,
        )
        return out
    }

    /** Flatten an already laid-out line (vanilla's wrapped chat lines, an edit box's formatted text) into runs of one style. */
    public fun spans(line: FormattedCharSequence): List<Span> {
        val out = ArrayList<Span>()
        val run = StringBuilder()
        var current: Style? = null
        line.accept { _, style, cp ->
            if (style !== current && style != current) {
                current?.let { if (run.isNotEmpty()) out += span(run.toString(), it) }
                run.setLength(0)
                current = style
            }
            run.appendCodePoint(cp)
            true
        }
        current?.let { if (run.isNotEmpty()) out += span(run.toString(), it) }
        return out
    }

    private fun span(text: String, style: Style) =
        Span(text, style.color?.value, style.isBold, style.isUnderlined, style.isStrikethrough, style)

    private fun legacy(base: Style, text: String, out: MutableList<Span>) {
        var color: Int? = base.color?.value
        var bold = base.isBold
        var underline = base.isUnderlined
        var strike = base.isStrikethrough
        val run = StringBuilder()
        fun flush() {
            if (run.isNotEmpty()) out += Span(run.toString(), color, bold, underline, strike, base)
            run.setLength(0)
        }
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '§' && i + 1 < text.length) {
                flush()
                val code = text[i + 1].lowercaseChar()
                val legacyColor = LEGACY_COLORS.indexOf(code)
                if (code == 'r') {
                    color = base.color?.value
                    bold = base.isBold
                    underline = base.isUnderlined
                    strike = base.isStrikethrough
                } else if (legacyColor >= 0) {
                    // Like vanilla, a color code also clears the formats before it.
                    color = LEGACY_RGB[legacyColor]
                    bold = false
                    underline = false
                    strike = false
                } else if (code == 'l') {
                    bold = true
                } else if (code == 'n') {
                    underline = true
                } else if (code == 'm') {
                    strike = true
                }
                // Anything else (obfuscated, italic, Hypixel's placeholder codes) is skipped, like vanilla.
                i += 2
                continue
            }
            run.append(c)
            i++
        }
        flush()
    }

    private fun mcScale(size: Float) = size / 8f

    private fun useMinecraft(fontChoice: Int) = fontChoice == MsdfFonts.MINECRAFT

    /** Advance width of [spans] at nominal [size] with family [fontChoice]. */
    public fun width(spans: List<Span>, size: Float, fontChoice: Int, boldFont: Boolean = false): Int {
        val pen = RunPen(size)
        forEachRun(spans, fontChoice) { span, text, msdf ->
            pen.place(text, runWidth(span, text, msdf, size, fontChoice, boldFont), if (msdf) msdfFont(span, fontChoice, boldFont) else null)
        }
        return pen.pen.roundToInt()
    }

    /**
     * Draw [spans] with the text's top-left at ([x], [y]). Span colors fall back to [defaultColor]
     * (ARGB); [alpha] (0..255) fades everything, like vanilla's action bar fade. [scissor] clips the MSDF
     * runs (they ignore the GL scissor); the vanilla runs follow `g.enableScissor`.
     */
    public fun draw(
        g: GuiGraphicsExtractor,
        spans: List<Span>,
        x: Int,
        y: Int,
        size: Float,
        defaultColor: Int,
        alpha: Int,
        fontChoice: Int,
        shadow: Boolean,
        boldFont: Boolean = false,
        scissor: ScreenRectangle? = null,
    ) {
        val mc = Minecraft.getInstance()
        // One snapped origin for the whole line, every run at its exact fractional offset ([RunPen]):
        // the same glyph positions as the characters drawn in one color.
        val origin = SoulText.snapX(g, x.toFloat())
        val pen = RunPen(size)
        forEachRun(spans, fontChoice) { span, text, msdf ->
            val rgb = span.color ?: (defaultColor and 0xFFFFFF)
            val a = ((defaultColor ushr 24 and 0xFF) * alpha / 255).coerceIn(0, 255)
            val color = (a shl 24) or (rgb and 0xFFFFFF)
            val w = runWidth(span, text, msdf, size, fontChoice, boldFont)
            val font = if (msdf) msdfFont(span, fontChoice, boldFont) else null
            val rx = origin + pen.place(text, w, font)
            if (font != null) {
                SoulText.drawRun(g, text, rx, y, size, color, font, shadow = shadow, scissor = scissor)
            } else {
                val scale = mcScale(size)
                g.pose().pushMatrix()
                g.pose().translate(SoulText.snapX(g, rx), y.toFloat())
                g.pose().scale(scale, scale)
                if (customFont(span)) {
                    g.text(mc.font, styled(span, text, boldFont), 0, 0, color, shadow)
                } else {
                    SoulText.mcText(g, mc.font, text, span.bold || boldFont, 0, 0, color, shadow)
                }
                g.pose().popMatrix()
            }
            val thickness = mcScale(size).roundToInt().coerceAtLeast(1)
            val x0 = rx.roundToInt()
            val x1 = (rx + w).roundToInt()
            if (span.underline) Chroma.fill(g, x0, y + (size * 9f / 8f).roundToInt() - thickness, x1, y + (size * 9f / 8f).roundToInt(), color)
            if (span.strikethrough) Chroma.fill(g, x0, y + (size * 4f / 8f).roundToInt(), x1, y + (size * 4f / 8f).roundToInt() + thickness, color)
        }
    }

    /** The span under [dx] px right of the line's origin, laid out as [draw] does; null before or past the text. */
    public fun spanAt(spans: List<Span>, dx: Float, size: Float, fontChoice: Int, boldFont: Boolean = false): Span? {
        if (dx < 0f) return null
        val pen = RunPen(size)
        var hit: Span? = null
        forEachRun(spans, fontChoice) { span, text, msdf ->
            if (hit == null) {
                val w = runWidth(span, text, msdf, size, fontChoice, boldFont)
                val start = pen.place(text, w, if (msdf) msdfFont(span, fontChoice, boldFont) else null)
                if (dx >= start && dx < start + w) hit = span
            }
        }
        return hit
    }

    private fun customFont(span: Span): Boolean = span.style.font != FontDescription.DEFAULT

    private fun msdfFont(span: Span, fontChoice: Int, boldFont: Boolean): MsdfFont =
        if (span.bold || boldFont) MsdfFonts.semiboldFor(fontChoice) else MsdfFonts.regularFor(fontChoice)

    private fun styled(span: Span, text: String, boldFont: Boolean): Component =
        Component.literal(text).withStyle(Style.EMPTY.withBold(span.bold || boldFont).withFont(span.style.font))

    private fun runWidth(span: Span, text: String, msdf: Boolean, size: Float, fontChoice: Int, boldFont: Boolean): Float =
        if (msdf) {
            msdfFont(span, fontChoice, boldFont).widthF(text, size)
        } else {
            Minecraft.getInstance().font.width(styled(span, text, boldFont)) * mcScale(size)
        }

    /**
     * Split each span into runs the MSDF family can draw (`msdf = true`) and runs it cannot, which go
     * through the Minecraft font. Under the Minecraft font choice every run is vanilla.
     */
    private inline fun forEachRun(spans: List<Span>, fontChoice: Int, action: (Span, String, Boolean) -> Unit) {
        val vanillaOnly = useMinecraft(fontChoice)
        val regular = MsdfFonts.regularFor(fontChoice)
        for (span in spans) {
            if (vanillaOnly || !regular.loaded || customFont(span)) {
                action(span, span.text, false)
                continue
            }
            val text = span.text
            var start = 0
            var startCovered = true
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                val covered = regular.covers(cp)
                if (i == 0) {
                    startCovered = covered
                } else if (covered != startCovered) {
                    action(span, text.substring(start, i), startCovered)
                    start = i
                    startCovered = covered
                }
                i += Character.charCount(cp)
            }
            if (start < text.length) action(span, text.substring(start), startCovered)
        }
    }
}
