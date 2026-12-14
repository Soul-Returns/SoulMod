package com.soulreturns.features.inventorybuttons

import com.soulreturns.features.inventory.EquipmentDisplay
import com.soulreturns.features.inventory.InventoryPreview
import com.soulreturns.features.inventorybuttons.InventoryButtonSpots.FRAME_HEIGHT
import com.soulreturns.features.inventorybuttons.InventoryButtonSpots.FRAME_WIDTH
import com.soulreturns.features.inventorybuttons.InventoryButtonSpots.SIZE
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.clipBox
import net.minecraft.client.Minecraft
import net.minecraft.world.inventory.Slot
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The editor's middle: the real screen at the current GUI scale (the player inventory as it looks, every free spot,
 * the set's buttons, the player model), zoomed to the inventory with both rings or to the whole screen. Click a button
 * to select it (drag it after 3 px onto another spot, swapping with a button there, or onto the trash), click a free
 * spot to add a button there, click an inventory item with a button selected to copy its look. Hosts the
 * [HiddenButtonsTray] over the picture.
 */
internal class ButtonsPreview(private val s: InventoryButtonsScreen) : Node() {
    // The picture's transform: virtual GUI px (vx, vy) sit at (ox + vx * k, oy + vy * k) in tree px.
    private var ox = 0f
    private var oy = 0f
    private var k = 1f

    // A press on a button arms a drag; past DRAG px it lifts.
    private var armed = -1
    private var lifted = false
    private var fromTray = false
    private var pressX = 0f
    private var pressY = 0f
    private var grabX = 0f
    private var grabY = 0f

    init {
        label = "Inventory preview"
    }

    override val hoverable: Boolean get() = true

    override val pressable: Boolean get() = true

    override val focusable: Boolean get() = false

    override val radius: Float get() = Tokens.Radius.TILE

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(240, 200)

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = 240

    override fun dynamic(now: Long): Boolean = true

    private fun vx(px: Float): Double = ((px - ox) / k).toDouble()

    private fun vy(py: Float): Double = ((py - oy) / k).toDouble()

    private fun buttonAt(layout: InventoryButtonSpots.Layout, vx: Double, vy: Double): Int {
        val buttons = s.buttons
        for (i in buttons.lastIndex downTo 0) if (layout.at(buttons[i].spot)?.contains(vx, vy) == true) return i
        return -1
    }

    private fun shown(spot: InventoryButtonSpots.Spot): Boolean = s.wholeScreen.peek() || spot.ring > 0

    private fun slotAt(vx: Double, vy: Double): Slot? {
        val rx = vx - s.invX
        val ry = vy - s.invY
        return Minecraft.getInstance().player?.inventoryMenu?.slots?.firstOrNull { !it.item.isEmpty && it.isActive && rx >= it.x - 1 && rx < it.x + 17 && ry >= it.y - 1 && ry < it.y + 17 }
    }

    // ---------------------------------------------------------------- drawing

    override fun drawSelf(d: KitDraw) {
        val g = d.g
        val sw = s.width
        val sh = s.height
        val layout = s.spots()
        val buttons = s.buttons
        d.surface(x, y, x + w, y + h, radius, 0x2E000000, 0x0FFFFFFF)

        // The region shown: both rings plus a margin, or the whole screen.
        val whole = s.wholeScreen.peek()
        val pad = 47
        val rx0 = if (whole) 0 else (s.invX - pad).coerceAtLeast(0)
        val ry0 = if (whole) 0 else (s.invY - pad).coerceAtLeast(0)
        val rx1 = if (whole) sw else (s.invX + FRAME_WIDTH + pad).coerceAtMost(sw)
        val ry1 = if (whole) sh else (s.invY + FRAME_HEIGHT + pad).coerceAtMost(sh)
        val fit = minOf((w - 20f) / (rx1 - rx0), (h - 20f) / (ry1 - ry0))
        // At 1x and up (in the game's own GUI px) the zoom snaps to half steps, which keeps the pixel art crisp.
        val f = SoulUi.factor()
        val v = fit * f
        k = if (v >= 1f) floor(v * 2f) / 2f / f else fit.coerceAtLeast(0.05f)
        val pw = ((rx1 - rx0) * k).roundToInt()
        val ph = ((ry1 - ry0) * k).roundToInt()
        val bx = x + (w - pw) / 2
        val by = y + (h - ph) / 2
        ox = bx - rx0 * k
        oy = by - ry0 * k
        d.panel(bx, by, bx + pw, by + ph, 8f, 0x66202631, 0x14FFFFFF)

        val pointer = if (d.hasPointer && (state.hovered || armed >= 0 || s.tray.busy)) d.pointerX to d.pointerY else null
        val pvx = pointer?.let { vx(it.first) } ?: -1e9
        val pvy = pointer?.let { vy(it.second) } ?: -1e9
        val moving = if (lifted && !fromTray) armed else -1
        val placing = lifted
        val hover = if (pointer != null && !placing && !s.tray.busy) buttonAt(layout, pvx, pvy) else -1
        val selIndex = s.selectedIndex()
        val selSpot = s.selectedSpot()

        val clip = d.clipBox(bx, by, pw, ph) ?: return
        g.scissorStack.push(clip)
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate(ox, oy)
        pose.scale(k, k)
        for (spot in layout.spots) {
            if (!shown(spot)) continue
            val owner = buttons.indexOfFirst { it.spot == spot.id }
            val over = spot.contains(pvx, pvy)
            if (placing && (owner < 0 || owner == moving)) {
                InventoryButtonPainter.spot(g, spot.x, spot.y, if (over) 0x707EE08A else InventoryButtons.DROP_FILL, InventoryButtons.DROP_EDGE)
            } else if (owner < 0) {
                if (spot.id == selSpot) InventoryButtonPainter.spot(g, spot.x, spot.y, 0x5A3B82F6, 0xFF3B82F6.toInt())
                else if (over && hover < 0) InventoryButtonPainter.spot(g, spot.x, spot.y, 0x4034D399, 0xFF34D399.toInt())
                else InventoryButtonPainter.spot(g, spot.x, spot.y, 0x08FFFFFF, if (spot.ring > 0) 0x2EFFFFFF else 0x1CFFFFFF)
            }
        }
        val copyLook = selIndex >= 0 && pointer != null && !placing && hover < 0
        pose.pushMatrix()
        pose.translate(s.invX.toFloat(), s.invY.toFloat())
        val hl = if (copyLook) slotAt(pvx, pvy) else null
        InventoryPreview.drawFrame(g) { it === hl }
        if (EquipmentDisplay.occupiedRect(sw, s.invX, s.invY) != null) EquipmentDisplay.drawBackdrop(g, 0, 0)
        pose.popMatrix()
        for ((i, b) in buttons.withIndex()) {
            if (i == moving) continue
            val spot = layout.at(b.spot) ?: continue
            if (!shown(spot)) continue
            InventoryButtonPainter.draw(g, b, spot.x, spot.y, hover == i, selIndex == i)
        }
        if (moving >= 0 && pointer != null) {
            buttons.getOrNull(moving)?.let { InventoryButtonPainter.draw(g, it, (pvx - grabX).roundToInt(), (pvy - grabY).roundToInt(), false, true, InventoryButtons.DROP_EDGE) }
        }
        val trayButton = if (lifted && fromTray) buttons.getOrNull(armed) else null
        if (trayButton != null && pointer != null) InventoryButtonPainter.draw(g, trayButton, (pvx - SIZE / 2).roundToInt(), (pvy - SIZE / 2).roundToInt(), false, true, InventoryButtons.DROP_EDGE)
        pose.popMatrix()
        // The player model renders through its own picture-in-picture pass in plain GUI px.
        if (Minecraft.getInstance().player != null) {
            pose.pushMatrix()
            pose.identity()
            val gx = ((ox + s.invX * k) * f).roundToInt()
            val gy = ((oy + s.invY * k) * f).roundToInt()
            val mx = (pointer?.first ?: (x + w / 2f)) * f
            val my = (pointer?.second ?: (y + h / 2f)) * f
            InventoryPreview.drawPlayer(g, gx, gy, mx.roundToInt(), my.roundToInt(), k * f)
            pose.popMatrix()
        }
        g.scissorStack.pop()

        // Hidden buttons: the tray over the picture (Soul px, like the tree).
        val hidden = buttons.withIndex().filter { layout.isHidden(it.value.spot) }.map { HiddenButtonsTray.Entry(it.index, it.value) }
        val tmx = pointer?.first?.roundToInt() ?: -10000
        val tmy = pointer?.second?.roundToInt() ?: -10000
        if (s.tray.open) s.tray.draw(g, hidden, s.guiScale(), x, x + w, y + 4, y + h - 4, tmx, tmy, selIndex)

        // A button's own hover text is the in-game item tooltip, so it stays vanilla.
        if (hover >= 0 && armed < 0 && pointer != null) {
            g.setComponentTooltipForNextFrame(Minecraft.getInstance().font, InventoryButtonPainter.tooltip(buttons[hover]), (pointer.first * f).roundToInt(), (pointer.second * f).roundToInt())
        }
    }

    // ---------------------------------------------------------------- input

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        if (button != 0) return false
        pressX = px
        pressY = py
        lifted = false
        if (s.tray.click(px.roundToInt(), py.roundToInt())) {
            fromTray = s.tray.dragged >= 0
            armed = s.tray.dragged
            return true
        }
        val layout = s.spots()
        val vx = vx(px)
        val vy = vy(py)
        val hit = buttonAt(layout, vx, vy)
        if (hit >= 0 && layout.at(s.buttons[hit].spot)?.let { shown(it) } == true) {
            if (hit != s.selectedIndex()) s.select(hit)
            val spot = layout.at(s.buttons[hit].spot)!!
            armed = hit
            fromTray = false
            grabX = (vx - spot.x).toFloat()
            grabY = (vy - spot.y).toFloat()
            return true
        }
        if (s.selectedIndex() >= 0) {
            val slot = slotAt(vx, vy)
            if (slot != null) {
                s.updateSelected { InventoryButtonIcons.capture(this, slot.item) }
                return false
            }
        }
        val spot = layout.spotAt(vx, vy)?.takeIf { shown(it) && s.free(it.id) }
        if (spot != null) s.selectSpot(if (s.selectedSpot() == spot.id) null else spot.id) else s.selectSpot(null)
        return false
    }

    override fun pointerDrag(px: Float, py: Float) {
        if (armed < 0 && !s.tray.busy) return
        if (!lifted && armed >= 0) {
            val dx = px - pressX
            val dy = py - pressY
            if (dx * dx + dy * dy > DRAG * DRAG) {
                lifted = true
                s.dragging.value = true
            }
        }
    }

    override fun pointerUp(px: Float, py: Float) {
        val index = armed
        val wasLifted = lifted
        val tray = fromTray
        armed = -1
        lifted = false
        fromTray = false
        if (s.tray.busy) s.tray.release()
        if (s.dragging.peek()) s.dragging.value = false
        if (index < 0) return
        if (!wasLifted) {
            if (tray) s.select(index)
            return
        }
        val trash = s.trashNode
        if (trash != null && trash.contains(px, py)) {
            s.delete(index)
            return
        }
        val layout = s.spots()
        if (tray) {
            val target = layout.spotAt(vx(px), vy(py))?.takeIf { shown(it) && s.free(it.id) } ?: return
            s.moveTo(index, target.id)
            s.select(index)
        } else {
            val target = layout.spotAt(vx(px) - grabX + SIZE / 2.0, vy(py) - grabY + SIZE / 2.0)?.takeIf { shown(it) } ?: return
            s.moveTo(index, target.id)
        }
    }

    private companion object {
        const val DRAG = 3f
    }
}
