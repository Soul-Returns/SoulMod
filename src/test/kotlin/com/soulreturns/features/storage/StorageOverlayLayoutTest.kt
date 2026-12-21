package com.soulreturns.features.storage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StorageOverlayLayoutTest {
    private val L = StorageOverlayLayout

    @Test
    fun columnsShrinkOnlyWhenTheWindowWouldNotFit() {
        val slot = L.slot(0.5f)
        val three = L.windowWidth(3, slot) + L.MARGIN * 2
        assertEquals(3, L.columnsFor(three, 3, slot))
        assertEquals(2, L.columnsFor(three - 1, 3, slot))
        assertEquals(1, L.columnsFor(100, 6, slot))
        assertEquals(6, L.columnsFor(10_000, 6, slot))
        assertEquals(1, L.columnsFor(10_000, 0, slot))
    }

    @Test
    fun nativeSlotPitchIsIndependentOfSoulScale() {
        for (minecraftScale in 1..4) for (soulScale in listOf(1f, 1.5f, 2f, 3f, 6f)) {
            val slot = L.slot(soulScale / minecraftScale)
            assertEquals(18f * minecraftScale, (L.cell(0f, 0f, 1, slot).x - L.cell(0f, 0f, 0, slot).x) * soulScale, 0.001f)
            assertEquals(18f * minecraftScale, (L.playerCell(0f, 0f, 9, slot).y - L.playerCell(0f, 0f, 0, slot).y) * soulScale, 0.001f)
        }
    }

    @Test
    fun theHotbarSitsAGapBelowTheMainInventory() {
        val slot = 36f
        val last = L.playerCell(0f, 0f, 26, slot)
        val hotbar = L.playerCell(0f, 0f, 27, slot)
        assertEquals(last.bottom + L.hotbarGap(slot), hotbar.y)
        assertTrue(L.playerCell(0f, 0f, 35, slot).bottom <= L.inventoryGridHeight(slot))
    }

    @Test
    fun adjacentCellsHaveExclusivePointerEdges() {
        val first = L.cell(10f, 20f, 0, 36f)
        val next = L.cell(10f, 20f, 1, 36f)
        assertTrue(first.contains(first.x.toDouble(), first.y.toDouble()))
        assertFalse(first.contains(first.right.toDouble(), first.y.toDouble()))
        assertTrue(next.contains(first.right.toDouble(), first.y.toDouble()))
        assertEquals(first.bottom, L.cell(10f, 20f, 9, 36f).y)
    }

    @Test
    fun wallRowsAreAsTallAsTheirTallestCard() {
        assertEquals(L.EMPTY_WALL, L.wallHeight(IntArray(0), 3))
        assertEquals(100 + L.CARD_GAP + 50, L.wallHeight(intArrayOf(80, 100, 60, 50), 3))
        assertEquals(80 + 100 + 60 + 50 + 3 * L.CARD_GAP, L.wallHeight(intArrayOf(80, 100, 60, 50), 1))
    }

    @Test
    fun theWindowIsAsTallAsTheWallWithoutASearchCappedByTheScreen() {
        val short = L.frame(1280, 720, 3, 0.5f, 300)
        assertEquals(300 + L.WALL_PAD_TOP + L.WALL_PAD_BOTTOM, short.wallHeight)
        val tall = L.frame(1280, 720, 3, 0.5f, 5000)
        assertTrue(tall.wallHeight < 5000)
        val reserve = kotlin.math.ceil(L.BOTTOM_RESERVE_GUI / 0.5f).toInt()
        val bottom = tall.top + tall.window.height + L.GROUP_GAP + tall.dockHeight
        assertTrue(bottom <= 720 - reserve - L.MARGIN, "the dock stays above REI's search bar")
        // Short content is centered in the room above the reserve.
        val group = short.window.height + L.GROUP_GAP + short.dockHeight
        assertTrue(kotlin.math.abs(short.top * 2 + group - (720 - reserve)) <= 1)
    }

    @Test
    fun theDockLeavesRoomForTheSearchBesideTheInventory() {
        val wide = L.frame(1280, 720, 1, 0.5f, 300)
        assertEquals(1, wide.columns)
        assertTrue(wide.dockWidth > wide.window.width, "a one-column window still leaves the search its width")
        assertTrue(wide.flank >= L.SEARCH_WIDTH)
        assertEquals(wide.dockWidth, wide.inventoryWidth + 2 * (wide.flank + L.GROUP_GAP) + (wide.dockWidth - wide.inventoryWidth - 2 * L.GROUP_GAP) % 2)
        val narrow = L.frame(640, 360, 3, 0.5f, 300)
        assertTrue(narrow.dockWidth <= 640 - L.MARGIN * 2)
        assertTrue(narrow.window.width <= 640 - L.MARGIN * 2)
        assertTrue(narrow.flank > 0)
        assertTrue(wide.beside)
        assertFalse(narrow.beside)
        assertTrue(narrow.searchWidth >= 156)
    }

    @Test
    fun largeSoulScaleReflowsTheDockAndKeepsTheWallAndHotbarAboveRei() {
        val guiWidth = 320
        val guiHeight = 240
        val factor = L.fitFactor(guiWidth, guiHeight, desired = 6f)
        val frame = L.frame((guiWidth / factor).toInt(), (guiHeight / factor).toInt(), 6, factor, 5000)
        assertFalse(frame.beside)
        assertEquals(1, frame.columns)
        assertEquals(18f, frame.slot * factor, 0.001f)
        assertTrue(frame.wallHeight >= 48)
        assertEquals(L.NOTE_HEIGHT, frame.statusHeight)
        assertTrue((frame.window.bottom + L.GROUP_GAP + frame.dockHeight + L.MARGIN) * factor <= guiHeight - L.BOTTOM_RESERVE_GUI)
        assertTrue(maxOf(frame.window.width, frame.dockWidth) * factor <= guiWidth)
    }

    @Test
    fun aRefusedPageSwitchFitsBelowSearchWithoutDisplacingSlots() {
        val frame = L.frame(599, 336, 3, 1.425f, 600)
        assertTrue(frame.beside)
        assertTrue(frame.searchWidth < L.INLINE_SEARCH_WIDTH)
        val searchAndWarning = L.SEARCH_HEIGHT + L.SEARCH_SUMMARY_HEIGHT + L.CONTROLS_GAP + L.NOTE_HEIGHT
        assertTrue(frame.statusHeight >= L.NOTE_HEIGHT)
        assertTrue(searchAndWarning <= frame.dockHeight)
        assertTrue(frame.window.bottom + L.GROUP_GAP + frame.dockHeight <= 336 - L.MARGIN)
    }

    @Test
    fun hitTestingUsesTheDisplayedHotbarAndLeavesTheGapUntargetable() {
        val slot = L.slot(1.37f)
        val left = 5f
        val top = 7f
        for (index in 0 until 36) {
            val cell = L.playerCell(left, top, index, slot)
            assertEquals(index, L.playerIndex(left, top, cell.x + slot / 2.0, cell.y + slot / 2.0, slot))
        }
        val bar = L.playerCell(left, top, 27, slot)
        assertNull(L.playerIndex(left, top, bar.x.toDouble(), bar.y - slot / 12.0, slot))
        assertEquals(27, L.playerIndex(left, top, bar.x.toDouble(), bar.y.toDouble(), slot))
        assertNull(L.playerIndex(left, top, left - 0.01, bar.y.toDouble(), slot))
    }

    @Test
    fun navigationIndicesNeverReachVanillaButQuickCraftAndDropsDo() {
        assertFalse((0..8).any(L::allowsNativeSlot))
        assertTrue(L.allowsNativeSlot(9))
        assertTrue(L.allowsNativeSlot(-999))
        assertTrue(L.allowsNativeSlot(-1))
    }
}
