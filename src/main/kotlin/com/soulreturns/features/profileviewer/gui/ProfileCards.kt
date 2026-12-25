package com.soulreturns.features.profileviewer.gui

import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*

internal fun KitBuilder.profileCard(title: String, content: KitBuilder.() -> Unit) {
    surface(SurfaceStyle.TILE, gap = 8) {
        caption(title)
        content()
    }.pad(12)
}

internal fun KitBuilder.profileStat(name: String, value: String, icon: String? = null, color: Int = Tokens.Tint.CYAN) {
    listRow(name, icon = icon?.let { KitIcons[it] }, wrap = true, trailing = {
        text(value, Tokens.Type.TITLE, color)
    })
}

internal fun KitBuilder.profileApiOff(ctx: ProfileContext, api: String, what: String) {
    val action = if (ctx.isSelf) "Turn it on" else "They can turn it on"
    emptyState(KitIcons["lock"], "${ctx.possessive} $api is off",
        "$action in SkyBlock Menu › Settings › API Settings to show $what.")
}
