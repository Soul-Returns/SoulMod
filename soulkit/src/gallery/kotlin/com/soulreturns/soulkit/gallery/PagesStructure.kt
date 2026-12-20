package com.soulreturns.soulkit.gallery

import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.StripItem
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.TableColumn
import com.soulreturns.soulkit.ui.TableHeader
import com.soulreturns.soulkit.ui.TableSort
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.VirtualList
import com.soulreturns.soulkit.ui.VirtualState
import com.soulreturns.soulkit.ui.checkbox
import com.soulreturns.soulkit.ui.collapsible
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.force
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.onSubmit
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.railGroup
import com.soulreturns.soulkit.ui.railItem
import com.soulreturns.soulkit.ui.sectionHeader
import com.soulreturns.soulkit.ui.separator
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.split
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.table
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.virtualList
import com.soulreturns.soulkit.ui.window
import java.util.Locale

/** The List row page's selected row. */
private val selectedRow = state(1)

/** The List row page's switches. */
private val rowSwitches = state(setOf(0))

/** The structure pages' other switches inside rows, by label: the ones that are on. */
private val rowDemoSwitches = state(setOf("Metal Detector solver", "Friend requests", "Updates", "Only online"))

private fun KitBuilder.demoSwitch(name: String) =
    toggle(name in rowDemoSwitches.value, name) { on -> rowDemoSwitches.value = if (on) rowDemoSwitches.value + name else rowDemoSwitches.value - name }

/** The List row page's rail entry. */
private val railDemo = state(1)

/** The Virtual list page's selected row. */
private val selectedItem = state(-1)

/** The Table page's sort and selected row. */
private val tableSort = state<TableSort?>(TableSort(3, false))
private val tableSelected = state(-1)

/** The Split page's current entry and filter. */
private val railPage = state(0)
private val railFilter = state("")
private val narrowPreview = state(false)
private val routeGroup = state(0)

/** The Collapsible page's controlled section. */
private val controlledOpen = state(false)

private val PLAYERS = listOf("Kibo_", "Lumiya", "Tarnished", "SoulReturns", "Aurelia", "Mossback", "Quill", "Nyx", "Brindle", "Oakhart")
private val ISLANDS = listOf("Hub", "Dungeon Hub", "Crystal Hollows", "Dwarven Mines", "The Park", "Spider's Den", "The End", "Crimson Isle")

private fun player(i: Int): String = PLAYERS[i % PLAYERS.size] + if (i >= PLAYERS.size) (i / PLAYERS.size).toString() else ""

private fun coins(i: Int): Int = ((i * 7_919L + 104_729L) % 9_999_991L).toInt()

private fun level(i: Int): Int = (i * 37 + 11) % 400

/** The live table's row order for a sort: computed once per sort, not per build. */
private var orderFor: TableSort? = null
private var order: IntArray = IntArray(0)

private const val TABLE_ROWS = 10_000

private fun orderOf(sort: TableSort?): IntArray {
    if (order.size == TABLE_ROWS && sort == orderFor) return order
    val idx = (0 until TABLE_ROWS).toList()
    val sorted = if (sort == null) {
        idx
    } else {
        val byColumn: Comparator<Int> = if (sort.column == 1) compareBy { player(it) } else if (sort.column == 3) compareBy { coins(it) } else compareBy { level(it) }
        idx.sortedWith(if (sort.ascending) byColumn else byColumn.reversed())
    }
    order = sorted.toIntArray()
    orderFor = sort
    return order
}

private fun fmtCoins(v: Int): String = String.format(Locale.ROOT, "%,d", v)

/** A small round avatar with an initial (a leading slot example). */
private fun KitBuilder.avatar(name: String, tint: Int) {
    val letter = name.take(1)
    custom(22, 22, Redraw.ON_CHANGE) { d, n ->
        d.panel(n.x, n.y, n.x + n.w, n.y + n.h, -1f, d.color(tint, 0.25f), d.color(tint, 0.45f))
        val tw = d.textWidth(letter, Tokens.Type.LABEL)
        d.text(letter, n.x + (n.w - tw) / 2f, n.y + 3.5f, Tokens.Type.LABEL, tint)
    }
}

/** A sample row used by the states rows. */
private fun KitBuilder.sampleRow(selected: Boolean = false) =
    listRow("Kibo_", "Dungeon Hub", icon("users"), selected = selected, trailing = { icon(icon("right"), 12) }) { }

private val TABLE_COLUMNS = listOf(
    TableColumn("#", Track.px(54), align = Align.END),
    TableColumn("Player", Track.fr(2f), minWidth = 110, sortable = true),
    TableColumn("Island", Track.fr(1.4f), minWidth = 80),
    TableColumn("Coins", Track.px(96), align = Align.END, sortable = true),
    TableColumn("Level", Track.px(64), align = Align.END, sortable = true),
)

private val SMALL_COLUMNS = listOf(
    TableColumn("Player", Track.fr(), minWidth = 80, sortable = true),
    TableColumn("Coins", Track.px(80), align = Align.END, sortable = true),
)

private fun KitBuilder.smallTable(sort: TableSort?, selected: Int = -1) {
    val rows = intArrayOf(0, 1, 2)
    val ordered = if (sort == null) rows else if (sort.ascending) rows.sortedBy { coins(it) }.toIntArray() else rows.sortedByDescending { coins(it) }.toIntArray()
    table(SMALL_COLUMNS, 3, sort = sort, onSort = { }, selected = selected) { r, c ->
        val i = ordered[r]
        if (c == 0) text(player(i), Tokens.Type.BODY) else text(fmtCoins(coins(i)), Tokens.Type.BODY, Tokens.Text.SECONDARY)
    }.fixedHeight(TableHeader.HEIGHT + 3 * 26).fixedWidth(250)
}

/** Gallery pages: list row, sections, collapsible, virtualized list, table, split, window. */
internal val STRUCTURE_PAGES: List<Page> = listOf(
    Page("listrow", "List row", "users", "Structure") { _ ->
        statesRow(
            "listRow(\"Kibo_\", \"Dungeon Hub\", icon(\"users\"), selected = …) { }.force(hover = true) / .enabled(false)",
            "rest" to { sampleRow() },
            "hover" to { sampleRow().force(hover = true) },
            "pressed" to { sampleRow().force(hover = true, press = true) },
            "focused" to { sampleRow().force(focus = true) },
            "selected" to { sampleRow(selected = true) },
            "disabled" to { sampleRow().enabled(false) },
            perRow = 3,
        )
        section("Leading and trailing slots") {
            grid(Track.repeat(2), gap = 14) {
                specimen("listRow(\"Lumiya\", \"Online\", leading = { avatar }, trailing = { dot(GREEN) })") {
                    listRow("Lumiya", "Online · The Park", leading = { avatar("Lumiya", Tokens.Tint.GREEN) }, trailing = { dot(Tokens.Tint.GREEN) })
                }
                specimen("trailing = { chip(\"LIVE\", AMBER, dot = true) }") {
                    listRow("Contests", "Nucleus profit · 50 runs", icon("trophy"), trailing = { chip("LIVE", Tokens.Tint.AMBER, dot = true) }) { }
                }
                specimen("trailing = { toggle(on, …) }") {
                    listRow("Metal Detector solver", icon = icon("target"), trailing = { demoSwitch("Metal Detector solver") })
                }
                specimen("trailing = { kbd(\"Ctrl K\") }") {
                    listRow("Search everywhere", icon = icon("search"), trailing = { kbd("Ctrl K") }) { }
                }
            }
        }
        section("Live: click a row, Tab and arrows, Enter selects") {
            column(gap = 2) {
                val names = listOf("Kibo_", "Lumiya", "Tarnished", "Aurelia", "A player with a very long name that ellipsizes")
                for ((i, name) in names.withIndex()) {
                    listRow(
                        name,
                        if (i == 4) "A sub line that is long enough to be cut at the end too" else ISLANDS[i],
                        leading = { avatar(name, Tokens.Tint.ALL[i % Tokens.Tint.ALL.size]) },
                        selected = selectedRow.value == i,
                        trailing = {
                            val on = i in rowSwitches.value
                            toggle(on, "Notify for $name") { v -> rowSwitches.value = if (v) rowSwitches.value + i else rowSwitches.value - i }
                        },
                    ) { selectedRow.value = i }.key("row$i")
                }
            }.fixedWidth(420)
        }
        section("Navigation rail entries (RowVariant.NAV): the marker sits in the rail's padding") {
            column(gap = 2) {
                railItem("Home", icon("home"), selected = railDemo.value == 0) { railDemo.value = 0 }
                railItem("Friends", icon("users"), selected = railDemo.value == 1) { railDemo.value = 1 }
                railItem("Contests", icon("trophy"), trailing = { badge(2, Tokens.Tint.AMBER) }) { }.force(hover = true)
            }.pad(10, 0, 0, 0).fixedWidth(210)
        }
    },
    Page("sections", "Sections and separators", "pushpin", "Structure") { _ ->
        section("Section header: caption and an optional action") {
            specimen("sectionHeader(\"Friends\") { button(\"See all\", variant = GHOST) { } }") {
                sectionHeader("Friends") { button("See all", icon("right"), ButtonVariant.GHOST) { }.fixedHeight(22) }.fixedWidth(360)
            }
            specimen("sectionHeader(\"Right now · Crystal Hollows\")") { sectionHeader("Right now · Crystal Hollows").fixedWidth(360) }
            specimen("caption(\"Caption text\")") { caption("Caption text") }
        }
        section("Separators") {
            specimen("separator()") { separator().fixedWidth(360) }
            specimen("separator(\"or continue with\")") { separator("or continue with").fixedWidth(360) }
        }
        section("In a list") {
            column(gap = 4) {
                sectionHeader("Online · 2") { chip("2", Tokens.Tint.GREEN) }
                listRow("Kibo_", "Dungeon Hub", leading = { avatar("Kibo_", Tokens.Tint.BLUE) }) { }
                listRow("Lumiya", "The Park", leading = { avatar("Lumiya", Tokens.Tint.GREEN) }) { }
                separator("offline").pad(0, 6, 0, 2)
                listRow("Tarnished", "Last seen 2 h ago", leading = { avatar("Tarnished", Tokens.Tint.VIOLET) }) { }
            }.fixedWidth(380)
        }
    },
    Page("collapsible", "Collapsible", "chest", "Structure") { _ ->
        val noop: (Boolean) -> Unit = { }
        statesRow(
            "collapsible(\"Advanced\", open = …) { … } — the header is a list row: force its hover or focus",
            "closed" to { collapsible("Advanced", open = false, onToggle = noop) { text("Hidden content", Tokens.Type.BODY) }.fixedWidth(170) },
            "open" to { collapsible("Advanced", open = true, onToggle = noop) { text("Shown content", Tokens.Type.BODY) }.fixedWidth(170) },
            "hover" to { collapsible("Advanced", open = false, onToggle = noop) { }.fixedWidth(170).also { it.header.force(hover = true) } },
            "focused" to { collapsible("Advanced", open = false, onToggle = noop) { }.fixedWidth(170).also { it.header.force(focus = true) } },
            "disabled" to { collapsible("Advanced", open = false, onToggle = noop) { }.fixedWidth(170).enabled(false) },
            perRow = 3,
        )
        section("Live: click, or Tab to a header and press Enter/Space (Right opens, Left closes)") {
            column(gap = 6) {
                collapsible("Notifications", initiallyOpen = true, trailing = { chip("3", Tokens.Tint.BLUE) }) {
                    listRow("Friend requests", icon = icon("users"), trailing = { demoSwitch("Friend requests") })
                    listRow("Contest results", icon = icon("trophy"), trailing = { demoSwitch("Contest results") })
                    listRow("Updates", icon = icon("download"), trailing = { demoSwitch("Updates") })
                }
                collapsible("Advanced", initiallyOpen = false) {
                    text("Deep settings live here, out of a newcomer's way. Sections nest:", Tokens.Type.BODY, wrap = true)
                    collapsible("Even more", initiallyOpen = false) {
                        text("The height animates and the content is clipped while it moves.", Tokens.Type.DETAIL, wrap = true)
                    }
                }
                specimen("collapsible(\"Filters\", open = state.value, onToggle = { state.value = it }) — the caller owns it") {
                    collapsible("Filters", open = controlledOpen.value, onToggle = { controlledOpen.value = it }) {
                        listRow("Only online", trailing = { demoSwitch("Only online") })
                    }
                }
            }.fixedWidth(420)
        }
    },
    Page("virtual", "Virtual list", "refresh", "Structure") { _ ->
        section("10,000 rows: only the rows in view are built, mounted and drawn") {
            lateinit var list: VirtualList
            var shown = ""
            var shownFor = -1L
            custom(420, 16, Redraw.EVERY_FRAME) { d, n ->
                val st = list.state as VirtualState
                val built = list.builtRows
                val measured = st.measured
                val key = built.toLong() shl 32 or measured.toLong()
                if (key != shownFor) {
                    shownFor = key
                    shown = String.format(Locale.ROOT, "%d of %,d rows built · %,d measured · %,d px", built, list.count, measured, st.total)
                }
                d.text(shown, n.x.toFloat(), n.y.toFloat(), Tokens.Type.SMALL, d.theme.textDim)
            }
            list = virtualList(10_000, estimate = 32, key = { it }) { i ->
                listRow(
                    "Item ${i + 1} · ${player(i)}",
                    if (i % 3 == 0) ISLANDS[i % ISLANDS.size] + " · level ${level(i)}" else null,
                    leading = { avatar(player(i), Tokens.Tint.ALL[i % Tokens.Tint.ALL.size]) },
                    selected = selectedItem.value == i,
                    trailing = {
                        if (i % 5 == 0) chip("NEW", Tokens.Tint.BLUE) else if (i % 7 == 0) kbd("F${i % 12 + 1}") else text(fmtCoins(coins(i)), Tokens.Type.SMALL)
                    },
                ) { selectedItem.value = i }
            }.fixedHeight(300).fixedWidth(460)
            text(
                "virtualList(10_000, estimate = 32, key = { id(it) }) { i -> listRow(…) } — rows 28 or 40 px tall, measured as they come in;" +
                    " wheel, drag the thumb, Tab and arrows walk into unbuilt rows, Page Up/Down, Home and End jump.",
                Tokens.Type.SMALL, wrap = true,
            ).fixedWidth(460)
        }
    },
    Page("table", "Table", "trophy", "Structure") { _ ->
        section("Session report") {
            specimen("dataSplit(…) · table(…, key = { rows[it].name }, empty = { … }) · sortableList(…) · itemGrid(…, selectedIndex = …)") {
                sessionReport()
            }
        }
        statesRow(
            "table(columns, count, sort = TableSort(1, ascending = true), onSort = { … }) { row, col -> text(…) }",
            "sorted ascending" to { smallTable(TableSort(1, true)) },
            "sorted descending" to { smallTable(TableSort(1, false)) },
            "unsorted, selected row" to { smallTable(null, selected = 1) },
            perRow = 2,
        )
        section("10,000 rows: click a sortable header (twice flips it), the caller sorts") {
            val sort = tableSort.value
            val ord = orderOf(sort)
            table(
                TABLE_COLUMNS, TABLE_ROWS, key = { ord[it] }, sort = sort, onSort = { tableSort.value = it },
                selected = ord.indexOf(tableSelected.value), onRowClick = { tableSelected.value = ord[it] },
            ) { r, c ->
                val i = ord[r]
                if (c == 0) {
                    text((i + 1).toString(), Tokens.Type.SMALL)
                } else if (c == 1) {
                    text(player(i), Tokens.Type.BODY)
                } else if (c == 2) {
                    text(ISLANDS[i % ISLANDS.size], Tokens.Type.BODY, Tokens.Text.SECONDARY)
                } else if (c == 3) {
                    text(fmtCoins(coins(i)), Tokens.Type.BODY)
                } else {
                    text(level(i).toString(), Tokens.Type.BODY, Tokens.Text.SECONDARY)
                }
            }.fixedHeight(300).fixedWidth(540)
            text("Columns: Track.px or Track.fr with a min width, an alignment and sortable; the header stays while the rows scroll.", Tokens.Type.SMALL, wrap = true).fixedWidth(540)
        }
        section("Wide table: Shift+wheel or drag the horizontal scrollbar; the first column stays put") {
            val columns = listOf(TableColumn("Player", Track.px(120))) +
                (1..9).map { TableColumn("Run $it", Track.px(90), align = Align.END) }
            table(columns, 12, stickyFirst = true, onRowClick = {}) { r, c ->
                text(if (c == 0) player(r) else "${(r + 1) * (c + 3)}", Tokens.Type.BODY)
            }.fixedHeight(200).fixedWidth(540)
            text("All ten columns keep their widths. Header and rows scroll together; Left/Right on a focused row also scrolls sideways. Omit stickyFirst to scroll every column.", Tokens.Type.SMALL, wrap = true).fixedWidth(540)
        }
    },
    Page("split", "Split and rail", "attach", "Structure") { _ ->
        section("split(railWidth, filter, rail) { content }: grouped navigation with a pinned filter") {
            val pages = listOf("Overview" to "home", "Friends" to "users", "Contests" to "trophy", "Messages" to "chat", "Keybinds" to "keys", "Sounds" to "sound", "Storage" to "chest")
            val friendsBadge: KitBuilder.() -> Unit = { badge(3, Tokens.Tint.GREEN) }
            surface(SurfaceStyle.TILE) {
                split(
                    railWidth = 170,
                    filter = {
                        textField(railFilter, "Filter", icon("search")).onSubmit { value ->
                            val query = value.trim()
                            val first = pages.indexOfFirst { it.first.contains(query, ignoreCase = true) }
                            if (first >= 0) railPage.value = first
                        }
                    },
                    rail = {
                        scope(gap = 4) {
                            val query = railFilter.value.trim()
                            var group = ""
                            for ((i, p) in pages.withIndex()) {
                                if (!p.first.contains(query, ignoreCase = true)) continue
                                val next = if (i < 4) "Social" else "Tools"
                                if (next != group) {
                                    railGroup(next, first = group.isEmpty())
                                    group = next
                                }
                                railItem(p.first, icon(p.second), selected = railPage.value == i, trailing = if (i == 1) friendsBadge else null) {
                                    railPage.value = i
                                }.key("nav$i")
                            }
                            if (group.isEmpty()) text("No matches", Tokens.Type.DETAIL)
                        }
                    },
                ) {
                    val p = pages[railPage.value]
                    column(gap = 8) {
                        text(p.first, Tokens.Type.PAGE_TITLE)
                        text("The content pane takes the space beside the fixed rail.", Tokens.Type.BODY, wrap = true)
                        separator()
                        for (k in 0 until 3) listRow("${p.first} entry ${k + 1}", icon = icon(p.second)) { }
                    }.pad(4, 4, 8, 4)
                }.grow()
            }.pad(6, 12, 12, 12).sized(560, 300)
        }
        section("Responsive navigation") {
            val groups = listOf(StripItem("Saved", icon("pin")), StripItem("Shared", icon("users")), StripItem("Nearby", icon("pick")))
            val routes = listOf("Mithril circuit", "Crystal Hollows loop", "Glacite tunnels")
            checkbox(narrowPreview, "Preview a narrow window")
            scope(align = Align.START) {
                val index = routeGroup.value
                surface(SurfaceStyle.TILE) {
                    split(groups, index, { routeGroup.value = it }, title = "Routes") {
                        text(routes[index], Tokens.Type.TITLE)
                        text("Navigation moves above the routes in a narrow window.", Tokens.Type.BODY, wrap = true)
                    }.grow()
                }.pad(10).sized(if (narrowPreview.value) 348 else 560, 178)
            }
        }
    },
    Page("window", "Window", "monitor", "Structure") { _ ->
        section("window(title, icon, actions, onClose, footer) { content }: the glass window, content scrolling between") {
            window(
                title = "Notifications",
                icon = icon("bell"),
                actions = { button("Mark all read", variant = ButtonVariant.GHOST) { } },
                onClose = { },
                footer = {
                    dot(Tokens.State.OK)
                    text("Connected", Tokens.Type.DETAIL)
                    spacer()
                    kbd("Esc")
                    text("to close", Tokens.Type.DETAIL)
                },
            ) {
                sectionHeader("Today")
                for (i in 0 until 4) listRow(player(i) + " sent you a friend request", "${i * 7 + 2} min ago", leading = { avatar(player(i), Tokens.Tint.ALL[i]) }) { }
                sectionHeader("Earlier")
                for (i in 4 until 10) listRow("Contest ${i - 3} ended", "You placed ${i - 2}th", icon("trophy")) { }
            }.sized(520, 320)
        }
    },
)

