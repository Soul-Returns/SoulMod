package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack

/** How an [ItemSlot]'s corner mark looks. */
public enum class SlotMark {
    /** A small dot. */
    DOT,

    /** A round badge with a check. */
    CHECK,
}

/**
 * An inventory slot: [stack] drawn crisp at the slot's size (through SoulKit's [com.soulreturns.soulkit.item.CrispItems]
 * path), its durability bar and cooldown, the count at the bottom right in SoulKit's font, on a dark inset that lights
 * up on hover. Hovering shows Minecraft's own item tooltip (keyboard focus shows it too); [markTint] adds a tinted
 * [mark] in the top-right corner and a ring. The [selected] outline is independent of the mark and keyboard focus.
 * A click (or Enter/Space) runs [onClick] when set.
 *
 * The slot surface, count and mark use idle replay; the item and vanilla decorations deliberately extract afresh.
 * In Minecraft 26.2, `GuiGraphicsExtractor.item(LivingEntity, Level, ItemStack, int, int, int)` creates a
 * `TrackingItemStackRenderState`, calls `ItemModelResolver.updateForTopItem` with the current level/owner, then
 * submits a `GuiItemRenderState` through `GuiRenderState.addItem` (not `addGuiElement`). `updateForTopItem` clears
 * and resolves the model's layers on each call: model selection can depend on world time, compass target, item use
 * and other live properties even when the stack, pose and SoulKit draw version did not change. Retaining those
 * layers would freeze that selection; caching the later atlas blit would additionally retain a recycled atlas slot.
 * `ItemStackRenderState.isAnimated` is not a model-dependency flag (foil/material/special rendering sets it), so it
 * cannot establish that an arbitrary resource-pack or mod's item model is static. A static-only optimization would
 * need a trustworthy dependency contract; generic node replay cannot safely provide it.
 *
 * Evidence: `javap -p -c` on those classes in the 26.2 merged jar, plus `GuiRenderer.prepareItemElements` and
 * `submitBlitFromItemAtlas` (item identity → atlas slot → blit), and `CuboidItemModelWrapper.update` (`setAnimated`
 * for foil/material flags). Resource reload invalidation alone does not address these per-frame dependencies.
 */
public class ItemSlot(
    /** The item (an empty stack draws an empty slot). */
    public val stack: ItemStack,
    /** The slot's side in px; the item is 16 px at 24. */
    public val size: Int,
    /** The corner mark's tint, or 0 for none. */
    public val markTint: Int,
    /** The corner mark's look. */
    public val mark: SlotMark,
) : Node() {
    private val countText: String? = if (stack.count > 1) stack.count.toString() else null

    /** Outlines this slot as the current selection, independently of its corner mark and keyboard focus. */
    public var selected: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            drawVersion++
        }

    internal var gridIndex: Int = -1

    override val radius: Float get() = Tokens.Radius.ROW

    override val hoverable: Boolean get() = true

    override val focusable: Boolean get() = enabled

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(size, size)

    override fun drawScale(now: Long): Float = if (enabled) 1f - 0.04f * state.press.value(now) else 1f

    private val itemSize: Int get() = if (size >= 20) size - 8 else size - 4

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val hv = if (enabled) state.hover.value(d.now) else 0f
        val x1 = x + w
        val y1 = y + h
        val marked = markTint != 0
        val ring = if (marked) d.color(markTint, 0.55f) else Lerp.color(t.borderControl, d.color(t.accent, 0.6f), hv)
        d.panel(x, y, x1, y1, radius, Lerp.color(t.surfaceField, t.surfaceControlHover, hv), ring)
        if (selected) {
            val inset = 1
            d.panel(x + inset, y + inset, x1 - inset, y1 - inset, SoulPanel.inner(radius, inset.toFloat()), 0, t.accentLight, 2f)
        }
    }

    override fun drawChildren(d: KitDraw) {
        // Model selection and vanilla cooldown decorations read live game state; see the class KDoc.
        if (stack.isEmpty || d.alpha < 0.35f) return
        val g = d.g
        val scissor = d.scissor
        if (scissor != null) g.scissorStack.push(scissor)
        val s = itemSize
        val pose = g.pose()
        pose.pushMatrix()
        pose.translate(x + (w - s) / 2f, y + (h - s) / 2f)
        pose.scale(s / 16f, s / 16f)
        g.item(stack, 0, 0)
        g.itemDecorations(Minecraft.getInstance().font, stack, 0, 0, "")
        pose.popMatrix()
        if (scissor != null) g.scissorStack.pop()
        tooltip(d)
    }

    private fun tooltip(d: KitDraw) {
        if (tree?.ownsNativeTooltip(this) != true) return
        val pointer = state.hovered && d.hasPointer
        val px = if (pointer) d.pointerX else (x + w).toFloat()
        val py = if (pointer) d.pointerY else (y + h).toFloat()
        // Vanilla draws the tooltip after the screen, in GUI coordinates: carry the point through the current pose.
        val m = d.g.pose()
        val gx = m.m00() * px + m.m10() * py + m.m20()
        val gy = m.m01() * px + m.m11() * py + m.m21()
        d.g.setTooltipForNextFrame(Minecraft.getInstance().font, stack, gx.toInt(), gy.toInt())
    }

    override fun drawOver(d: KitDraw) {
        val count = countText
        if (count != null && !stack.isEmpty) {
            val tw = d.textWidth(count, COUNT)
            val tx = x + w - 2.5f - tw
            val ty = y + h - lineHeightOf(COUNT) - 0.5f
            d.text(count, tx + 0.75f, ty + 0.75f, COUNT, COUNT_SHADOW)
            d.text(count, tx, ty, COUNT, d.theme.textStrong)
        }
        if (markTint == 0) return
        val x1 = x + w
        if (mark == SlotMark.DOT) {
            val r = 5
            d.panel(x1 - r - 3, y + 2, x1 - 2, y + r + 3, SoulPanel.PILL, d.theme.borderRingSeparator)
            d.panel(x1 - r - 2, y + 3, x1 - 3, y + r + 2, SoulPanel.PILL, markTint)
        } else {
            val b = 10
            val bx = x1 - b + 2
            val by = y - 2
            d.panel(bx - 1, by - 1, bx + b + 1, by + b + 1, SoulPanel.PILL, d.theme.borderRingSeparator)
            d.panel(bx, by, bx + b, by + b, SoulPanel.PILL, markTint)
            d.icon(KitIcons["check"], bx + 1.5f, by + 1.5f, b - 3f, d.theme.textOnBadge, 2.6f)
        }
    }

    override fun key(key: Int, modifiers: Int): Boolean {
        if (gridIndex < 0) return false
        val grid = parent as? Grid ?: return false
        val step: Int
        var next: Int
        when (key) {
            Keys.LEFT, Keys.RIGHT, Keys.UP, Keys.DOWN -> {
                step = when (key) {
                    Keys.LEFT -> -1
                    Keys.RIGHT -> 1
                    Keys.UP -> -grid.columns.size
                    else -> grid.columns.size
                }
                next = gridIndex + step
            }
            Keys.HOME -> {
                step = 1
                next = 0
            }
            Keys.END -> {
                step = -1
                next = grid.children.lastIndex
            }
            else -> return false
        }
        val slots = grid.children
        while (next in slots.indices) {
            val target = slots[next]
            if (target.focusable && target.forced == null) {
                tree?.setFocus(target, visible = true)
                break
            }
            next += step
        }
        return true
    }

    override fun narration(): String {
        val name = label ?: if (stack.isEmpty) "Empty slot" else {
            val item = stack.hoverName.string
            if (countText != null) "$countText $item" else item
        }
        val marked = if (markTint != 0) ", marked" else ""
        val selection = if (selected) ", selected" else ""
        return name + marked + selection
    }

    private companion object {
        val COUNT = TypeStyle(9.5f, 600, 0f, false, 11f)
        const val COUNT_SHADOW = 0xC0000000.toInt()
    }
}

/**
 * An inventory slot of [size] px holding [stack], with Minecraft's tooltip on hover, an optional corner mark in
 * [markTint] and an optional click action.
 */
public fun KitBuilder.itemSlot(
    stack: ItemStack,
    size: Int = 24,
    markTint: Int = 0,
    mark: SlotMark = SlotMark.CHECK,
    onClick: (() -> Unit)? = null,
): ItemSlot = add(ItemSlot(stack, size, markTint, mark).also { it.onClick = onClick })

/** An [itemGrid] with no selection outline. */
public fun KitBuilder.itemGrid(
    stacks: List<ItemStack>,
    columns: Int,
    slotSize: Int = 24,
    gap: Int = 2,
    mark: SlotMark = SlotMark.CHECK,
    markOf: (Int) -> Int = { 0 },
    onClick: ((Int) -> Unit)? = null,
): Grid = itemGrid(stacks, columns, slotSize, gap, mark, markOf, selectedIndex = -1, onClick = onClick)

/**
 * [stacks] in rows of [columns] slots, [gap] px apart. [selectedIndex] outlines one slot (-1 for none), independently
 * of the mark tint from [markOf] (0 for none). Left/Right move in slot order, Up/Down in the same column, and Home/End
 * to the first/last slot. These keys move focus only; clicking or pressing Enter/Space runs [onClick] with the index.
 */
public fun KitBuilder.itemGrid(
    stacks: List<ItemStack>,
    columns: Int,
    slotSize: Int = 24,
    gap: Int = 2,
    mark: SlotMark = SlotMark.CHECK,
    markOf: (Int) -> Int = { 0 },
    selectedIndex: Int,
    onClick: ((Int) -> Unit)? = null,
): Grid = grid(Track.repeat(columns.coerceAtLeast(1), Track.px(slotSize)), gap = gap) {
    for (i in stacks.indices) {
        itemSlot(stacks[i], slotSize, markOf(i), mark, onClick?.let { action -> { action(i) } }).key("slot$i").apply {
            gridIndex = i
            selected = i == selectedIndex
        }
    }
}
