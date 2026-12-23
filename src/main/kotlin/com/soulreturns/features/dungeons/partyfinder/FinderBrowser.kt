package com.soulreturns.features.dungeons.partyfinder

import com.mojang.authlib.GameProfile
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.cfg
import com.soulreturns.features.dungeons.DungeonClass
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ButtonVariant
import com.soulreturns.soulkit.ui.ChipStyle
import com.soulreturns.soulkit.ui.Justify
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDialog
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.TableColumn
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.alignSelf
import com.soulreturns.soulkit.ui.checkbox
import com.soulreturns.soulkit.ui.confirm
import com.soulreturns.soulkit.ui.emptyState
import com.soulreturns.soulkit.ui.enabled
import com.soulreturns.soulkit.ui.face
import com.soulreturns.soulkit.ui.faceStack
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.limits
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.padHV
import com.soulreturns.soulkit.ui.profileOf
import com.soulreturns.soulkit.ui.separator
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.table
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.tooltip
import net.minecraft.world.item.component.ResolvableProfile

private val COLUMNS = listOf(
    TableColumn("Leader", Track.px(142), sortable = true),
    TableColumn("Note"),
    TableColumn("Cata", Track.px(58), align = Align.END, sortable = true),
    TableColumn("Class", Track.px(64), align = Align.END, sortable = true),
    TableColumn("Lineup", Track.px(118)),
    TableColumn("Size", Track.px(62), align = Align.END, sortable = true),
)

internal class FinderBrowser(private val self: String, private val playerProfile: (String) -> GameProfile?) {
    private val results = FinderResults()
    private var reset: KitDialog? = null
    var lastPage: FinderPage? = null
        private set

    private fun memberProfile(name: String): ResolvableProfile =
        playerProfile(name)?.let(::profileOf) ?: ResolvableProfile.createUnresolved(name)

    fun clearSelection() {
        results.clearSelection()
        reset?.close()
        reset = null
    }

    fun escape(): Boolean {
        if (reset?.isOpen == true) {
            reset?.close()
            reset = null
        } else if (results.query.peek().isNotEmpty()) {
            results.query.value = ""
        } else return false
        return true
    }

    fun build(
        ui: KitBuilder,
        page: FinderPage,
        selectedClass: DungeonClass,
        busy: Boolean,
        press: (Int, Int) -> Unit,
        close: () -> Unit,
        profile: (Int) -> ResolvableProfile?,
    ) {
        if (busy) {
            reset?.close()
            reset = null
        } else {
            lastPage = page
            results.bind(page)
        }
        val settings = page.settings
        val yours = page.yourParty
        val yourFaces = yours?.members?.map { memberProfile(it.name) }.orEmpty()
        val mine = selectedClass.takeUnless { it == DungeonClass.UNKNOWN }
        val highlight = state(cfg.dungeons.partyFinder.highlightClass)
        val click: (Int) -> Unit = { slot -> press(slot, 0) }
        lateinit var window: Node
        val askReset = { confirmReset(window, press) }
        ui.center {
            window = surface(gap = 14) {
                row(gap = 9) {
                    iconButton(icon("left"), "Back to Catacombs Gate") { click(48) }.sized(28, 28).enabled(!busy)
                    text("Party Finder", Tokens.Type.PAGE_TITLE)
                    val dungeon = if (settings.dungeon == "Any") "All dungeons" else settings.dungeon
                    val floor = if (settings.floor == "Any") "Any floor" else settings.floor
                    text("$dungeon · $floor", Tokens.Type.LABEL, Tokens.Accent.LIGHT).pad(5, 0, 0, 0)
                    spacer()
                    button("Search settings", icon("sliders")) { click(50) }.enabled(!busy)
                        .tooltip("Right-click to reset search settings").onRightClick = askReset
                    button("Start a new queue", icon("plus")) { click(45) }.enabled(!busy)
                    iconButton(icon("close"), "Close Party Finder", onClick = close).sized(30, 30)
                }.fixedHeight(35)
                row(gap = 14, align = Align.STRETCH) {
                    column(gap = 10) {
                        row(gap = 12) {
                            textField(results.query, "Player, class or note", icon("search")).label("Filter this page").grow()
                            val label = if (mine == null) "Highlight my class" else "Highlight my class (${mine.displayName})"
                            checkbox(highlight, label) { on ->
                                ConfigManager.update {
                                    copy(dungeons = dungeons.copy(partyFinder = dungeons.partyFinder.copy(highlightClass = on)))
                                }
                            }
                            checkbox(results.joinable, "Joinable only")
                            button(if (busy) "Loading…" else "Refresh", icon("refresh")) { click(46) }
                                .limits(minW = 91).enabled(!busy)
                        }
                        if (yours != null) scope {
                            yourParty(yours, yourFaces, results.current(page) == null, results::clearSelection).enabled(!busy)
                        }.key("your-party")
                        scope(gap = 10) {
                            val rows = results.rows(page)
                            val mark = highlight.value
                            if (rows.isEmpty()) emptyResults(page, busy, click)
                            else scope { parties(page, rows, if (mark) mine else null, profile) }.grow()
                            footer(page, rows.size, mark && mine == null, busy, click)
                        }.key("results").grow()
                    }.grow()
                    scope {
                        val group = results.current(page)
                        val roster = group?.roster ?: yours
                        if (roster == null) {
                            scope { summary(settings, results.hasResults(page), busy, askReset) }.grow()
                        } else {
                            val faces = if (group == null) yourFaces else roster.members.map {
                                if (it.name == group.leader) profile(group.slot) ?: memberProfile(it.name)
                                else memberProfile(it.name)
                            }
                            details(roster, group, faces, self, if (group != null && highlight.value) mine else null, busy) {
                                if (it.joinable && results.current(page) === it) click(it.slot)
                            }
                        }
                    }.fixedWidth(278)
                }.grow()
            }.sized(948, 526).pad(18, 15, 18, 18)
        }
    }

    private fun confirmReset(window: Node, press: (Int, Int) -> Unit) {
        reset = window.tree?.confirm(
            "Reset search settings?",
            "This resets your Party Finder search on Hypixel. Your local filters stay as they are.",
            confirm = "Reset settings", icon = icon("restart"), onCancel = { reset = null },
        ) {
            reset = null
            results.clearSelection()
            press(50, 1)
        }
    }

    private fun KitBuilder.parties(
        page: FinderPage,
        rows: List<FinderGroup>,
        highlight: DungeonClass?,
        profile: (Int) -> ResolvableProfile?,
    ) {
        val selected = results.leader.value
        val showFloor = page.settings.floor == "Any" || page.settings.dungeon == "Any"
        surface(SurfaceStyle.TILE) {
            val grid = table(
                COLUMNS, rows.size, key = { rows[it].leader }, sort = results.sort.value,
                onSort = { results.sort.value = it }, rowHeight = 36,
                selected = rows.indexOfFirst { it.leader == selected }, onRowClick = { results.leader.value = rows[it].leader },
            ) { index, col ->
                val group = rows[index]
                val roster = group.roster
                when (col) {
                    0 -> row(gap = 8) {
                        face(profile(group.slot) ?: memberProfile(group.leader), 23).label(group.leader)
                        text(group.leader, Tokens.Type.LABEL).tooltip(group.leader)
                        group.reason?.let { icon(icon("lock"), 12, Tokens.State.WARN).tooltip(it) }
                    }
                    1 -> column(gap = 1) {
                        text(roster.note.ifEmpty { "—" }, color = Tokens.Text.PRIMARY)
                        if (showFloor) text(if (roster.master) "Master · ${roster.floor}" else roster.floor, Tokens.Type.SMALL)
                    }
                    2 -> level(roster.cata)
                    3 -> level(roster.skill)
                    4 -> lineup(roster, highlight)
                    5 -> text("${roster.members.size}/5")
                }
            }.grow().key(page.number).label("Dungeon parties")
            if (highlight != null) grid.rowTint = { if (rows[it].hasClass(highlight)) highlight.color else null }
        }.pad(5).grow()
    }

    private fun KitBuilder.emptyResults(page: FinderPage, busy: Boolean, click: (Int) -> Unit) {
        surface(SurfaceStyle.TILE) {
            column(align = Align.CENTER, justify = Justify.CENTER) {
                if (page.groups.isEmpty()) {
                    if (page.yourParty != null) emptyState(icon("search"), "No other parties found")
                    else emptyState(icon("search"), "No groups found", "No parties match your Hypixel search settings.")
                    button("Change search", icon("sliders")) { click(50) }.enabled(!busy)
                } else {
                    emptyState(icon("search"), "No matches on this page", "Try a different name, class or party note.")
                    button("Clear filters", onClick = results::clearFilters)
                }
            }.grow()
        }.grow()
    }

    private fun KitBuilder.footer(page: FinderPage, count: Int, unknown: Boolean, busy: Boolean, click: (Int) -> Unit) {
        row(gap = 7) {
            row(gap = 7) {
                val total = page.groups.size
                val amount = if (count == total) "$count" else "$count of $total"
                val other = if (page.yourParty == null) "" else "other "
                text("$amount $other${if (total == 1) "party" else "parties"}", Tokens.Type.DETAIL)
                val search = page.settings.text
                if (search.isNotEmpty()) {
                    chip(if (search.length > 10) search.take(9) + "…" else search, Tokens.Accent.LIGHT).tooltip(search)
                }
                if (unknown) {
                    val hint = "Class unknown · Check Dungeon Classes at the gate"
                    text(hint, Tokens.Type.DETAIL, Tokens.Text.DIM, wrap = true, maxLines = 2).grow().tooltip(hint)
                }
            }.grow()
            if (page.previous != null || page.next != null) {
                row(gap = 7) {
                    if (page.previous != null) iconButton(icon("left"), "Previous page") { click(18) }.sized(28, 28).enabled(!busy)
                    else gap(w = 28)
                    text("Page ${page.number}", Tokens.Type.LABEL)
                    if (page.next != null) iconButton(icon("right"), "Next page") { click(26) }.sized(28, 28).enabled(!busy)
                    else gap(w = 28)
                }.label("Party Finder pages")
            }
            row(justify = Justify.END) {
                if (results.sort.value == null) text(page.settings.sort, Tokens.Type.DETAIL)
                else button("Restore server order", icon("restart"), ButtonVariant.GHOST) { results.sort.value = null }
            }.grow()
        }.fixedHeight(28).padHV(4, 0)
    }
}

private fun KitBuilder.summary(settings: FinderSettings, hasResults: Boolean, busy: Boolean, reset: () -> Unit) {
    surface(SurfaceStyle.TILE, gap = 13) {
        row(gap = 8) {
            icon(icon("sliders"), 16, Tokens.Accent.LIGHT)
            text("Current search", Tokens.Type.TITLE)
        }
        separator()
        scroll {
            column(gap = 13) {
                setting("Dungeon", settings.dungeon)
                setting("Floor", settings.floor)
                setting("Search text", settings.text.ifEmpty { "None" })
                setting("Class level", settings.skill)
                setting("Dungeon level", settings.cata)
                setting("Sort groups", settings.sort)
            }
        }.grow()
        if (hasResults) text("Select a party to see its members and requirements.", Tokens.Type.DETAIL, wrap = true)
        button("Reset search settings", icon("restart"), onClick = reset).enabled(!busy)
    }.pad(16).grow()
}

private fun KitBuilder.setting(label: String, value: String) {
    row(gap = 8) {
        text(label, Tokens.Type.DETAIL)
        spacer()
        text(value, wrap = true).limits(maxW = 150).breakAnywhere = true
    }
}

private fun KitBuilder.yourParty(
    roster: FinderRoster,
    faces: List<ResolvableProfile>,
    selected: Boolean,
    select: () -> Unit,
): Node {
    val floor = if (roster.master) "Master · ${roster.floor}" else roster.floor
    return listRow(
        "Your Party", if (roster.note.isEmpty()) floor else "$floor · ${roster.note}", selected = selected,
        leading = { faceStack(faces, size = 22, max = 5, overlap = 5) },
        trailing = {
            row(gap = 14) {
                lineup(roster, null)
                text("${roster.members.size}/5", Tokens.Type.LABEL)
                icon(icon("right"), 13)
            }
        },
        onClick = select,
    ).fixedHeight(48).padHV(12, 0)
}

private fun KitBuilder.details(
    roster: FinderRoster,
    group: FinderGroup?,
    faces: List<ResolvableProfile>,
    self: String,
    highlight: DungeonClass?,
    busy: Boolean,
    join: (FinderGroup) -> Unit,
) {
    val count = roster.members.size
    surface(SurfaceStyle.TILE, gap = 13) {
        row(gap = 11) {
            if (group == null) {
                box(10f, Tokens.Accent.BUTTON) {
                    center { icon(icon("users"), 19, Tokens.Accent.LIGHT) }.grow()
                }.sized(36, 36)
            } else {
                face(faces[roster.members.indexOfFirst { it.name == group.leader }], 36).label(group.leader)
            }
            column(gap = 2) {
                val title = if (group == null) "Your Party" else "${group.leader}'s party"
                text(title, Tokens.Type.TITLE, wrap = true).breakAnywhere = true
                text("${if (roster.master) "Master Mode" else roster.dungeon} · ${roster.floor}", Tokens.Type.DETAIL)
            }.grow()
        }
        text(roster.note.ifEmpty { "No party note" }, Tokens.Type.TOOL_TITLE, wrap = true).breakAnywhere = true
        grid(Track.repeat(2), gap = 8) {
            requirement("Catacombs", roster.cata)
            requirement("Class level", roster.skill)
        }
        separator()
        column(gap = 4) {
            row(gap = 8) {
                caption("Party members")
                spacer()
                if (highlight != null && group != null && group.hasClass(highlight)) {
                    chip("${highlight.displayName} in party", highlight.color, style = ChipStyle.PLAIN)
                }
                text("$count of 5", Tokens.Type.DETAIL)
            }
            scroll {
                column(gap = 1) {
                    for ((index, member) in roster.members.withIndex()) {
                        row(gap = 8) {
                            face(faces[index], 20).label(member.name)
                            text(member.name, Tokens.Type.LABEL).shrinks().tooltip(member.name)
                            if (member.name == group?.leader) chip("Leader", Tokens.Tint.AMBER)
                            else if (group == null && member.name.equals(self, ignoreCase = true)) chip("You", Tokens.Accent.LIGHT)
                            spacer()
                            text(member.role.displayName, color = member.role.color)
                            text(member.level.toString(), Tokens.Type.TOOL_TITLE)
                        }.fixedHeight(32).key(member.name)
                    }
                    if (count < 5) row(gap = 8) {
                        center { icon(icon("plus"), 12) }.fixedWidth(20)
                        text("${5 - count} open ${if (count == 4) "spot" else "spots"}", Tokens.Type.DETAIL)
                    }.fixedHeight(30)
                }.pad(0, 0, 7, 0)
            }.grow()
        }.grow()
        group?.reason?.let { reason ->
            row(gap = 5, justify = Justify.CENTER) {
                icon(icon("lock"), 13, Tokens.State.WARN)
                text(reason, color = Tokens.State.WARN, wrap = true).shrinks().breakAnywhere = true
            }
        }
        if (group != null) {
            button("Join party", icon(if (group.joinable) "users" else "lock"), ButtonVariant.ACCENT) { join(group) }
                .fixedHeight(32).enabled(group.joinable && !busy)
        }
    }.key(group?.leader ?: "your-party").pad(16).grow()
}

private val FinderRoster.master: Boolean get() = dungeon.startsWith("Master")

private fun KitBuilder.requirement(label: String, value: Int) {
    surface(SurfaceStyle.FIELD, gap = 3) {
        text(label, Tokens.Type.DETAIL)
        text(if (value == 0) "Any" else "$value+", Tokens.Type.TITLE)
    }.padHV(11, 9)
}

private fun KitBuilder.level(value: Int) {
    if (value == 0) text("—", color = Tokens.Text.FAINT) else text("$value+")
}

private fun KitBuilder.lineup(roster: FinderRoster, highlight: DungeonClass?) {
    val names = roster.members.joinToString(", ") {
        if (it.role == highlight) "${it.role.displayName} (your class)" else it.role.displayName
    }
    row(gap = 3) {
        repeat(5) { slot ->
            val role = roster.members.getOrNull(slot)?.role
            val match = role != null && role == highlight
            val fill = if (role == null) Tokens.Surface.FIELD else if (match) role.color else wash(role.color, 33)
            val ring = if (role == null) Tokens.Border.TILE else wash(role.color, 43)
            box(5f, fill, ring, horizontal = false) {
                center {
                    text(role?.displayName?.take(1) ?: "·", Tokens.Type.DETAIL, if (match) Tokens.Text.ON_BADGE else role?.color)
                }.grow()
                if (match) {
                    box(0.5f, Tokens.Text.ON_BADGE) {}.sized(8, 1).alignSelf(Align.CENTER)
                    gap(h = 2)
                }
            }.sized(18, 19)
        }
    }.label(names).tooltip(names)
}

private fun wash(color: Int, alpha: Int): Int = (alpha shl 24) or (color and 0xffffff)
