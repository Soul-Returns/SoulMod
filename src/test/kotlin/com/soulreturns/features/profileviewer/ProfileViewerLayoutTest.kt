package com.soulreturns.features.profileviewer

import com.soulreturns.features.profileviewer.gui.ProfileViewerLayout as Layout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProfileViewerLayoutTest {
    @Test
    fun `minimum fitted viewport leaves room for two columns and player search`() {
        val card = Layout.card(Layout.MIN_WIDTH, Layout.MIN_HEIGHT)
        assertTrue(card.compact)
        assertTrue(card.bodyWidth >= 450)
        assertTrue(card.h < Layout.MIN_HEIGHT)
        assertTrue(card.searchWidth >= 100)
    }

    @Test
    fun `rail labels and search shortcut expand together without crowding the body`() {
        val narrow = Layout.card(813, 540)
        val wide = Layout.card(814, 540)
        assertTrue(narrow.compact)
        assertFalse(wide.compact)
        assertTrue(wide.railWidth > narrow.railWidth)
        assertTrue(wide.searchWidth > narrow.searchWidth)
        assertTrue(wide.bodyWidth >= 600)
        assertEquals(1, wide.railWidth + wide.bodyWidth - narrow.railWidth - narrow.bodyWidth)
    }

    @Test
    fun `oversize windows keep the desktop content width and height`() {
        val desktop = Layout.card(1280, 720)
        assertEquals(desktop, Layout.card(2560, 1440))
        assertTrue(desktop.bodyWidth >= 745)
        assertTrue(desktop.h < 720)
    }
}
