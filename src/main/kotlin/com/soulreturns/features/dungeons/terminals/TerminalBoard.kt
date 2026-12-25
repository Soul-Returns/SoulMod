package com.soulreturns.features.dungeons.terminals

import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.RoundRectRenderState
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.render.SoulRenderPipelines
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.Flex
import com.soulreturns.soulkit.ui.Justify
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.itemIcon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.onButtonPress
import com.soulreturns.soulkit.ui.padHV
import com.soulreturns.soulkit.ui.sized
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.world.item.ItemStack
import org.joml.Matrix3x2f
import kotlin.math.roundToInt

/** Physical chest slots in row order. Gutters, lane markers and the gap before each lock are never actionable. */
internal class TerminalBoard(private val type: TerminalType, size: Float, private val labels: Boolean) {
    private val melody = type === TerminalType.Melody
    private val cell = (size.coerceIn(0.5f, 2f) * when (type) {
        TerminalType.Select, TerminalType.StartsWith -> 40
        TerminalType.Order, TerminalType.Panes -> 48
        TerminalType.Rubix -> 58
        TerminalType.Melody -> 44
    }).roundToInt()
    private val radius = when {
        cell < 44 -> 10f
        cell < 54 -> 14f
        else -> 17f
    }
    private val gutter = minOf(8, cell / 4)
    private val strip = maxOf(6, cell / 4)
    private val inset = if (melody) strip + gutter else 0
    private val buttonWidth = (1.6f * cell).roundToInt()
    private val cols = type.board.count { it / 9 == 1 }
    private val rows = Track.repeat(type.board.size / cols, Track.px(cell))
    private val columns = if (melody) Track.repeat(5, Track.px(cell)) + Track.px(2 * gutter) + Track.px(buttonWidth)
        else Track.repeat(cols, Track.px(cell))
    val width = if (melody) 5 * cell + buttonWidth + 8 * gutter else cols * cell + (cols - 1) * gutter
    val height = rows.size * cell + (rows.size - 1) * gutter + 2 * inset

    private fun style(px: Float) = TypeStyle(px, 600, 0f, false, px)
    private val number = style(cell * 0.63f)
    private val next = style(cell * 0.78f)
    private val hint = style((cell * 0.3f).coerceIn(9f, 14f))
    private val lock = style(cell * 0.38f)
    private val now = style(cell * 0.53f)
    private var blocked = -1
    private var strength = 0f

    fun feedback(slot: Int, amount: Float) {
        blocked = slot
        strength = amount
    }

    fun mount(
        builder: KitBuilder,
        solution: TerminalTracker.Solution?,
        stacks: Array<ItemStack>,
        press: (Int, Int) -> Unit,
    ): Flex = builder.add(Lanes(solution?.melody?.target)) {
        grid(columns, rows, gap = gutter) {
            for (slot in type.board) {
                if (melody && slot % 9 == 7) gap()
                val tile = Tile(slot)
                add(tile) {
                    val cell = solution?.cells?.get(slot)
                    when {
                        melody -> lane(tile, slot, solution)
                        cell == null -> Unit
                        type === TerminalType.Order -> order(tile, cell, stacks[slot].count)
                        type === TerminalType.Rubix -> rubix(tile, cell.clicks)
                        else -> ordinary(tile, cell.state, stacks[slot])
                    }
                }.key(slot).onButtonPress(allowRight = true) { button -> press(slot, button) }
            }
        }
    }.padHV(0, inset).sized(width, height)

    private fun KitBuilder.ordinary(tile: Tile, state: Int, stack: ItemStack) {
        when (state) {
            TerminalTracker.TARGET -> tile.target()
            TerminalTracker.DONE -> tile.fill = TerminalColors.DONE_FILL
            else -> tile.hoverFill = TerminalColors.HOVER_FILL
        }
        val done = state == TerminalTracker.DONE
        val item = type === TerminalType.Select || type === TerminalType.StartsWith
        val what = if (item) stack.hoverName.string else "Pane"
        tile.label(when (state) {
            TerminalTracker.TARGET -> "$what, select"
            TerminalTracker.DONE -> "$what, done"
            else -> what
        })
        if (!item) return
        itemIcon(stack, (cell * 0.62f).roundToInt())
        if (state == TerminalTracker.IDLE) tile.shade = TerminalColors.IDLE_DIM
        if (done) {
            tile.shade = TerminalColors.DONE_DIM
            tile.check = true
        }
    }

    private fun KitBuilder.order(tile: Tile, step: TerminalTracker.Cell, count: Int) {
        if (step.state == TerminalTracker.DONE) {
            tile.fill = TerminalColors.DONE_FILL
            tile.label("Done")
            return
        }
        val target = step.state == TerminalTracker.TARGET
        when {
            target -> tile.target(TerminalColors.ORDER_NEXT_FILL)
            step.rank in 1..2 -> {
                tile.fill = TerminalColors.UPCOMING_FILL[step.rank - 1]
                tile.dashed = step.rank == 1
            }
            else -> tile.hoverFill = TerminalColors.HOVER_FILL
        }
        val color = when {
            target -> Tokens.Text.STRONG
            step.rank in 1..3 -> TerminalColors.UPCOMING_TEXT[step.rank - 1]
            else -> Tokens.Text.FAINT
        }
        text(count.toString(), if (target) next else number, color)
        tile.label(if (target) "$count, next" else count.toString())
    }

    private fun KitBuilder.rubix(tile: Tile, clicks: Int) {
        if (clicks == 0) {
            tile.fill = TerminalColors.DONE_FILL
            tile.label("Done")
            return
        }
        tile.fill = TerminalColors.rubixAction(clicks)
        tile.hoverRing = TerminalColors.TARGET_HOVER
        val direction = if (clicks < 0) "right" else "left"
        tile.label("${kotlin.math.abs(clicks)} $direction")
        text(clicks.toString(), number, Tokens.Text.STRONG)
        if (labels) text(direction, hint, 0xDDFFFFFF.toInt())
    }

    private fun KitBuilder.lane(tile: Tile, slot: Int, solution: TerminalTracker.Solution?) {
        val row = slot / 9
        val index = row - 1
        val column = slot % 9
        val track = solution?.melody
        val state = solution?.cells?.get(row * 9 + 7)?.state
        val locked = solution?.melodyLocked == index
        val active = track?.active == index
        val done = !locked && state == TerminalTracker.DONE
        tile.fill = TerminalColors.LANE_IDLE
        if (column != 7) {
            // Even while a lock is pending the only moving pane is the one the server sent.
            val moving = track?.lanes?.get(index)?.moving == column
            val live = active || locked
            if (moving) tile.fill = TerminalColors.LANE_MOVING
            else if (live) tile.fill = TerminalColors.LANE_ACTIVE
            else if (done) tile.fill = TerminalColors.DONE_FILL
            if (live && column == track?.target) tile.ring = if (moving) TerminalColors.TARGET_HOVER else TerminalColors.TARGET_COLUMN
            return
        }
        val status = when {
            locked -> {
                tile.ring = TerminalColors.NOW
                text("locked", lock, Tokens.Text.STRONG)
                "locked"
            }
            state == TerminalTracker.TARGET -> {
                tile.target(edge = TerminalColors.NOW)
                text("NOW", now, Tokens.Text.STRONG)
                "now"
            }
            done -> {
                tile.fill = TerminalColors.DONE_FILL
                tile.check = true
                "done"
            }
            active -> {
                tile.ring = 0x50FFFFFF
                text("wait", lock, Tokens.Text.SECONDARY)
                "wait"
            }
            else -> "inactive"
        }
        tile.label("Lane $row, $status")
    }

    private inner class Lanes(private val target: Int?) : Flex(false) {
        override fun drawSelf(d: KitDraw) {
            if (target == null) return
            val left = x + (target - 1) * (cell + gutter)
            val right = left + cell
            d.panel(left - 4, y - 4, right + 4, y + h + 4, this@TerminalBoard.radius + 4,
                TerminalColors.TARGET_COLUMN_TINT, TerminalColors.TARGET_COLUMN_EDGE)
            d.panel(left, y, right, y + strip, SoulPanel.PILL, TerminalColors.TARGET_COLUMN)
            d.panel(left, y + h - strip, right, y + h, SoulPanel.PILL, TerminalColors.TARGET_COLUMN)
        }
    }

    private inner class Tile(private val slot: Int) :
        Flex(false, align = Align.CENTER, justify = Justify.CENTER) {
        override val radius: Float get() = this@TerminalBoard.radius
        var fill = TerminalColors.IDLE_FILL
        var ring = 0
        var hoverFill = 0
        var hoverRing = 0
        var dashed = false
        var shade = 0
        var check = false

        fun target(color: Int = TerminalColors.TARGET_FILL, edge: Int = TerminalColors.TARGET_EDGE) {
            fill = color
            ring = edge
            hoverRing = TerminalColors.TARGET_HOVER
        }

        override fun dynamic(now: Long) = slot == blocked && strength > 0f

        override fun drawSelf(d: KitDraw) {
            val hovered = state.hovered
            val bg = if (hovered && hoverFill != 0) hoverFill else fill
            val edge = if (hovered && hoverRing != 0) hoverRing else ring
            d.panel(x, y, x + w, y + h, radius, bg, edge, 2f)
            if (dashed) d.g.guiRenderState.addGuiElement(RoundRectRenderState(
                SoulRenderPipelines.cellStyle(h).dash, TextureSetup.noTexture(), Matrix3x2f(d.g.pose()),
                x, y, x + w, y + h, d.color(TerminalColors.UPCOMING_DASH), d.scissor,
            ))
        }

        override fun drawOver(d: KitDraw) {
            if (shade != 0) d.panel(x, y, x + w, y + h, radius, shade)
            if (check) {
                val size = maxOf(10f, h / 3f)
                d.icon(KitIcons["check"], x + (w - size) / 2, y + (h - size) / 2, size, TerminalColors.CHECK)
            }
            if (slot == blocked && strength > 0f) {
                val alpha = if (Motion.reduced) 1f else strength
                d.panel(x, y, x + w, y + h, radius, TerminalColors.flashFill(alpha), TerminalColors.flashEdge(alpha), 2f)
            }
        }
    }
}
