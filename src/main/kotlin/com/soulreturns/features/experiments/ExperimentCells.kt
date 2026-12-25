package com.soulreturns.features.experiments

import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.RoundRectRenderState
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.render.SoulRenderPipelines
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.world.item.ItemStack
import org.joml.Matrix3x2f
import kotlin.math.PI
import kotlin.math.sin

private const val CELL = 0xFF22242A.toInt()
private const val GLASS = 0xFF123B3E.toInt()
private const val GLASS_HOVER = 0xFF174A4E.toInt()
private const val MATCHED = 0xFF16171B.toInt()
private const val HIDDEN_EDGE = 0x6022D3EE
private val dyes = mapOf(
    "white" to 0xF9FFFE, "orange" to 0xF9801D, "magenta" to 0xC74EBD, "light_blue" to 0x3AB3DA,
    "yellow" to 0xFED83D, "lime" to 0x80C71F, "pink" to 0xF38BAA, "gray" to 0x474F52,
    "light_gray" to 0x9D9D97, "cyan" to 0x169C9C, "purple" to 0x8932B8, "blue" to 0x3C44AA,
    "brown" to 0x835432, "green" to 0x5E7C16, "red" to 0xB02E26, "black" to 0x1D1D21,
)

private fun dyeColor(dye: String) = 0xFF000000.toInt() or (dyes[dye] ?: 0x888888)

internal fun ChronoModel.dye(name: String): Int {
    val top = colors.firstOrNull { it.name == name }?.top ?: return Tokens.Text.FAINT
    return dyeColor(view[top]?.id.orEmpty().removeSuffix("_stained_glass").removeSuffix("_terracotta"))
}

private class GameCell(
    val view: ExperimentView,
    val slot: Int,
    val fill: Int,
    val hover: Int,
    val edge: Int,
    val next: Boolean,
    val following: Boolean,
    val rare: Boolean,
    val sent: Boolean,
    val lit: Int?,
) : Flex(false) {
    override val radius = SoulPanel.SMALL

    override fun dynamic(now: Long): Boolean = (!Motion.reduced && (next || rare)) || (view.blocked?.slot == slot && view.flash() > 0f)

    override fun drawSelf(d: KitDraw) {
        if (lit != null) d.panel(x - 3, y - 3, x + w + 3, y + h + 3, SoulPanel.outer(radius, 3f), wash(lit, 90))
        val bg = Lerp.color(fill, hover, state.hover.value(d.now))
        d.panel(x, y, x + w, y + h, radius, bg, edge, if (edge == HIDDEN_EDGE || edge == Tokens.Border.TILE) 1f else 2f)
    }

    override fun drawOver(d: KitDraw) {
        if (sent) d.panel(x + 3, y + 3, x + w - 3, y + h - 3, SoulPanel.nested(radius, 3f), 0, 0xB3FFFFFF.toInt())
        val pulse = if (Motion.reduced || (!next && !rare)) 1f else 0.55f + 0.45f * sin(d.now / 1000.0 * 2 * PI).toFloat()
        if (next) {
            ring(d, 4, TURN, 3f)
            ring(d, 6, wash(TURN, (90 * pulse).toInt()), 2f)
        } else if (following) {
            d.g.guiRenderState.addGuiElement(
                RoundRectRenderState(SoulRenderPipelines.DASH_2_R7, TextureSetup.noTexture(), Matrix3x2f(d.g.pose()),
                    x - 3, y - 3, x + w + 3, y + h + 3, d.color(TURN, 0.65f), d.scissor),
            )
        }
        if (rare) ring(d, if (next) 1 else 3, wash(RARE, 153 + (102 * pulse).toInt()), 2f)
        if (view.blocked?.slot == slot) {
            val a = view.flash()
            if (a > 0f) d.panel(x, y, x + w, y + h, radius, wash(Tokens.State.DANGER, (48 * a).toInt()), wash(Tokens.State.DANGER, (204 * a).toInt()))
        }
    }

    private fun ring(d: KitDraw, outset: Int, color: Int, thickness: Float) {
        d.panel(x - outset, y - outset, x + w + outset, y + h + outset, SoulPanel.outer(radius, outset.toFloat()), 0, color, thickness)
    }
}

private fun KitBuilder.cell(
    view: ExperimentView,
    click: Experiments.Click,
    slot: Int,
    side: Int,
    label: String,
    fill: Int = CELL,
    hover: Int = 0xFF343740.toInt(),
    edge: Int = Tokens.Border.TILE,
    next: Boolean = false,
    following: Boolean = false,
    rare: Boolean = false,
    sent: Boolean = false,
    lit: Int? = null,
    content: KitBuilder.() -> Unit,
): Node = add(GameCell(view, slot, fill, hover, edge, next, following, rare, sent, lit), content)
    .sized(side, side).key(slot).label(label).onPress { view.play(slot, click) }

private fun KitBuilder.mark(text: String, bg: Int, fg: Int = Tokens.Text.ON_BADGE): Box =
    box(Tokens.Radius.PILL, bg) { text(text, CARD_TYPE, fg) }.padHV(4, 1).limits(minW = 14).apply { justify = Justify.CENTER }

private fun KitBuilder.face(stack: ItemStack?, size: Int, shade: Int = 0) {
    stack {
        if (stack != null) itemIcon(stack, size)
        if (shade != 0) box(SoulPanel.SMALL, shade) {}
    }.sized(size, size).alignSelf(Align.CENTER)
}

internal fun KitBuilder.chronoBoard(view: ExperimentView, s: ChronoModel) {
    val display = s.phase == ChronoModel.Phase.DISPLAY
    val guide = !display && s.off == null
    val first = s.k + s.pending.size + 1
    grid(Track.repeat(minOf(5, s.colors.size), Track.px(78)), gap = 10) {
        for (c in s.colors) {
            val lit = if (display && s.litColor(c.name)) s.dye(c.name) else null
            val next = guide && s.next() == c.name
            val following = guide && !next && s.next(1) == c.name
            val bg = if (lit == null) CELL else Lerp.color(CELL, lit, 0.65f)
            val status = when {
                lit != null -> ", playing"
                next -> ", next, note $first"
                following -> ", following, note ${first + 1}"
                else -> ""
            }
            cell(view, Experiments.CHRONO_CLICK, c.top, 78, c.name + status, fill = bg,
                hover = if (lit == null) 0xFF343740.toInt() else bg,
                edge = if (lit != null) Tokens.Text.STRONG else Tokens.Border.TILE,
                next = next, following = following, lit = lit) {
                row(gap = 3) {
                    if (display && s.off == null) {
                        val positions = s.notes.indices.filter { s.notes[it] == c.name }.joinToString(" · ") { (it + 1).toString() }
                        if (positions.isNotEmpty()) mark(positions, 0x99000000.toInt(), Tokens.Text.PRIMARY).shrinks().tooltip(positions)
                    } else if (guide) {
                        for (offset in 0..2) if (s.next(offset) == c.name) {
                            val pos = (first + offset).toString()
                            if (offset == 0) mark(pos, TURN)
                            else mark(pos, 0xAA000000.toInt(), if (offset == 1) Tokens.Text.PRIMARY else Tokens.Text.DIM)
                        }
                    }
                }.padHV(4, 3).fixedHeight(20)
                face(view.stacks[c.top], 34)
                row(justify = Justify.CENTER) {
                    text(c.name, Tokens.Type.DETAIL, if (lit == null) Tokens.Text.DIM else Tokens.Text.STRONG)
                }.grow().padHV(4, 0)
            }
        }
    }.alignSelf(Align.CENTER)
}

internal fun KitBuilder.ultraBoard(view: ExperimentView, s: UltraModel) {
    val display = s.phase == UltraModel.Phase.DISPLAY
    val target = if (!display && s.off == null) s.nextNum() else null
    val pane = dyeColor(s.pane)
    val bg = Lerp.color(CELL, pane, 0.11f)
    val hover = Lerp.color(CELL, pane, 0.23f)
    grid(Track.repeat(9, Track.px(50)), gap = 7) {
        for (slot in s.board) {
            val num = if (display) s.live[slot] else s.numberAt(slot)
            val done = num != null && !display && num <= s.k
            val sent = num != null && !display && !done && num <= s.k + s.pending.size
            val next = num != null && num == target
            val following = target != null && num == target + 1
            val dim = !display && !next && !following && !sent
            val status = when {
                done -> ", confirmed"
                sent -> ", sent"
                next -> ", next"
                following -> ", following"
                else -> ""
            }
            val label = if (num == null) "Empty cell, row ${slot / 9}, column ${slot % 9 + 1}" else "Number $num$status"
            cell(view, Experiments.ULTRA_CLICK, slot, 50, label, bg, hover, next = next, following = following, sent = sent) {
                if (num != null) {
                    val item = view.seen[slot]?.takeIf { it.count == num } ?: view.stacks[slot]
                    val shade = if (done) wash(bg, 180) else if (dim) wash(bg, 115) else 0
                    stack {
                        column(align = Align.START) {
                            face(item, 28, shade)
                        }.pad(5, 5, 17, 0)
                        column(align = Align.END) {
                            if (done) icon(KitIcons["check"], 12, TURN, 2.5f)
                            spacer()
                            val tint = when {
                                next -> TURN
                                done -> Tokens.Text.FAINT
                                dim -> Tokens.Text.DIM
                                else -> Tokens.Text.STRONG
                            }
                            text(num.toString(), Tokens.Type.TITLE, tint)
                        }.padHV(5, 4)
                    }.grow()
                }
            }
        }
    }.alignSelf(Align.CENTER)
}

private val pairColors = intArrayOf(
    0xFF60A5FA.toInt(), 0xFFF472B6.toInt(), 0xFFFACC15.toInt(), 0xFFC084FC.toInt(), 0xFF34D399.toInt(), 0xFFFB923C.toInt(), 0xFF22D3EE.toInt(),
    0xFFE879F9.toInt(), 0xFFA3E635.toInt(), 0xFFF87171.toInt(), 0xFF2DD4BF.toInt(), 0xFFFBBF24.toInt(), 0xFF93C5FD.toInt(), 0xFFFDA4AF.toInt(),
)

internal class KnownPairs(game: SuperpairsModel) {
    val partner = game.partner()
    private val open = game.open
    val cards = if (open != null && partner != null) game.pairs() + listOf(listOf(open, partner)) else game.pairs()
    val index = IntArray(game.size) { -1 }

    init {
        for (i in cards.indices) for (slot in cards[i]) index[slot] = i
    }
}

private fun short(item: ExpItem): String {
    val name = item.plain
    return when {
        name.endsWith(" Enchanting Exp") -> name.removeSuffix(" Enchanting Exp")
        name == "Titanic Experience Bottle" || name == "Grand Experience Bottle" -> name.substringBefore(' ')
        name.startsWith("[Lvl") -> name.substringAfter("] ")
        name == "Instant Find" -> "Instant"
        name.startsWith("Gained +3") -> "+3"
        else -> SuperpairsModel.cardLabel(item)
    }
}

internal fun KitBuilder.pairsBoard(view: ExperimentView, game: SuperpairsModel, pairs: KnownPairs) {
    grid(Track.repeat(7, Track.px(66)), gap = 8) {
        for (slot in game.grid) {
            val face = game.face[slot]
            val item = face ?: game.mem[slot]?.item
            val rare = view.warn && slot in game.rareSlots
            val partner = slot == pairs.partner
            val pair = pairs.index[slot]
            val open = face != null && slot == game.open && !game.final
            val mismatch = face != null && !game.final && slot in game.mm
            val power = face != null && (slot in game.powers || SuperpairsModel.isPower(face))
            val matched = face != null && !power && (slot in game.matched || (game.final && face.glint))
            val bg = when {
                face == null -> GLASS
                matched -> MATCHED
                else -> CELL
            }
            val edge = when {
                open -> Tokens.Text.STRONG
                mismatch -> Tokens.Tint.VIOLET
                power -> Tokens.Tint.AMBER
                face != null -> Tokens.Border.TILE
                pair >= 0 && !partner -> pairColors[pair]
                else -> HIDDEN_EDGE
            }
            val status = when {
                partner -> ", partner"
                open -> ", open"
                mismatch -> ", no match"
                power -> ", powerup"
                matched -> ", matched"
                pair >= 0 -> ", pair ${'A' + pair}"
                face == null && item != null -> ", remembered"
                else -> ""
            }
            val name = item?.let(SuperpairsModel::cardLabel) ?: "Hidden card, row ${slot / 9}, column ${slot % 9}"
            val label = if (rare) "Rare reward: $name$status" else name + status
            val tile = cell(view, Experiments.SUPERPAIRS_CLICK, slot, 66, label, bg,
                if (face == null) GLASS_HOVER else Lerp.color(bg, Tokens.Text.STRONG, 0.07f), edge,
                next = partner, rare = rare, sent = face == null && view.sent(slot)) {
                if (item != null) {
                    row {
                        if (rare) mark("RARE", RARE).shrinks()
                        else if (face == null && pair < 0 && !partner) dot(Tokens.Text.DIM, pulse = false)
                        spacer()
                        when {
                            open -> mark("open", Tokens.Text.STRONG).shrinks()
                            matched -> icon(KitIcons["check"], 13, TURN, 2.5f)
                            power -> icon(KitIcons["burst"], 13, Tokens.Tint.AMBER, 2.5f)
                            face == null && pair >= 0 -> mark(('A' + pair).toString(), pairColors[pair])
                        }
                    }.fixedHeight(20).padHV(3, 3)
                    val shade = when {
                        matched -> wash(bg, 140)
                        face != null -> 0
                        pair >= 0 || partner -> wash(bg, 76)
                        else -> wash(bg, 128)
                    }
                    face(if (face != null) view.stacks[slot] else view.seen[slot], 28, shade)
                    row(justify = Justify.CENTER) {
                        text(short(item), CARD_TYPE, if (matched) Tokens.Text.FAINT else if (face == null) Tokens.Text.DIM else Tokens.Text.PRIMARY)
                    }.grow().padHV(3, 0)
                }
            }
            if (item != null) tile.tooltip {
                title(item.plain)
                for (detail in item.plainLore) if (detail != SuperpairsModel.PROCEED && detail.isNotBlank()) line(detail)
                if (face == null) line("Remembered from an earlier reveal", Tokens.Text.DIM)
            }
        }
    }.alignSelf(Align.CENTER)
}

internal fun KitBuilder.known(game: SuperpairsModel, pairs: KnownPairs) {
    val singles = game.grid.count { game.hidden(it) && it in game.mem && pairs.index[it] < 0 }
    column(gap = 4) {
        row(gap = 8) {
            caption("Known", Tokens.Text.DIM)
            if (pairs.cards.isEmpty()) text("None yet", Tokens.Type.DETAIL)
            spacer()
            text("$singles seen once · ${game.matched.size / 2} matched · ${game.powers.size} powerup${if (game.powers.size == 1) "" else "s"}", Tokens.Type.DETAIL)
        }.fixedHeight(16)
        if (pairs.cards.isNotEmpty()) flow(gap = 4) {
            for (i in pairs.cards.indices) {
                val item = game.mem.getValue(pairs.cards[i].first()).item
                val tint = pairColors[i]
                box(Tokens.Radius.CONTROL, wash(tint, 36), wash(tint, 110), gap = 4) {
                    mark(('A' + i).toString(), tint)
                    text(short(item), CARD_TYPE, Tokens.Text.PRIMARY)
                }.pad(2, 2, 6, 2).limits(maxW = 96).tooltip(SuperpairsModel.cardLabel(item))
            }
        }
    }.fixedHeight(82)
}
