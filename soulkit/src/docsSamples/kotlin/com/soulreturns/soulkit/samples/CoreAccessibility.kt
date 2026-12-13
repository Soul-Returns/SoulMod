package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.onClick
import com.soulreturns.soulkit.ui.slider
import com.soulreturns.soulkit.ui.tooltip

// region names
fun KitBuilder.toolbarButtons(onRefresh: () -> Unit) {
    row(gap = 6) {
        // An icon-only button: its label is the tooltip and what the narrator reads ("Refresh, button").
        iconButton(icon("refresh"), "Refresh", onClick = onRefresh)
        // A slider says its name, its role and its value: "Volume, slider, 40".
        slider(40.0, 0.0, 100.0, label = "Volume") {}
        // A clickable row of plain parts gets a name of its own; without it the narrator has nothing to read.
        row(gap = 4) {
            icon(icon("user"), 14)
            text("Profile")
        }.onClick {}.label("Open profile").tooltip("Your profile")
    }
}
// endregion

// region narration
/** A node of your own says what it is: "<name>, <role>, <state>". */
class Rating(private val stars: Int) : Node() {
    init {
        onClick = {}
    }

    override fun narration(): String = named(label ?: "Rating", "rating") + ", $stars of 5" + if (enabled) "" else ", disabled"

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long = size(5 * 14, 14)

    override fun drawSelf(d: KitDraw) {
        for (i in 0 until 5) {
            val c = if (i < stars) d.theme.stateWarn else d.theme.textFaint
            d.icon(icon("spark"), x + i * 14f, y.toFloat(), 12f, c)
        }
    }
}
// endregion
