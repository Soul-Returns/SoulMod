package com.soulreturns.features.storage

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Sizes of the storage overlay (spec `mocks/storage/`): one glass window holding the page wall, the inventory card
 * centered under it with the settings cog on its left and the search on its right. Chrome is in Soul px; slot cells
 * stay 18 Minecraft GUI px ([slot] = 18 / factor Soul px, factor = Soul scale / GUI scale), so items keep their
 * vanilla size at every Soul scale. The tree lays the parts out at these sizes; this object is the arithmetic.
 */
internal object StorageOverlayLayout {
    /** Px kept free along the screen's edges. */
    const val MARGIN = 12
    /** Between the window and the dock, and between the dock's parts. */
    const val GROUP_GAP = 12
    const val CARD_GAP = 10
    const val CARD_PAD_X = 10
    const val CARD_PAD_Y = 8
    /** A card header (names on): 22 px row plus 6 px to the grid. */
    const val HEADER = 28
    /** The window's padding around the wall's scroll box. */
    const val WINDOW_PAD_LEFT = 8
    const val WINDOW_PAD_TOP = 10
    const val WINDOW_PAD_RIGHT = 2
    const val WINDOW_PAD_BOTTOM = 10
    /** The wall's padding inside its scroll box, so a card's ring and glow are not cut at the edges. */
    const val WALL_PAD_LEFT = 6
    const val WALL_PAD_TOP = 2
    const val WALL_PAD_BOTTOM = 4
    /** Room right of the cards inside the wall for its scrollbar, so it never covers a card. */
    const val SCROLL_GUTTER = 12
    /** Inner padding of the inventory card. */
    const val INVENTORY_PAD = 10
    const val SEARCH_WIDTH = 252
    /** Rows a card without known contents (not viewed yet, empty or locked slot) is tall. */
    const val PLACEHOLDER_ROWS = 5
    /** Wall height while there is nothing to show. */
    const val EMPTY_WALL = 110
    /** Vanilla GUI px kept free at the bottom so overlays such as REI's search bar never cover the inventory card. */
    const val BOTTOM_RESERVE_GUI = 24

    data class Rect(val x: Int, val y: Int, val width: Int, val height: Int) {
        val right get() = x + width
        val bottom get() = y + height
        fun contains(px: Double, py: Double) = px >= x && px < right && py >= y && py < bottom
    }

    data class Cell(val x: Float, val y: Float, val width: Float, val height: Float) {
        val right get() = x + width
        val bottom get() = y + height
        fun contains(px: Double, py: Double) = px >= x && px < right && py >= y && py < bottom
    }

    /**
     * What the tree is sized from: [columns] of [cardWidth] cards, the [window] box ([wallHeight] is the scroll view
     * inside it), the dock row of [dockWidth] with [flank] px on each side of the [inventoryWidth] card, and [top], the
     * window's top edge.
     */
    data class Frame(
        val columns: Int,
        val slot: Float,
        val cardWidth: Int,
        val window: Rect,
        val wallHeight: Int,
        val dockWidth: Int,
        val dockHeight: Int,
        val inventoryWidth: Int,
        val flank: Int,
        val top: Int,
    )

    fun slot(factor: Float) = 18f / factor
    fun gridWidth(slot: Float) = ceil(slot * 9).toInt()
    fun gridHeight(rows: Int, slot: Float) = ceil(rows * slot).toInt()
    fun cardWidth(slot: Float) = gridWidth(slot) + CARD_PAD_X * 2
    fun inventoryGridHeight(slot: Float) = ceil(slot * 4 + hotbarGap(slot)).toInt()
    /** The space above the hotbar row (3 GUI px). */
    fun hotbarGap(slot: Float) = slot / 6

    /** A card for [rows] of slots (null: a placeholder), with or without its name header. */
    fun cardHeight(rows: Int?, names: Boolean, slot: Float) =
        CARD_PAD_Y * 2 + (if (names) HEADER else 0) + gridHeight(rows ?: PLACEHOLDER_ROWS, slot)

    fun windowWidth(columns: Int, slot: Float) = WINDOW_PAD_LEFT + WALL_PAD_LEFT + columns * cardWidth(slot) +
        (columns - 1) * CARD_GAP + SCROLL_GUTTER + WINDOW_PAD_RIGHT

    /** The configured [requested] columns (1–6), fewer only when the window would not fit [screenWidth]. */
    fun columnsFor(screenWidth: Int, requested: Int, slot: Float): Int {
        var columns = requested.coerceIn(1, 6)
        while (columns > 1 && windowWidth(columns, slot) > screenWidth - MARGIN * 2) columns--
        return columns
    }

    /** The cards' height for cards of [heights] (in wall order) in [columns]: rows as tall as their tallest card. */
    fun wallHeight(heights: IntArray, columns: Int): Int {
        if (heights.isEmpty()) return EMPTY_WALL
        var total = 0
        var i = 0
        while (i < heights.size) {
            var tallest = 0
            for (j in i until min(heights.size, i + columns)) tallest = max(tallest, heights[j])
            total += tallest + if (i > 0) CARD_GAP else 0
            i += columns
        }
        return total
    }

    /**
     * The overlay on a [width] x [height] Soul px screen at [factor]. [content] is the cards' height without a search
     * ([wallHeight] of the pages shown with no query), so a search never makes the window shorter; capped by the screen.
     */
    fun frame(width: Int, height: Int, requestedColumns: Int, factor: Float, content: Int): Frame {
        val slot = slot(factor)
        val columns = columnsFor(width, requestedColumns, slot)
        val windowWidth = windowWidth(columns, slot)
        val inventoryWidth = gridWidth(slot) + INVENTORY_PAD * 2
        val dockHeight = inventoryGridHeight(slot) + INVENTORY_PAD * 2
        val reserve = ceil(BOTTOM_RESERVE_GUI / factor).toInt()
        val available = height - reserve - MARGIN * 2
        val wallRoom = available - GROUP_GAP - dockHeight - WINDOW_PAD_TOP - WINDOW_PAD_BOTTOM
        val wall = min(content + WALL_PAD_TOP + WALL_PAD_BOTTOM, max(0, wallRoom))
        val windowHeight = WINDOW_PAD_TOP + wall + WINDOW_PAD_BOTTOM
        val group = windowHeight + GROUP_GAP + dockHeight
        val top = max(MARGIN, (height - reserve - group) / 2)
        // The dock is as wide as the window, wider when a narrow window leaves no room for the search beside the inventory.
        val wanted = max(windowWidth, inventoryWidth + (GROUP_GAP + SEARCH_WIDTH) * 2)
        val dockWidth = max(inventoryWidth, min(wanted, width - MARGIN * 2))
        val flank = max(0, (dockWidth - inventoryWidth - GROUP_GAP * 2) / 2)
        val window = Rect((width - windowWidth) / 2, top, windowWidth, windowHeight)
        return Frame(columns, slot, cardWidth(slot), window, wall, dockWidth, dockHeight, inventoryWidth, flank, top)
    }

    /** Slot [index] of a 9-wide grid whose top-left is at ([x], [y]). */
    fun cell(x: Float, y: Float, index: Int, slot: Float) = Cell(x + index % 9 * slot, y + index / 9 * slot, slot, slot)

    /** Player inventory slot [index] (0–26 main, 27–35 hotbar) of the grid at ([x], [y]): the hotbar sits a gap lower. */
    fun playerCell(x: Float, y: Float, index: Int, slot: Float) =
        Cell(x + index % 9 * slot, y + index / 9 * slot + if (index >= 27) hotbarGap(slot) else 0f, slot, slot)
}
