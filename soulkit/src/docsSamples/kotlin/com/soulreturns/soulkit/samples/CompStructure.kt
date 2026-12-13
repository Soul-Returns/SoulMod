package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitNumbers
import com.soulreturns.soulkit.ui.TableColumn
import com.soulreturns.soulkit.ui.TableSort
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.checkbox
import com.soulreturns.soulkit.ui.collapsible
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.force
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.iconSquare
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.keyHint
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.railGroup
import com.soulreturns.soulkit.ui.railItem
import com.soulreturns.soulkit.ui.rankRow
import com.soulreturns.soulkit.ui.sectionHeader
import com.soulreturns.soulkit.ui.separator
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.split
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.table
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.soulkit.ui.virtualList
import com.soulreturns.soulkit.ui.window
import net.minecraft.world.item.component.ResolvableProfile

// The samples of components-structure.md.

// region tile
fun KitBuilder.featureTiles(open: (String) -> Unit) {
    grid(listOf(Track.fr(), Track.fr()), gap = 10) {
        tile(
            Tokens.Tint.AMBER, icon("trophy"), "Contests", "Nucleus profit · 50 runs",
            chip = { chip("LIVE", Tokens.Tint.AMBER, dot = true) },
            onClick = { open("contests") },
        ).fixedHeight(112)
        tile(Tokens.Tint.GREEN, icon("users"), "Friends", "3 online", onClick = { open("friends") }) {
            text("Kibo_, Lumiya and Tarnished", Tokens.Type.SMALL).pad(0, 12, 0, 0)
        }.fixedHeight(112)
        tile(Tokens.Tint.BLUE, icon("keys"), "Keybinds", "7 commands", compact = true, onClick = { open("keys") })
        // Without onClick a tile is a static card: no hover, no lift.
        tile(Tokens.Tint.VIOLET, icon("chat"), "Messages", "Encrypted")
    }
}
// endregion

// region tileStates
fun KitBuilder.tileStates() {
    row(gap = 10) {
        tile(Tokens.Tint.BLUE, icon("keys"), "Hover", compact = true, onClick = {}).force(hover = true)
        tile(Tokens.Tint.BLUE, icon("keys"), "Focused", compact = true, onClick = {}).force(focus = true)
    }
}
// endregion

// region scroll
fun KitBuilder.longList() {
    scroll {
        column(gap = 4) {
            for (i in 1..40) {
                row(gap = 10) {
                    text("Row $i", Tokens.Type.BODY)
                    spacer()
                    text("${i * 37} k", Tokens.Type.SMALL)
                }.fixedHeight(26)
            }
        }
    }.fixedHeight(220).fixedWidth(360)
}
// endregion

// region listRow
private val picked = state(0)
private val FRIENDS = listOf("Kibo_" to "Dungeon Hub", "Lumiya" to "The Park", "Tarnished" to "Last seen 2 h ago")
private val notifyFor = state(setOf("Kibo_"))

fun KitBuilder.friendRows() {
    scope {
        column(gap = 2) {
            for ((i, f) in FRIENDS.withIndex()) {
                val name = f.first
                listRow(
                    name, f.second, icon("user"),
                    selected = picked.value == i,
                    trailing = {
                        toggle(name in notifyFor.value, "Notify for $name") { on ->
                            notifyFor.value = if (on) notifyFor.value + name else notifyFor.value - name
                        }
                    },
                ) { picked.value = i }.key(name)
            }
        }.fixedWidth(380)
    }
}
// endregion

// region sections
fun KitBuilder.sectionedList(seeAll: () -> Unit) {
    column(gap = 4) {
        sectionHeader("Online · 2") {
            button("See all", icon("right"), ButtonVariant.GHOST, onClick = seeAll).fixedHeight(22)
        }
        listRow("Kibo_", "Dungeon Hub", icon("user"))
        listRow("Lumiya", "The Park", icon("user"))
        separator("offline")
        listRow("Tarnished", "Last seen 2 h ago", icon("user"))
        separator()
        caption("Updated a minute ago")
    }.fixedWidth(380)
}
// endregion

// region collapsible
private val filtersOpen = state(false)
private val onlyOnline = state(true)

fun KitBuilder.foldingSections() {
    // The section keeps open/closed itself.
    collapsible("Advanced", initiallyOpen = false) {
        text("Settings most players never need.", Tokens.Type.BODY, wrap = true)
    }
    // The caller owns open/closed (to store it, or open it from elsewhere).
    scope {
        collapsible(
            "Filters", open = filtersOpen.value, onToggle = { filtersOpen.value = it },
            trailing = { chip("1", Tokens.Tint.BLUE) },
        ) {
            checkbox(onlyOnline, "Only online")
        }
    }
}
// endregion

// region virtualList
private val chosen = state(-1)

fun KitBuilder.bigList(names: List<String>) {
    scope {
        virtualList(names.size, estimate = 28, key = { names[it] }) { i ->
            listRow(names[i], if (i % 3 == 0) "Has a sub line" else null, selected = chosen.value == i) { chosen.value = i }
        }.fixedHeight(300).fixedWidth(420)
    }
}
// endregion

// region table
class Earner(val name: String, val coins: Long)

private val sort = state<TableSort?>(TableSort(1, ascending = false))
private val EARNER_COLUMNS = listOf(
    TableColumn("Player", Track.fr(), minWidth = 110, sortable = true),
    TableColumn("Coins", Track.px(96), align = Align.END, sortable = true),
)

fun KitBuilder.earnerTable(earners: List<Earner>) {
    scope {
        val s = sort.value
        // The table never sorts: it reports a header click, the caller sorts and passes the order back.
        val byColumn = if (s?.column == 0) compareBy<Earner> { it.name.lowercase() } else compareBy { it.coins }
        val rows = earners.sortedWith(if (s == null || s.ascending) byColumn else byColumn.reversed())
        table(EARNER_COLUMNS, rows.size, key = { rows[it].name }, sort = s, onSort = { sort.value = it }) { r, c ->
            if (c == 0) text(rows[r].name, Tokens.Type.BODY) else text(KitNumbers.grouped(rows[r].coins), Tokens.Type.BODY)
        }.fixedHeight(260).fixedWidth(420)
    }
}
// endregion

// region tableWide
fun KitBuilder.runsTable(players: List<String>) {
    val columns = listOf(TableColumn("Player", Track.px(120))) + (1..9).map { TableColumn("Run $it", Track.px(90), align = Align.END) }
    table(columns, players.size, stickyFirst = true, onRowClick = {}) { r, c ->
        text(if (c == 0) players[r] else "${(r + 1) * (c + 3)}", Tokens.Type.BODY)
    }.fixedHeight(200).fixedWidth(540)
}
// endregion

// region split
private val railWidth = state(180)
private val page = state(0)
private val PAGES = listOf("Overview" to "home", "Friends" to "users", "Keybinds" to "keys")

fun KitBuilder.appShell() {
    scope {
        split(
            railWidth = railWidth.value, onResize = { railWidth.value = it }, minRail = 130, maxRail = 280,
            rail = {
                railGroup("Pages", first = true)
                for ((i, p) in PAGES.withIndex()) {
                    railItem(p.first, icon(p.second), selected = page.value == i) { page.value = i }.key(p.first)
                }
            },
        ) {
            text(PAGES[page.value].first, Tokens.Type.PAGE_TITLE)
            text("The content pane takes the rest of the width.", Tokens.Type.BODY, wrap = true)
        }.sized(560, 300)
    }
}
// endregion

// region window
fun KitBuilder.notificationsWindow(close: () -> Unit) {
    window(
        title = "Notifications",
        icon = icon("bell"),
        actions = { button("Mark all read", variant = ButtonVariant.GHOST) {} },
        onClose = close,
        footer = {
            dot(Tokens.State.OK)
            text("Connected", Tokens.Type.DETAIL)
            spacer()
            keyHint("Esc", action = "close")
        },
    ) {
        sectionHeader("Today")
        for (i in 1..8) listRow("Message $i", "$i min ago", icon("chat"))
    }.sized(520, 320)
}
// endregion

// region iconSquare
fun KitBuilder.quickActions(run: (String) -> Unit) {
    row(gap = 5) {
        for ((ic, name) in listOf("pick" to "Mining", "fish" to "Fishing", "sword" to "Combat")) {
            iconSquare(icon(ic), name) { run(name) }.tooltip(name)
        }
    }
}
// endregion

// region rankRow
class Score(val name: String, val total: Long)

fun KitBuilder.leaderboard(scores: List<Score>, you: String) {
    val top = scores.maxOfOrNull { it.total }?.toFloat() ?: return
    column {
        for ((i, s) in scores.withIndex()) {
            rankRow(i, i + 1, ResolvableProfile.createUnresolved(s.name), s.name, s.total, s.total / top, highlight = s.name == you)
        }
    }.fixedWidth(320)
}
// endregion
