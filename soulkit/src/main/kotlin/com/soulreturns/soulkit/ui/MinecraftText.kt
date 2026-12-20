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
 * semibold weight, italic slanted, underline and strikethrough as hairlines, and obfuscated as a still scramble.
 * Spaces and newlines are preserved. [wrap] adds breaks between words (or inside a word wider than the line).
 * [shadow] adds Minecraft's drop shadow.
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

    private enum class Kind { WORD, SPACE, BREAK }

    private class Piece(val run: Int, val text: String, val kind: Kind) {
        var width = 0f
    }

    private class Fragment(val piece: Piece, val text: String, val width: Float, val x: Float, val line: Int)

    private val pieces = ArrayList<Piece>()
    private val fragments = ArrayList<Fragment>()
    private var measuredAt = -1
    private var measuredWith: LayoutContext? = null

    init {
        label = McFormat.plain(runs)
        for ((i, r) in runs.withIndex()) {
            val text = if (r.style.obfuscated) McFormat.scramble(r.text) else r.text
            var start = 0
            while (start < text.length) {
                val kind = kindOf(text[start])
                var end = start + 1
                if (kind != Kind.BREAK) while (end < text.length && kindOf(text[end]) == kind) end++
                pieces.add(Piece(i, text.substring(start, end), kind))
                start = end
            }
        }
    }

    private fun kindOf(c: Char): Kind = when (c) {
        '\n' -> Kind.BREAK
        ' ' -> Kind.SPACE
        else -> Kind.WORD
    }

    private fun styleOf(run: Int): TypeStyle = if (runs[run].style.bold) bold else style

    private fun flow(maxW: Int, ctx: LayoutContext): Long {
        fragments.clear()
        val shadowInset = if (shadow) 1 else 0
        val available = (maxW - shadowInset).coerceAtLeast(0)
        val limit = available + 0.5f
        var x = 0f
        var line = 0
        var widest = 0f

        fun nextLine() {
            line++
            x = 0f
        }

        fun emit(p: Piece, text: String, width: Float) {
            if (p.kind == Kind.SPACE) {
                val st = runs[p.run].style
                if (st.underline || st.strikethrough) {
                    // In pre-wrapped text the spaces at the right edge hang instead of making a blank line.
                    val visible = if (wrap) minOf(width, available - x) else width
                    if (visible > 0f) fragments.add(Fragment(p, text, visible, x, line))
                }
            } else {
                fragments.add(Fragment(p, text, width, x, line))
            }
            x += width
            widest = maxOf(widest, if (wrap && p.kind == Kind.SPACE) minOf(x, available.toFloat()) else x)
        }

        var i = 0
        while (i < pieces.size) {
            val first = pieces[i]
            if (first.kind == Kind.BREAK) {
                nextLine()
                i++
            } else if (first.kind == Kind.SPACE || !wrap) {
                emit(first, first.text, ctx.textWidth(first.text, styleOf(first.run)))
                i++
            } else {
                // A formatting change inside a word is not a wrap opportunity.
                var end = i
                var width = 0f
                while (end < pieces.size && pieces[end].kind == Kind.WORD) {
                    val p = pieces[end++]
                    p.width = ctx.textWidth(p.text, styleOf(p.run))
                    width += p.width
                }
                if (x > 0f && x + width > limit) nextLine()
                if (width <= limit) {
                    while (i < end) {
                        val p = pieces[i++]
                        emit(p, p.text, p.width)
                    }
                } else {
                    while (i < end) {
                        val p = pieces[i++]
                        val ts = styleOf(p.run)
                        var start = 0
                        while (start < p.text.length) {
                            if (start == 0 && x + p.width <= limit) {
                                emit(p, p.text, p.width)
                                break
                            }
                            var stop = prefixEnd(p.text, start, limit - x, ts, ctx)
                            if (stop == start && x > 0f) {
                                nextLine()
                                continue
                            }
                            if (stop == start) stop = p.text.offsetByCodePoints(start, 1)
                            val text = p.text.substring(start, stop)
                            emit(p, text, ctx.textWidth(text, ts))
                            start = stop
                            if (start < p.text.length) nextLine()
                        }
                    }
                }
            }
        }
        measuredAt = maxW
        measuredWith = ctx
        return size(ceil(widest).toInt() + shadowInset, lineH * (line + 1))
    }

    private fun prefixEnd(text: String, start: Int, room: Float, ts: TypeStyle, ctx: LayoutContext): Int {
        var lo = start
        var step = 1
        val length = text.length - start
        while (true) {
            var hi = start + step
            if (hi < text.length && text[hi].isLowSurrogate() && text[hi - 1].isHighSurrogate()) hi++
            if (ctx.textWidth(text.substring(start, hi), ts) > room) {
                while (lo + 1 < hi) {
                    var mid = (lo + hi) ushr 1
                    if (text[mid].isLowSurrogate() && text[mid - 1].isHighSurrogate()) mid--
                    if (mid == lo) break
                    if (ctx.textWidth(text.substring(start, mid), ts) <= room) lo = mid else hi = mid
                }
                return lo
            }
            if (hi == text.length) return hi
            lo = hi
            step += minOf(step, length - step)
        }
    }

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = flow(maxW, ctx)

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = if (wrap) 0 else natural

    override fun layoutContent(ctx: LayoutContext) {
        if (measuredAt != contentW || measuredWith !== ctx) flow(contentW, ctx)
    }

    override fun drawSelf(d: KitDraw) {
        val base = color ?: d.theme.textColorOf(style)
        if (shadow) drawPass(d, base, 1f)
        drawPass(d, base, 0f)
    }

    private fun drawPass(d: KitDraw, base: Int, offset: Float) {
        for (p in fragments) {
            val st = runs[p.piece.run].style
            val rgb = st.color
            var c = if (rgb != null) (0xFF shl 24) or rgb else base
            if (offset != 0f) c = shadowOf(c)
            val px = contentX + p.x + offset
            val top = contentY + p.line * lineH + offset
            val ts = styleOf(p.piece.run)
            if (p.piece.kind != Kind.SPACE) {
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
            }
            if (st.underline || st.strikethrough) {
                val x0 = px.toInt()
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
