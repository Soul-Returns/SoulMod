package com.soulreturns.features.inventorybuttons

import com.soulreturns.config.InventoryButton
import com.soulreturns.features.inventory.EquipmentDisplay
import com.soulreturns.features.inventory.InventoryPreview
import com.soulreturns.features.inventorybuttons.InventoryButtonSpots.Direction
import com.soulreturns.features.inventorybuttons.InventoryButtonSpots.FRAME_HEIGHT
import com.soulreturns.features.inventorybuttons.InventoryButtonSpots.FRAME_WIDTH
import com.soulreturns.features.inventorybuttons.InventoryButtonSpots.Layout
import com.soulreturns.features.inventorybuttons.InventoryButtonSpots.SIZE
import com.soulreturns.features.inventorybuttons.InventoryButtonSpots.Spot
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.NodeState
import com.soulreturns.soulkit.ui.clipBox
import net.minecraft.client.Minecraft
import net.minecraft.world.inventory.Slot
import kotlin.math.abs
import kotlin.math.roundToInt

/** Live inventory and spot lattice, with a single Tab stop for keyboard placement. */
internal class ButtonsPreview(private val s: InventoryButtonsScreen) : Node() {
    // GUI px at (vx, vy) sit at (ox + vx * k, oy + vy * k) in tree coordinates.
    private var ox = 0f
    private var oy = 0f
    private var k = 1f
    private val paintedButtons = ArrayList<InventoryButton>()
    private val occupied = HashMap<String, InventoryButton>()
    private val hidden = ArrayList<HiddenButtonsTray.Entry>()
    private var hiddenLayout: Layout? = null

    private sealed interface Press {
        class Button(
            val index: Int,
            val button: InventoryButton,
            val fromTray: Boolean,
            val pressX: Float,
            val pressY: Float,
            val grabX: Float,
            val grabY: Float,
        ) : Press {
            var lifted = false

            fun crossedThreshold(px: Float, py: Float): Boolean {
                val dx = px - pressX
                val dy = py - pressY
                return dx * dx + dy * dy >= DRAG * DRAG
            }
        }

        class Spot(val id: String) : Press
        class Item(val slot: Slot) : Press
        data object Blank : Press
        data object TrayChrome : Press
    }

    private class PreviewState : NodeState() {
        var gesture: Press? = null
        var cursor: String? = null
        var anchor: String? = null
        var set: String? = null
    }

    private val input get() = state as PreviewState

    internal val gestureActive: Boolean get() = (tree != null && input.gesture != null) || s.tray.busy

    override fun newState(): NodeState = PreviewState()
    override fun accepts(state: NodeState): Boolean = state is PreviewState

    override val hoverable: Boolean get() = true
    override val pressable: Boolean get() = enabled
    override val focusable: Boolean get() = enabled
    override val drawsFocusRing: Boolean get() = false
    override val radius: Float get() = Tokens.Radius.TILE

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(240, 200)
    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = 240
    override fun dynamic(now: Long): Boolean = true

    private fun vx(px: Float): Double = ((px - ox) / k).toDouble()
    private fun vy(py: Float): Double = ((py - oy) / k).toDouble()

    private fun buttonIndex(id: String): Int {
        val buttons = s.buttons
        for (i in buttons.lastIndex downTo 0) if (buttons[i].spot == id) return i
        return -1
    }

    private fun updateOccupancy(buttons: List<InventoryButton>) {
        if (paintedButtons.size == buttons.size && buttons.indices.all { paintedButtons[it] === buttons[it] }) return
        paintedButtons.clear()
        occupied.clear()
        for (button in buttons) {
            paintedButtons.add(button)
            occupied[button.spot] = button
        }
        hiddenLayout = null
    }

    private fun slotAt(vx: Double, vy: Double): Slot? {
        val rx = vx - s.invX
        val ry = vy - s.invY
        return Minecraft.getInstance().player?.inventoryMenu?.slots?.firstOrNull {
            !it.item.isEmpty && it.isActive && rx >= it.x - 1 && rx < it.x + 17 && ry >= it.y - 1 && ry < it.y + 17
        }
    }

    internal fun resetCursor() {
        if (tree != null) input.cursor = null
    }

    private fun cursor(layout: Layout, selected: String?): Spot? {
        val st = input
        val set = s.setId.peek()
        if (st.anchor != selected || st.set != set) {
            st.anchor = selected
            st.set = set
            st.cursor = null
        }
        return st.cursor?.let(layout::at) ?: selected?.let(layout::at) ?: layout.spots.firstOrNull()
    }

    override fun narration(): String {
        val heading = if (s.moving.peek()) "Choose a destination" else "Inventory preview"
        if (tree?.focusVisible != true) return heading
        val spot = cursor(s.spots(), s.buttons.getOrNull(s.selectedIndex())?.spot ?: s.selectedSpot()) ?: return heading
        val name = s.buttons.getOrNull(buttonIndex(spot.id))?.let { b ->
            b.label.ifBlank { s.command(b).let { if (it.isEmpty()) "New button" else "/$it" } }
        } ?: "Free spot"
        return "$heading, $name, ${InventoryButtonSpots.describe(spot.id)}"
    }

    override fun drawSelf(d: KitDraw) {
        val g = d.g
        val mc = Minecraft.getInstance()
        if (!mc.isWindowActive) {
            cancelDrag()
            if (s.moving.peek()) s.moving.value = false
        } else if (gestureActive && (!state.pressed || !state.focused)) {
            cancelDrag()
        }

        val sw = s.width
        val sh = s.height
        val invX = s.invX
        val invY = s.invY
        val whole = s.showOuter
        val layout = s.spots()
        val buttons = s.buttons
        val moving = s.moving.peek()
        val selected = s.selectedIndex()
        val selectedId = buttons.getOrNull(selected)?.spot ?: s.selectedSpot()
        updateOccupancy(buttons)

        d.panel(x, y, x + w, y + h, radius, 0x700B0F18, 0x12FFFFFF)
        val rx0 = if (whole) 0 else (invX - STAGE_PAD).coerceAtLeast(0)
        val ry0 = if (whole) 0 else (invY - STAGE_PAD).coerceAtLeast(0)
        val rx1 = if (whole) sw else (invX + FRAME_WIDTH + STAGE_PAD).coerceAtMost(sw)
        val ry1 = if (whole) sh else (invY + FRAME_HEIGHT + STAGE_PAD).coerceAtMost(sh)
        val regionW = rx1 - rx0
        val regionH = ry1 - ry0
        if (regionW <= 0 || regionH <= 0 || w <= 10 || h <= 8) return
        k = minOf((w - 10f) / regionW, (h - 8f) / regionH)
        ox = x + (w - regionW * k) / 2f - rx0 * k
        oy = y + (h - regionH * k) / 2f - ry0 * k

        val clip = d.clipBox(x, y, w, h) ?: return
        val pose = g.pose()
        val f = abs(pose.m00())
        val offsetX = pose.m20()
        val offsetY = pose.m21()
        val drag = (input.gesture as? Press.Button)?.takeIf { it.lifted }
        val hasPointer = d.hasPointer && (state.hovered || gestureActive)
        val px = if (hasPointer) d.pointerX else x + w / 2f
        val py = if (hasPointer) d.pointerY else y + h / 2f
        val pvx = vx(px)
        val pvy = vy(py)
        val trash = drag != null && hasPointer && s.trashNode?.contains(px, py) == true
        val cursorId = if (state.focused && d.tree.focusVisible) cursor(layout, selectedId)?.id else null
        val onTray = !moving && s.tray.containsPointer(px.roundToInt(), py.roundToInt())
        val over = if (hasPointer && !trash && !s.tray.busy && !onTray) layout.spotAt(pvx, pvy) else null
        val target = when {
            drag != null -> if (hasPointer && !trash) dropSpot(layout, drag, pvx, pvy) else null
            moving && selectedId?.let(layout::at) == null -> over?.takeIf { s.free(it.id) }
            else -> over
        }
        val placing = moving || drag != null
        val copiedSlot = if (selected >= 0 && hasPointer && over == null && !placing && !s.tray.busy && !onTray) slotAt(pvx, pvy) else null

        g.scissorStack.push(clip)
        pose.pushMatrix()
        pose.translate(ox, oy)
        pose.scale(k, k)
        pose.pushMatrix()
        pose.translate(invX.toFloat(), invY.toFloat())
        InventoryPreview.drawFrame(g) { it === copiedSlot }
        if (EquipmentDisplay.occupiedRect(sw, invX, invY) != null) EquipmentDisplay.drawBackdrop(g, 0, 0)
        pose.popMatrix()

        for (spot in layout.spots) {
            val b = occupied[spot.id]
            val lifted = drag != null && !drag.fromTray && b === drag.button
            val focused = spot.id == cursorId && drag == null
            val current = spot.id == selectedId
            val pointed = spot === target
            val fill = when {
                pointed -> 0xFF146757.toInt()
                current -> 0xFF285394.toInt()
                b != null -> 0xFF35455D.toInt()
                placing -> 0x1734D399
                else -> 0x06FFFFFF
            }
            val edge = when {
                pointed -> 0xFF7AF7BF.toInt()
                current -> d.theme.accentLight
                b != null -> 0x9997ACCC.toInt()
                placing -> 0x8834D399.toInt()
                else -> 0x33FFFFFF
            }
            val opacity = if (lifted) 0.4f else 1f
            val cx = spot.x
            val cy = spot.y
            SoulPanel.draw(g, cx, cy, cx + SIZE, cy + SIZE, SPOT_RADIUS, d.color(fill, opacity), d.color(edge, opacity), scissor = clip)
            if (b != null && !lifted) {
                g.fakeItem(InventoryButtonIcons.stack(b), cx + 1, cy + 1)
            } else if (moving && focused && b == null) {
                KitIcons.draw(g, KitIcons["plus"], cx + 3f, cy + 3f, 12f, d.color(Tokens.State.OK), scissor = clip)
            }
            if (focused) SoulPanel.draw(g, cx, cy, cx + SIZE, cy + SIZE, SPOT_RADIUS, 0, d.color(-1), 1.5f, scissor = clip)
        }
        pose.popMatrix()

        if (mc.player != null) {
            // The player pass ignores the pose, including the host's fit-to-window scale.
            pose.pushMatrix()
            pose.identity()
            val gx = ((ox + invX * k) * f + offsetX).roundToInt()
            val gy = ((oy + invY * k) * f + offsetY).roundToInt()
            InventoryPreview.drawPlayer(g, gx, gy, (px * f + offsetX).roundToInt(), (py * f + offsetY).roundToInt(), k * f)
            pose.popMatrix()
        }
        if (drag != null && hasPointer) {
            val gx = (pvx - drag.grabX).roundToInt()
            val gy = (pvy - drag.grabY).roundToInt()
            pose.pushMatrix()
            pose.translate(ox, oy)
            pose.scale(k, k)
            SoulPanel.draw(g, gx, gy, gx + SIZE, gy + SIZE, SPOT_RADIUS, d.color(0xFF164A49.toInt()), d.color(0xFF78F3BA.toInt()), scissor = clip)
            g.fakeItem(InventoryButtonIcons.stack(drag.button), gx + 1, gy + 1)
            pose.popMatrix()
        }
        g.scissorStack.pop()

        if (s.tray.open && !moving) {
            if (hiddenLayout !== layout) {
                hiddenLayout = layout
                hidden.clear()
                for (i in buttons.indices) if (layout.isHidden(buttons[i].spot)) hidden.add(HiddenButtonsTray.Entry(i, buttons[i]))
            }
            s.tray.draw(g, hidden, s.guiScale(), x, x + w, y + 4, y + h - 4,
                if (hasPointer) px.roundToInt() else -10000, if (hasPointer) py.roundToInt() else -10000, selected)
        }

        if (!placing && !gestureActive && over != null) {
            occupied[over.id]?.let { b ->
                g.setComponentTooltipForNextFrame(mc.font, InventoryButtonPainter.tooltip(b),
                    (px * f + offsetX).roundToInt(), (py * f + offsetY).roundToInt())
            }
        }
    }

    override fun key(key: Int, modifiers: Int): Boolean {
        if (key == Keys.ESCAPE && cancelDrag()) return true
        val direction = when (key) {
            Keys.LEFT -> Direction.LEFT
            Keys.RIGHT -> Direction.RIGHT
            Keys.UP -> Direction.UP
            Keys.DOWN -> Direction.DOWN
            else -> null
        }
        if (direction == null && key != Keys.ENTER && key != Keys.KP_ENTER && key != Keys.SPACE) return false
        if (gestureActive) return true
        val layout = s.spots()
        val selected = s.buttons.getOrNull(s.selectedIndex())?.spot ?: s.selectedSpot()
        tree?.let { if (!it.focusVisible) it.setFocus(this, true) }
        val current = cursor(layout, selected) ?: return true
        if (direction != null) {
            layout.adjacent(current, direction)?.let { input.cursor = it.id }
        } else {
            activateSpot(current.id)
        }
        return true
    }

    private fun activateSpot(id: String) {
        input.cursor = id
        if (s.moving.peek()) {
            s.place(id)
        } else {
            val i = buttonIndex(id)
            if (i >= 0) s.select(i) else s.selectSpot(id)
        }
    }

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        if (button != Keys.MOUSE_LEFT) return false
        val moving = s.moving.peek()
        if (!moving && s.tray.open && s.tray.click(px.roundToInt(), py.roundToInt())) {
            val index = s.tray.dragged
            val b = s.buttons.getOrNull(index)
            input.gesture = if (b == null) Press.TrayChrome else Press.Button(index, b, true, px, py, SIZE / 2f, SIZE / 2f)
            return true
        }

        val vx = vx(px)
        val vy = vy(py)
        val spot = s.spots().spotAt(vx, vy)
        if (spot != null) {
            val i = if (moving) -1 else buttonIndex(spot.id)
            val b = s.buttons.getOrNull(i)
            input.gesture = if (b == null) {
                Press.Spot(spot.id)
            } else {
                if (i != s.selectedIndex()) s.select(i)
                input.cursor = spot.id
                Press.Button(i, b, false, px, py, (vx - spot.x).toFloat(), (vy - spot.y).toFloat())
            }
        } else if (!moving) {
            val slot = if (s.selectedIndex() >= 0) slotAt(vx, vy) else null
            input.gesture = if (slot != null) Press.Item(slot) else Press.Blank
        }
        return true
    }

    override fun pointerDrag(px: Float, py: Float) {
        val drag = input.gesture as? Press.Button ?: return
        if (!drag.lifted && drag.crossedThreshold(px, py)) {
            drag.lifted = true
            s.dragging.value = true
        }
    }

    internal fun cancelDrag(): Boolean {
        if (!gestureActive) return false
        if (tree != null) input.gesture = null
        s.tray.release()
        if (s.dragging.peek()) s.dragging.value = false
        return true
    }

    private fun dropSpot(layout: Layout, drag: Press.Button, vx: Double, vy: Double): Spot? =
        layout.spotAt(vx - drag.grabX + SIZE / 2.0, vy - drag.grabY + SIZE / 2.0)
            ?.takeIf { (!drag.fromTray && layout.at(drag.button.spot) != null) || s.free(it.id) }

    override fun pointerUp(px: Float, py: Float) {
        val press = input.gesture
        cancelDrag()
        if (press == null || !state.focused || !Minecraft.getInstance().isWindowActive) return
        val vx = vx(px)
        val vy = vy(py)
        val layout = s.spots()
        when (press) {
            is Press.Button -> {
                if (s.buttons.getOrNull(press.index) !== press.button) return
                if (!press.lifted && !press.crossedThreshold(px, py)) {
                    if (press.fromTray) s.select(press.index)
                    return
                }
                if (s.trashNode?.contains(px, py) == true) {
                    s.delete(press.index)
                    return
                }
                val spot = dropSpot(layout, press, vx, vy) ?: return
                s.moveTo(press.index, spot.id)
                if (press.fromTray) s.select(press.index)
            }
            is Press.Spot -> if (layout.spotAt(vx, vy)?.id == press.id) activateSpot(press.id)
            is Press.Item -> if (slotAt(vx, vy) === press.slot) s.updateSelected { InventoryButtonIcons.capture(this, press.slot.item) }
            Press.Blank -> if (contains(px, py) && layout.spotAt(vx, vy) == null && !s.moving.peek()) s.selectSpot(null)
            Press.TrayChrome -> Unit
        }
    }

    private companion object {
        const val DRAG = 3f
        const val STAGE_PAD = 47
        const val SPOT_RADIUS = 3f
    }
}
