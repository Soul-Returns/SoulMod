package com.soulreturns.features.cosmetics.name

import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentContents
import net.minecraft.network.chat.Style
import net.minecraft.network.chat.contents.PlainTextContents
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.FormattedCharSink
import net.minecraft.util.Util

/** A text flattened to one style and codepoint per character, in visual order (legacy `§` codes already resolved). */
class StyledChars(val styles: Array<Style>, val cps: IntArray) {
    companion object {
        fun of(seq: FormattedCharSequence): StyledChars {
            val styles = ArrayList<Style>(32)
            var cps = IntArray(32)
            seq.accept { _, style, cp ->
                if (styles.size == cps.size) cps = cps.copyOf(cps.size * 2)
                cps[styles.size] = cp
                styles.add(style)
                true
            }
            return StyledChars(styles.toTypedArray(), cps.copyOf(styles.size))
        }
    }
}

/** One name inside a text: codepoint range of the flattened source and the cosmetics drawn on it. */
class NameSpan(val start: Int, val length: Int, val glint: GlintParams?, val badge: BadgeFont?)

/**
 * A text with name cosmetics applied: each badge is one extra character in front of its name (drawn by
 * [BadgeGlyphs], so width, shadow, background and see-through passes are the font's own), and glint letters
 * get their color computed on every [accept], i.e. at draw time: the animation runs every frame while the
 * layout (characters, advances) never changes. Only the color is replaced, so bold, italic and obfuscation stay.
 */
class DecoratedText private constructor(
    val styles: Array<Style>,
    val cps: IntArray,
    private val glintStart: IntArray,
    private val glintLength: IntArray,
    private val glints: Array<GlintParams>,
) : FormattedCharSequence {

    override fun accept(sink: FormattedCharSink): Boolean {
        val now = Util.getMillis()
        var g = 0
        for (i in cps.indices) {
            var style = styles[i]
            while (g < glintStart.size && i >= glintStart[g] + glintLength[g]) g++
            if (g < glintStart.size && i >= glintStart[g]) {
                val own = style.color?.value ?: 0xFFFFFF
                style = style.withColor(GlintMath.color(i - glintStart[g], glintLength[g], now, glints[g], own))
            }
            if (!sink.accept(i, style, cps[i])) return false
        }
        return true
    }

    companion object {
        /**
         * The badge's character: a no-break space, so code reading the text as a string sees a space, and
         * vanilla's line wrap (which breaks only at U+0020) keeps the badge on its name's line.
         */
        const val BADGE_CHAR = 0x00A0

        /** [spans] sorted by start and not overlapping, in [src]'s indices. */
        fun build(src: StyledChars, spans: List<NameSpan>): DecoratedText {
            val badges = spans.count { it.badge != null }
            val n = src.cps.size + badges
            val styles = arrayOfNulls<Style>(n)
            val cps = IntArray(n)
            val glinted = spans.filter { it.glint != null }
            val gStart = IntArray(glinted.size)
            val gLength = IntArray(glinted.size)
            val gParams = Array(glinted.size) { glinted[it].glint!! }
            var out = 0
            var g = 0
            var s = 0
            for (i in src.cps.indices) {
                while (s < spans.size && spans[s].start < i) s++
                val span = spans.getOrNull(s)?.takeIf { it.start == i }
                if (span != null) {
                    if (span.badge != null) {
                        styles[out] = badgeStyle(span.badge, src.styles[i])
                        cps[out] = BADGE_CHAR
                        out++
                    }
                    if (span.glint != null) {
                        gStart[g] = out
                        gLength[g] = span.length
                        g++
                    }
                }
                styles[out] = src.styles[i]
                cps[out] = src.cps[i]
                out++
            }
            @Suppress("UNCHECKED_CAST")
            return DecoratedText(styles as Array<Style>, cps, gStart, gLength, gParams)
        }

        /** The badge keeps the name's click/hover/insertion (so it acts like the name in chat) and nothing else. */
        private fun badgeStyle(badge: BadgeFont, name: Style): Style = Style.EMPTY
            .withFont(badge)
            .withClickEvent(name.clickEvent)
            .withHoverEvent(name.hoverEvent)
            .withInsertion(name.insertion)
    }
}

/**
 * A [Component] around a [DecoratedText], for surfaces that take a component and measure it through
 * `visit` (nametag centering, tab list column width): `visit` walks static runs (the badge included, glint
 * colors left out, which never change a width), `getVisualOrderText` is the animated text.
 */
class DecoratedName(private val text: DecoratedText) : Component {
    private val runs: List<Component> by lazy(LazyThreadSafetyMode.NONE) {
        val out = ArrayList<Component>()
        var i = 0
        val cps = text.cps
        while (i < cps.size) {
            val style = text.styles[i]
            var j = i
            while (j < cps.size && text.styles[j] == style) j++
            out += Component.literal(String(cps, i, j - i)).setStyle(style)
            i = j
        }
        out
    }

    override fun getStyle(): Style = Style.EMPTY
    override fun getContents(): ComponentContents = PlainTextContents.EMPTY
    override fun getSiblings(): List<Component> = runs
    override fun getVisualOrderText(): FormattedCharSequence = text
    override fun toString(): String = "DecoratedName[$string]"
}
