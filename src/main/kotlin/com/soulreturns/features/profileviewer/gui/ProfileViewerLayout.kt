package com.soulreturns.features.profileviewer.gui

import com.soulreturns.soulkit.ui.Insets

object ProfileViewerLayout {
    const val MIN_WIDTH = 568
    const val MIN_HEIGHT = 360
    private const val MARGIN = 12
    val bodyPadding = Insets(14, 13, 10, 10)
    val scrollPadding = Insets(2, 2, 6, 5)

    data class Card(val w: Int, val h: Int) {
        val compact: Boolean get() = w < 790
        val railWidth: Int get() = if (compact) 50 else 148
        val searchWidth: Int get() = if (compact) 112 else 186
        val bodyWidth: Int get() = w - railWidth - bodyPadding.horizontal - scrollPadding.horizontal
    }

    fun card(viewWidth: Int, viewHeight: Int): Card = Card(
        minOf(1060, viewWidth - 2 * MARGIN),
        minOf(642, viewHeight - 2 * MARGIN),
    )
}
