package com.soulreturns.soulkit.hud.tracker

import com.soulreturns.soulkit.theme.Tokens

/** Shared measurements for the live data and the inventory controls laid over it. */
internal object TrackerTheme {
    const val PAD = 11
    const val GAP = Tokens.Space.S5
    const val COLUMN_GAP = Tokens.Space.S6
    const val HEADER = 17
    const val TABS = 30
    const val CONTROL = 28
    const val ROW = 14
    const val ROW_STEP = ROW + 1
    const val DETAIL = 13
    const val SEPARATOR = 1 + GAP * 2
    const val TINT = Tokens.Tint.CYAN
}
