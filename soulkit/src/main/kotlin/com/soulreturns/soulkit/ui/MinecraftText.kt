package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import org.joml.Matrix3x2f
import java.util.Optional
import kotlin.math.ceil

/** [component] flattened into [McRun]s: each part's style, then the legacy `§` codes inside its text ([McFormat]). */
public fun mcRuns(component: Component): List<McRun> {
    val out = ArrayList<McRun>()
    component.visit(
        FormattedText.StyledContentConsumer<Unit> { style, text ->
            McFormat.parseInto(text, mcStyleOf(style), out)
            Optional.empty()
        },
        Style.EMPTY,
    )
    return out
}

private fun mcStyleOf(s: Style): McStyle =
    McStyle(s.color?.value, s.isBold, s.isItalic, s.isUnderlined, s.isStrikethrough, s.isObfuscated)

/**
 * Minecraft-formatted text in SoulKit's font: [runs] (from `§` codes or a [Component]) with their colors, bold as the
 * semibold weight, italic slanted, underline and strikethrough as hairlines, obfuscated as a still scramble, wrapping
 * at spaces like [RichTextNode] (newlines break) or one line when not [wrap]. [shadow] adds Minecraft's drop shadow.
 */
public class MinecraftTextNode(
    /** The runs. */
    public val runs: List<McRun>,
    /** The type style (bold runs take its semibold weight). */
    public val style: TypeStyle,
    /** The color of runs without one, or null for the style's level color. */
    public val color: Int?,
    /** Whether it wraps. */
    public val wrap: Boolean,
    /** Whether Minecraft's drop shadow is drawn under it. */
    public val shadow: Boolean,
) : Node() {
    private val bold = TypeStyle(style.px, 600, style.tracking, style.uppercase, style.lineHeight)
    private val lineH = lineHeightOf(style)

    private class Piece(val run: Int, val text: String, val space: Boolean, val newline: Boolean) {
        var width = 0f
        var x = 0f
        var line = 0
    }

    private val pieces = ArrayList<Piece>()
    private var lineCount = 1

    init {
        label = McFormat.plain(runs)
        var pending = false
        var breakNext = false
        for ((i, r) in runs.withIndex()) {
            val text = if (r.style.obfuscated) McFormat.scramble(r.text) else r.text
            val lines = text.split('\n')
            for ((li, line) in lines.withIndex()) {
                if (li > 0) {
                    breakNext = true
                    pending = false
                }
                var first = true
                for (w in line.split(' ')) {
                    if (!first) pending = true
                    if (w.isNotEmpty()) {
                        pieces.add(Piece(i, w, pending && pieces.isNotEmpty() && !breakNext, breakNext && pieces.isNotEmpty()))
                        pending = false
                        breakNext = false
                    }
                    first = false
                }
            }
        }
    }

    private fun styleOf(run: Int): TypeStyle = if (runs[run].style.bold) bold else style

    private fun flow(maxW: Int, ctx: LayoutContext): Int {
        val space = ctx.textWidth(" ", style)
        var x = 0f
        var line = 0
        var widest = 0f
        for (p in pieces) {
            p.width = ctx.textWidth(p.text, styleOf(p.run))
            val gap = if (p.space && x > 0f) space else 0f
            if (p.newline || (wrap && x > 0f && x + gap + p.width > maxW + 0.5f)) {
                line++
                x = 0f
            } else {
                x += gap
            }
            p.x = x
            p.line = line
            x += p.width
            widest = maxOf(widest, x)
        }
        lineCount = line + 1
        return ceil(widest).toInt() + if (shadow) 1 else 0
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(flow(maxW, ctx), lineH * lineCount)

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int {
        if (!wrap) return natural
        var m = 0f
        for (p in pieces) m = maxOf(m, p.width)
        return ceil(m).toInt()
    }

    override fun layoutContent(ctx: LayoutContext) {
        flow(contentW, ctx)
    }

    override fun drawSelf(d: KitDraw) {
        val base = color ?: d.theme.textColorOf(style)
        if (shadow) drawPass(d, base, 1f)
        drawPass(d, base, 0f)
    }

    private fun drawPass(d: KitDraw, base: Int, offset: Float) {
        for (i in pieces.indices) {
            val p = pieces[i]
            val st = runs[p.run].style
            val rgb = st.color
            var c = if (rgb != null) (0xFF shl 24) or rgb else base
            if (offset != 0f) c = shadowOf(c)
            val px = contentX + p.x + offset
            val top = contentY + p.line * lineH + offset
            val ts = styleOf(p.run)
            if (st.italic) {
                val pose = d.g.pose()
                val baseline = top + lineH / 2f + style.px * 0.36f
                pose.pushMatrix()
                pose.translate(0f, baseline)
                pose.mul(SHEAR)
                pose.translate(0f, -baseline)
                d.text(p.text, px, top, ts, c)
                pose.popMatrix()
            } else {
                d.text(p.text, px, top, ts, c)
            }
            if (st.underline || st.strikethrough) {
                // A line continues over the space before a piece of the same run on the same line.
                val prev = if (i > 0) pieces[i - 1] else null
                val joined = prev != null && prev.run == p.run && prev.line == p.line && p.space
                val x0 = (if (joined) contentX + prev!!.x + prev.width + offset else px).toInt()
                val x1 = Math.round(px + p.width)
                if (st.underline) {
                    val y = Math.round(top + lineH / 2f + style.px * 0.5f)
                    d.panel(x0, y, x1, y + 1, 0f, c)
                }
                if (st.strikethrough) {
                    val y = Math.round(top + lineH / 2f)
                    d.panel(x0, y, x1, y + 1, 0f, c)
                }
            }
        }
    }

    private companion object {
        /** Minecraft's italic slant: x moves a fifth of the height above the baseline. */
        val SHEAR = Matrix3x2f(1f, 0f, -0.2f, 1f, 0f, 0f)

        /** Minecraft's shadow: the color at a quarter of its brightness. */
        fun shadowOf(argb: Int): Int {
            val r = (argb shr 16 and 0xFF) / 4
            val g = (argb shr 8 and 0xFF) / 4
            val b = (argb and 0xFF) / 4
            return (argb and -0x1000000) or (r shl 16) or (g shl 8) or b
        }
    }
}

/** `§`-coded [text] in SoulKit's font (colors, bold, italic, underline, strikethrough, still obfuscation, reset). */
public fun KitBuilder.mcText(
    text: String,
    style: TypeStyle = Tokens.Type.BODY,
    color: Int? = null,
    wrap: Boolean = true,
    shadow: Boolean = false,
): MinecraftTextNode = add(MinecraftTextNode(McFormat.parse(text), style, color, wrap, shadow))

/** A Minecraft [Component] (its styles and any `§` codes in its text) in SoulKit's font; see [mcText]. */
public fun KitBuilder.mcText(
    component: Component,
    style: TypeStyle = Tokens.Type.BODY,
    color: Int? = null,
    wrap: Boolean = true,
    shadow: Boolean = false,
): MinecraftTextNode = add(MinecraftTextNode(mcRuns(component), style, color, wrap, shadow))
