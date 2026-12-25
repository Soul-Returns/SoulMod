package com.soulreturns.features.inventorybuttons

import com.soulreturns.config.InventoryButton
import com.soulreturns.features.inventorybuttons.InventoryButtonSpots.Layout
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.Button
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.Justify
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.Run
import com.soulreturns.soulkit.ui.alignSelf
import com.soulreturns.soulkit.ui.draw
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.onButtonPress
import com.soulreturns.soulkit.ui.onPress
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import kotlin.math.roundToInt

/** A movable SoulKit tree shared by the inventory and the editor. Its host owns the drag destination. */
internal class HiddenButtonsTray {
    private companion object {
        const val CELL = 20
        const val GAP = 4
        const val PER_ROW = 9
        const val PAD = 8
        const val WIDTH = PER_ROW * CELL + (PER_ROW - 1) * GAP + 2 * PAD
    }

    var open = false
        private set
    var dragged = -1
        private set
    val busy: Boolean get() = dragged >= 0 || gripping

    private var buttons: List<InventoryButton> = emptyList()
    private var layout: Layout? = null
    private val hidden = ArrayList<Int>()
    val hasHidden: Boolean get() = hidden.isNotEmpty()
    private var selected = -1
    private var guiScale = 0
    private var gripping = false
    private var grabX = 0f
    private var grabY = 0f
    private var left = Float.NaN
    private var top = Float.NaN
    private var scale = 1f
    private lateinit var panel: Node
    private val tree: KitTree by lazy(LazyThreadSafetyMode.NONE) {
        KitTree {
            column(align = Align.START) { panel = if (open) tray() else notice() }
        }
    }

    fun reset() {
        if (!open && left.isNaN()) return
        release()
        open = false
        left = Float.NaN
        tree.invalidate()
    }

    fun show() {
        open = true
        left = Float.NaN
        tree.invalidate()
    }

    fun containsPointer(x: Float, y: Float): Boolean =
        !left.isNaN() && panel.contains((x - left) / scale, (y - top) / scale)

    fun click(x: Float, y: Float, button: Int = Keys.MOUSE_LEFT): Boolean {
        if (!containsPointer(x, y)) return false
        if (!busy) tree.pointerDown((x - left) / scale, (y - top) / scale, button)
        // The panel's padding also covers live slots.
        return true
    }

    fun release(): Int {
        gripping = false
        val index = dragged
        dragged = -1
        return index
    }

    fun update(buttons: List<InventoryButton>, layout: Layout) {
        if (this.buttons === buttons && this.layout === layout) return
        if (dragged >= 0 && (buttons.getOrNull(dragged) !== this.buttons[dragged] || !layout.isHidden(buttons[dragged].spot))) release()
        this.buttons = buttons
        this.layout = layout
        hidden.clear()
        for (i in buttons.indices) if (layout.isHidden(buttons[i].spot)) hidden.add(i)
        if (hidden.isEmpty()) reset() else tree.invalidate()
    }

    /** Lay out before the host resolves hover, even on the first frame after opening or resizing. */
    fun place(x0: Int, x1: Int, y0: Int, y1: Int, mx: Float, my: Float) {
        if (!hasHidden || x1 <= x0 || y1 <= y0) {
            left = Float.NaN
            return
        }
        val mc = Minecraft.getInstance()
        if (guiScale != mc.window.guiScale) {
            guiScale = mc.window.guiScale
            tree.invalidate()
        }
        val width = x1 - x0
        val height = y1 - y0
        tree.update(maxOf(WIDTH, width), height)
        scale = minOf(1f, width.toFloat() / panel.w, height.toFloat() / panel.h)
        val maxX = maxOf(x0.toFloat(), x1 - panel.w * scale)
        val maxY = maxOf(y0.toFloat(), y1 - panel.h * scale)
        if (left.isNaN() || !open) {
            left = (x0 + maxX) / 2f
            top = y0 + 4f
        } else if (gripping && !mx.isNaN()) {
            left = mx - grabX
            top = my - grabY
        }
        left = left.coerceIn(x0.toFloat(), maxX)
        top = top.coerceIn(y0.toFloat(), maxY)
    }

    fun draw(g: GuiGraphicsExtractor, mx: Float, my: Float, selected: Int = -1) {
        if (left.isNaN()) return
        this.selected = selected
        val now = Motion.now()
        if (busy || mx.isNaN()) tree.pointerLeft() else tree.pointerMoved((mx - left) / scale, (my - top) / scale)
        tree.updateHover(now)
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate(left, top)
        pose.scale(scale, scale)
        tree.draw(g, now)
        pose.popMatrix()
        val cell = tree.hoverNode as? Cell ?: return
        g.setComponentTooltipForNextFrame(Minecraft.getInstance().font, cell.lines,
            (mx * pose.m00() + pose.m20()).roundToInt(), (my * pose.m11() + pose.m21()).roundToInt())
    }

    private fun KitBuilder.notice(): Node = box(Tokens.Radius.TILE, Tokens.Surface.POPUP, Tokens.State.WARN, gap = 8) {
        val count = hidden.size
        rich(listOf(
            Run("$count inventory button${if (count == 1) "" else "s"}", Tokens.State.WARN, bold = true),
            Run(" hidden at GUI scale $guiScale"),
        )).shrinks()
        add(Button("Move…", null, ButtonVariant.ACCENT)).fixedHeight(22).onPress(action = ::show)
    }.pad(10, 4, 4, 4)

    private fun KitBuilder.tray(): Node = box(
        Tokens.Radius.TILE, Tokens.Surface.POPUP, Tokens.Border.WINDOW, horizontal = false, gap = 6,
    ) {
        row {
            text("Hidden buttons", Tokens.Type.BODY, Tokens.Text.STRONG).grow()
            custom(24, 20, Redraw.EVERY_FRAME) { d, n ->
                val color = if (gripping || n.state.hovered) d.theme.textStrong else d.theme.textFaint
                for (row in 0..1) for (col in 0..2) {
                    val x = n.x + n.w / 2 - 5 + col * 4
                    val y = n.y + n.h / 2 - 3 + row * 4
                    d.panel(x, y, x + 2, y + 2, Tokens.Radius.PILL, color)
                }
            }.label("Move tray").onButtonPress {
                gripping = true
                grabX = tree.pointerX * scale
                grabY = tree.pointerY * scale
            }
            row(justify = Justify.END) {
                add(Button("", icon("close"), ButtonVariant.ICON))
                    .sized(20, 20).label("Close hidden buttons").onPress(action = ::reset)
            }.grow()
        }
        column(gap = GAP) {
            for (start in hidden.indices step PER_ROW) {
                row(gap = GAP, justify = Justify.CENTER) {
                    for (i in start until minOf(start + PER_ROW, hidden.size)) {
                        val index = hidden[i]
                        add(Cell(index, buttons[index])).sized(CELL, CELL).key(index).onButtonPress { dragged = index }
                    }
                }
            }
        }
        text("Drag each onto a green spot", Tokens.Type.DETAIL).alignSelf(Align.CENTER)
    }.pad(PAD).fixedWidth(WIDTH)

    private inner class Cell(private val index: Int, button: InventoryButton) : Node() {
        private val stack = InventoryButtonIcons.stack(button)
        val lines by lazy(LazyThreadSafetyMode.NONE) {
            InventoryButtonPainter.tooltip(button) + Component.literal("§8Was: ${InventoryButtonSpots.describe(button.spot)}")
        }

        override fun dynamic(now: Long): Boolean = true

        override fun drawSelf(d: KitDraw) {
            val held = index == dragged
            val active = !held && index == selected
            val edge = when {
                held -> d.theme.borderControl
                active || state.hovered -> d.theme.accentLight
                else -> d.theme.accent
            }
            val out = if (active) 1 else 0
            d.panel(x - out, y - out, x + w + out, y + h + out, SoulPanel.outer(Tokens.Radius.KBD, out.toFloat()),
                d.theme.surfaceControl, edge, 1f + out)
            if (!held) d.g.fakeItem(stack, x + 2, y + 2)
        }
    }
}
