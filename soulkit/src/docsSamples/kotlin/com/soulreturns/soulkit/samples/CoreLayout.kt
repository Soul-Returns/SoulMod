package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.Justify
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.alignSelf
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.padHV
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.span

// region rowcolumn
fun KitBuilder.toolbar() {
    // A row: children left to right, centered vertically (a row's default align), 8 px apart.
    row(gap = 8) {
        icon(icon("search"))
        text("Results")
        spacer() // takes the free width, so what follows sits at the right
        button("Export") {}
    }
}

fun KitBuilder.form() {
    // A column: children top to bottom, stretched to the column's width (a column's default align).
    column(gap = 6, align = Align.START) {
        text("Name")
        text("Every child keeps its natural width with Align.START.", Tokens.Type.DETAIL)
    }
}
// endregion

// region justify
fun KitBuilder.dialogButtons() {
    row(gap = 8, justify = Justify.END) {
        button("Cancel", variant = ButtonVariant.GHOST) {}
        button("Save", variant = ButtonVariant.ACCENT) {}
    }
}
// endregion

// region grow
fun KitBuilder.splitRow() {
    row(gap = 10) {
        // grow has basis 0 (CSS flex: 1): two growing children share the free width 2:1 whatever their content.
        text("Wide side").grow(2f)
        text("Narrow").grow()
        text("Fixed").fixedWidth(60)
    }
}
// endregion

// region shrink
fun KitBuilder.fileRow(name: String) {
    row(gap = 8) {
        icon(icon("page"), 14)
        // A long name gives up width when the row is too narrow and ends in an ellipsis; the button never does.
        text(name).shrinks()
        spacer()
        button("Open") {}
    }
}
// endregion

// region stack
fun KitBuilder.badgeOverIcon() {
    // Children on top of each other: the icon box fills the stack, the badge sits at its top-right.
    stack {
        surface(SurfaceStyle.TILE) { icon(icon("bell"), 18) }.pad(8)
        stack(alignX = Align.END, alignY = Align.START) { badge(3) }
    }
}

fun KitBuilder.emptyPage() {
    // center: its child in the middle of all the space it gets.
    center { text("Nothing here yet", Tokens.Type.DETAIL) }
}
// endregion

// region grid
fun KitBuilder.cards() {
    // Three columns: 120 px, then two equal shares of what is left; rows as tall as their tallest card.
    grid(listOf(Track.px(120), Track.fr(), Track.fr()), gap = 10) {
        text("Spans two rows").span(rows = 2)
        text("One")
        text("Two")
        text("Spans two columns").span(cols = 2)
    }
}

fun KitBuilder.tiles(count: Int) {
    grid(Track.repeat(4), gap = 8) {
        for (i in 0 until count) surface(SurfaceStyle.TILE) { text("Tile $i") }.pad(10).key(i)
    }
}
// endregion

// region scroll
fun KitBuilder.longList(lines: List<String>) {
    column(gap = 8) {
        text("Log", Tokens.Type.TITLE)
        // A scroll needs a height: here it grows into what the column has left (the column itself has a height).
        scroll {
            column(gap = 2) { for ((i, l) in lines.withIndex()) text(l).key(i) }
        }.grow()
    }.fixedHeight(200)
}
// endregion

// region modifiers
fun KitBuilder.sizing() {
    column(gap = 8) {
        text("Exactly 200 x 30").sized(200, 30)
        text("At least 80, at most 160 wide").limits(minW = 80, maxW = 160)
        text("Padding 12 px left and right, 4 top and bottom").padHV(12, 4)
        text("Centered in a stretching column").alignSelf(Align.CENTER)
    }
}
// endregion

// region worked
/** A settings row: a title with a wrapped description at the left, a switch at the right, as wide as its parent. */
fun KitBuilder.settingRow(title: String, description: String, on: Boolean, onChange: (Boolean) -> Unit) {
    row(gap = 12) {
        column(gap = 2) {
            text(title, Tokens.Type.LABEL)
            text(description, Tokens.Type.DETAIL, wrap = true, maxLines = 2)
        }.grow()
        toggle(on, title, onChange)
    }.padHV(12, 8)
}

/** A window of a fixed size, centered, with a header, a scrolling body and a footer. */
fun KitBuilder.settingsWindow() {
    center {
        surface(SurfaceStyle.WINDOW, gap = 10) {
            row(gap = 8) {
                text("Settings", Tokens.Type.TITLE).shrinks()
                spacer()
                iconButton(icon("close"), "Close") {}
            }
            scroll {
                column(gap = 4) {
                    settingRow("Sounds", "Play a sound when a timer ends.", true) {}
                    settingRow("Compact", "Smaller rows, more of them on screen.", false) {}
                }
            }.grow()
            row(justify = Justify.END) { button("Done", variant = ButtonVariant.ACCENT) {} }
        }.pad(18).sized(360, 260)
    }
}
// endregion
