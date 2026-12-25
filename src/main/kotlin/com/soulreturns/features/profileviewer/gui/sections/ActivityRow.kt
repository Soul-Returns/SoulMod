package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.listRow

internal fun KitBuilder.activityRow(
    icon: String,
    title: String,
    value: String,
    sub: String? = null,
    color: Int = Tokens.Tint.CYAN,
) {
    listRow(title, sub, KitIcons[icon], trailing = { text(value, Tokens.Type.TITLE, color) })
}
