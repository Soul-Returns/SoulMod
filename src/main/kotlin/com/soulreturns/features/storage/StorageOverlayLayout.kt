package com.soulreturns.features.storage

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Fits the wall and dock in Soul px without changing the 18-GUI-px slot pitch. */
internal object StorageOverlayLayout {
    /** Px kept free along the screen's edges. */
    const val MARGIN = 12
    /** Between the window and the dock, and between the dock's parts. */
    const val GROUP_GAP = 12
    const val CARD_GAP = 10
    const val CARD_PAD_X = 10
    const val CARD_PAD_Y = 8
    const val HEADER_ROW = 22
    const val HEADER_GAP = 6
    const val CONTROLS_GAP = 6
    const val TOOLS_WIDTH = 138
    const val SEARCH_HEIGHT = 32
    const val SEARCH_SUMMARY_HEIGHT = 20
    const val INLINE_SEARCH_WIDTH = 212
    const val NOTE_HEIGHT = 42
    private const val MIN_SEARCH_WIDTH = 156
    private const val MIN_DOCK_WIDTH = TOOLS_WIDTH + GROUP_GAP + MIN_SEARCH_WIDTH
    private const val MIN_WALL_HEIGHT = 48
    private const val COG_HEIGHT = 34
    private const val STORAGE_GRID_GUI = 162
    private const val INVENTORY_GRID_GUI = 75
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
        val searchWidth: Int,
        val statusHeight: Int,
        val beside: Boolean,
        val top: Int,
    )

    fun slot(factor: Float) = 18f / factor
    fun gridWidth(slot: Float) = ceil(slot * 9).toInt()
    fun gridHeight(rows: Int, slot: Float) = ceil(rows * slot).toInt()
    fun cardWidth(slot: Float) = gridWidth(slot) + CARD_PAD_X * 2
    fun inventoryGridHeight(slot: Float) = ceil(slot * 4 + hotbarGap(slot)).toInt()
    /** The space above the hotbar row (3 GUI px). */
    fun hotbarGap(slot: Float) = slot / 6

    fun headerWraps(slot: Float) = gridWidth(slot) < 198

    /** A card for [rows] of slots (null: a placeholder), with or without its name header. */
    fun cardHeight(rows: Int?, names: Boolean, slot: Float) =
        CARD_PAD_Y * 2 + (if (names) HEADER_ROW * (if (headerWraps(slot)) 2 else 1) + HEADER_GAP else 0) +
            gridHeight(rows ?: PLACEHOLDER_ROWS, slot)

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

    /** Caps chrome scale only. The inventory and REI reserve keep their vanilla GUI-pixel sizes. */
    fun fitFactor(guiWidth: Int, guiHeight: Int, desired: Float): Float {
        val wallChrome = windowWidth(1, 0f) + MARGIN * 2
        val widthLimit = minOf(guiWidth.toFloat() / (MIN_DOCK_WIDTH + MARGIN * 2),
            (guiWidth - STORAGE_GRID_GUI - 1f) / wallChrome)
        val widthFit = minOf(desired, widthLimit).coerceAtLeast(0.1f)
        val width = (guiWidth / widthFit).toInt()
        val inventoryWidth = gridWidth(slot(widthFit)) + 2 * INVENTORY_PAD
        val beside = (width - 2 * MARGIN - inventoryWidth - 2 * GROUP_GAP) / 2 >= MIN_SEARCH_WIDTH
        val controlsChrome = if (beside) 0 else SEARCH_HEIGHT + SEARCH_SUMMARY_HEIGHT + CONTROLS_GAP * 2 + NOTE_HEIGHT
        val heightChrome = MARGIN * 2 + GROUP_GAP + WINDOW_PAD_TOP + WINDOW_PAD_BOTTOM +
            INVENTORY_PAD * 2 + MIN_WALL_HEIGHT + controlsChrome
        val heightLimit = (guiHeight - INVENTORY_GRID_GUI - BOTTOM_RESERVE_GUI - 2f) / heightChrome
        return minOf(widthFit, heightLimit).coerceAtLeast(0.1f)
    }

    /** [content] is the wall before hiding misses; a search does not shrink the window. */
    fun frame(width: Int, height: Int, requestedColumns: Int, factor: Float, content: Int, marked: Boolean = false): Frame {
        val slot = slot(factor)
        val columns = columnsFor(width, requestedColumns, slot)
        val windowWidth = windowWidth(columns, slot)
        val inventoryWidth = gridWidth(slot) + INVENTORY_PAD * 2
        val inventoryHeight = inventoryGridHeight(slot) + INVENTORY_PAD * 2
        val wanted = max(windowWidth, inventoryWidth + (GROUP_GAP + SEARCH_WIDTH) * 2)
        val dockWidth = max(inventoryWidth, min(wanted, width - MARGIN * 2))
        val flank = max(0, (dockWidth - inventoryWidth - GROUP_GAP * 2) / 2)
        val beside = flank >= MIN_SEARCH_WIDTH
        val searchWidth = min(SEARCH_WIDTH, if (beside) flank else max(0, dockWidth - TOOLS_WIDTH - GROUP_GAP))
        val searchHeight = SEARCH_HEIGHT + if (searchWidth < INLINE_SEARCH_WIDTH) SEARCH_SUMMARY_HEIGHT else 0

        val reserve = ceil(BOTTOM_RESERVE_GUI / factor).toInt()
        val available = height - reserve - MARGIN * 2
        val windowPads = WINDOW_PAD_TOP + WINDOW_PAD_BOTTOM
        val dockRoom = available - GROUP_GAP - windowPads - min(content + WALL_PAD_TOP + WALL_PAD_BOTTOM, MIN_WALL_HEIGHT)
        val controlsRoom = dockRoom - if (beside) 0 else inventoryHeight + CONTROLS_GAP
        // Refusing a page switch must not move either grid while a stack is on the cursor.
        val status = NOTE_HEIGHT + if (marked) CONTROLS_GAP + 76 else 0
        val statusHeight = min(status, max(0, controlsRoom - searchHeight - CONTROLS_GAP))
        val controlsHeight = max(COG_HEIGHT, searchHeight + if (statusHeight > 0) CONTROLS_GAP + statusHeight else 0)
        val dockHeight = if (beside) max(inventoryHeight, controlsHeight) else controlsHeight + CONTROLS_GAP + inventoryHeight
        val wallRoom = available - GROUP_GAP - dockHeight - windowPads
        val wall = min(content + WALL_PAD_TOP + WALL_PAD_BOTTOM, max(0, wallRoom))
        val windowHeight = windowPads + wall
        val group = windowHeight + GROUP_GAP + dockHeight
        val top = max(MARGIN, (height - reserve - group) / 2)
        val window = Rect((width - windowWidth) / 2, top, windowWidth, windowHeight)
        return Frame(columns, slot, cardWidth(slot), window, wall, dockWidth, dockHeight, inventoryWidth, flank, searchWidth, statusHeight, beside, top)
    }

    /** Slot [index] of a 9-wide grid whose top-left is at ([x], [y]). */
    fun cell(x: Float, y: Float, index: Int, slot: Float) = Cell(x + index % 9 * slot, y + index / 9 * slot, slot, slot)

    fun gridIndex(x: Float, y: Float, px: Double, py: Double, rows: Int, slot: Float): Int? {
        if (px < x || px >= x + slot * 9 || py < y || py >= y + slot * rows) return null
        return ((py - y) / slot).toInt() * 9 + ((px - x) / slot).toInt()
    }

    fun playerIndex(x: Float, y: Float, px: Double, py: Double, slot: Float): Int? =
        gridIndex(x, y, px, py, 3, slot) ?: gridIndex(x, hotbarTop(y, slot), px, py, 1, slot)?.plus(27)

    private fun hotbarTop(y: Float, slot: Float) = y + slot * 3 + hotbarGap(slot)

    /** Leave outside-drop and quick-craft sentinel indices to vanilla. */
    fun allowsNativeSlot(index: Int) = index !in 0..8

    /** Player inventory slot [index] (0–26 main, 27–35 hotbar) of the grid at ([x], [y]): the hotbar sits a gap lower. */
    fun playerCell(x: Float, y: Float, index: Int, slot: Float) =
        if (index >= 27) cell(x, hotbarTop(y, slot), index - 27, slot) else cell(x, y, index, slot)
}
