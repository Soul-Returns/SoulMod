package com.soulreturns.features.search

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.api.LocationApi
import com.soulreturns.config.cfg
import com.soulreturns.data.skyblock.ProfileType
import com.soulreturns.data.skyblock.SkyblockLocation
import com.soulreturns.data.skyblock.SkyblockProfileState
import com.soulreturns.data.skyblock.SkyblockState
import com.soulreturns.features.inventorybuttons.InventoryButtonIcons
import com.soulreturns.features.islandchests.IslandChests
import com.soulreturns.features.search.forge.Forge
import com.soulreturns.features.search.forge.ForgeTab
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import com.soulreturns.util.KeyCombo
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component

class SearchEverywhereScreen(private val parent: Screen? = null) : KitScreen(Component.literal("Search everywhere")) {
    override val minLayoutWidth = 984
    override val minLayoutHeight = 560

    private val query = state("")
    private val filter = state(ALL)
    private val selected = state<String?>(null)
    private val sections = SearchSections(query)
    private val forge = ForgeTab(tree, sections, ::showInSearch)
    private var planner = Forge.enabled() && Forge.lastMode() == "forge"
    private var profile = SearchEverywhere.profile()
    private var active = emptyList<SearchSource>()
    private var rows = emptyList<SearchRow>()
    private var context: Context? = null
    private var firstFrame = true
    private var scrolls = SearchScrolls()

    private data class Context(val name: String, val area: String, val away: Boolean, val dungeon: Boolean, val coverage: List<String>)

    init {
        tree.onEscape = {
            if (planner) {
                if (!forge.escape()) onClose()
            } else if (selected.peek() != null) select(null) else onClose()
        }
    }

    internal fun restore(query: String, itemKey: String?) {
        this.query.value = query
        selected.value = itemKey
    }

    override fun removed() {
        forge.removed()
        super.removed()
    }

    override fun onClose() {
        if (parent != null) Minecraft.getInstance().setScreenAndShow(parent) else super.onClose()
    }

    override fun beforeFrame() {
        if (firstFrame || profile != SearchEverywhere.profile()) {
            refresh()
            firstFrame = false
        }
        if (planner) forge.beforeFrame() else scrolls.beforeFrame()
    }

    override fun tick() {
        super.tick()
        refresh()
    }

    private fun refresh() {
        val current = SearchEverywhere.profile()
        if (profile != current) {
            profile = current
            selected.value = null
            sections.reset()
            scrolls = SearchScrolls()
            tree.invalidate()
        }
        val sources = SearchEverywhere.active()
        val latest = SearchEverywhere.rows(sources)
        if (planner && sources.isEmpty()) planner = false
        if (filter.peek() != ALL && sources.none { it.id == filter.peek() }) chooseSource(ALL)
        val home = IslandChests.onOwnIsland()
        val area = if (home) "Your private island" else if (LocationApi.inDungeon) "Dungeon run" else SkyblockLocation.area ?: "SkyBlock"
        val name = SkyblockProfileState.current ?: if (current != null) "Current profile" else "Profile not resolved"
        val snapshot = Context(name + if (SkyblockState.profileType == ProfileType.IRONMAN) " · Ironman" else "",
            area, !home && IslandChestSource in sources, LocationApi.inDungeon, sources.map { it.coverage().long })
        if (rows !== latest || active != sources || context != snapshot) {
            active = sources
            rows = latest
            context = snapshot
            tree.invalidate()
        }
        sections.position.value = if (home) Minecraft.getInstance().player?.blockPosition()?.asLong() else null
        sections.refresh()
        if (planner) forge.refresh()
    }

    private fun switchMode(toForge: Boolean) {
        if (planner == toForge || (toForge && !Forge.enabled())) return
        tree.setFocus(null, false)
        planner = toForge
        Forge.setMode(if (planner) "forge" else "search")
        if (planner) forge.refresh() else tree.requestFocus(SEARCH, false)
        tree.invalidate()
    }

    private fun showInSearch(row: SearchRow) {
        query.value = row.name
        chooseSource(ALL)
        select(row.key)
        switchMode(false)
    }

    private fun select(key: String?) {
        scrolls.reset("detail")
        selected.value = key
    }

    private fun chooseSource(id: String) {
        scrolls.reset("results")
        filter.value = id
        tree.requestFocus(SEARCH, false)
    }

    private fun clearSearch() {
        scrolls.reset("results")
        query.value = ""
        tree.requestFocus(SEARCH, false)
    }

    private fun matched(source: String, term: String) = SearchEverywhere.index.search(term,
        if (source == ALL) active.map { it.id } else listOf(source))

    override fun KitBuilder.build() {
        val scope = context ?: return
        center {
            window("Search everywhere", icon("search"), actions = {
                if (active.isNotEmpty()) segmented(listOf("Search", "Forge"), if (planner) 1 else 0, "Mode") {
                    switchMode(it == 1)
                }.tooltip("Ctrl+Tab switches between Search and Forge")
                kbd(KeyCombo.label(cfg.islandChests.searchKey).ifEmpty { "Unbound" })
            }, onClose = ::onClose, scrolls = false, footer = {
                if (planner) forge.footer(this) else searchFooter()
            }) {
                row(gap = 10) {
                    chip(scope.name, Tokens.Accent.LIGHT, dot = true)
                    if (planner) forge.status(this) else {
                        val place = scope.area + if (scope.away) " · island chests from cache" else ""
                        text(place, Tokens.Type.DETAIL, if (scope.away) Tokens.State.WARN else Tokens.Text.DIM).grow()
                    }
                }
                if (planner) forge.body(this) else searchBody()
            }.sized(minOf(tree.width - 32, 1160), minOf(tree.height - 32, 720)).enter(Enter.WINDOW)
        }
    }

    private fun KitBuilder.searchFooter() {
        val note = "Last known contents · Open containers to refresh them; [Sacks] messages also update sack counts."
        text(note, Tokens.Type.SMALL).grow().tooltip(note)
        if (active.isNotEmpty()) keyHint("Ctrl", "Tab", action = "Forge")
        keyHint("Tab", action = "Source")
        keyHint("Enter", action = "First result")
        scope { keyHint("Esc", action = if (selected.value != null) "Clear selection" else "Close") }
    }

    private fun KitBuilder.searchBody() {
        row(gap = 16, align = Align.STRETCH) {
            column(gap = 10) {
                row(gap = 8) {
                    textField(query, "Search all items…", icon("search")) { scrolls.reset("results") }
                        .key(SEARCH).grow().label("Search all items")
                        .onSubmit { term -> matched(filter.peek(), term).firstOrNull()?.let { select(it.key) } }
                        .autoFocus = true
                    kbd("/").tooltip("Focus search")
                }
                scope(gap = 10) { results() }.grow()
                flow(gap = 12, rowGap = 3) {
                    for (source in active) {
                        val coverage = source.coverage()
                        row(gap = 5) {
                            dot(source.color, false)
                            text(coverage.short, Tokens.Type.SMALL, if (coverage.none) Tokens.State.WARN else Tokens.Text.DIM)
                        }.tooltip(coverage.long)
                    }
                }
            }.grow(1.05f)
            surface(SurfaceStyle.TILE) {
                scope {
                    val key = selected.value
                    val item = if (key == null) null else rows.firstOrNull { it.key == key }
                    scrolls.pane("detail", scroll {
                        column(gap = 12) {
                            if (item == null) overview() else details(item)
                        }.pad(0, 0, 10, 0)
                    }).grow()
                }.grow()
            }.pad(16).grow()
        }.key("search:$profile").grow()
    }

    private fun KitBuilder.results() {
        val term = query.value
        val source = filter.value
        val filtered = if (source == ALL) active else active.filter { it.id == source }
        val matches = matched(source, term)
        flow {
            choiceChip("All", source == ALL, note = matched(ALL, term).size.toString()) { chooseSource(ALL) }
            for (s in active) {
                val count = if (s.entries().isEmpty()) "-" else matched(s.id, term).size.toString()
                choiceChip(s.label, source == s.id, note = count) { chooseSource(s.id) }.key(s.id)
            }
        }
        row {
            caption(if (term.isBlank()) "Everything you have seen" else plural(matches.size, "matching item")).grow()
            caption("Total", Tokens.Text.DIM)
        }.padHV(8, 0)
        if (matches.isEmpty()) {
            scroll {
                column(gap = 10, align = Align.CENTER, justify = Justify.CENTER) { emptyResults(filtered, term.trim()) }
                    .pad(12).grow()
            }.key("empty:$source").grow()
        } else {
            val ids = filtered.map { it.id }
            val chosen = selected.value
            sections.position.value
            scrolls.pane("results", virtualList(matches.size, estimate = 52, gap = 3, key = { matches[it].key }) { i ->
                val result = matches[i]
                box(Tokens.Radius.ROW, if (result.key == chosen) SELECTED else 0,
                    ring = if (result.key == chosen) SELECTED_EDGE else 0, hoverFill = Tokens.Surface.CONTROL, gap = 10) {
                    itemIcon(stack(result), 24)
                    column(gap = 4) {
                        text(result.name, Tokens.Type.TOOL_TITLE, SearchItems.color(result.item))
                        row(gap = 8) {
                            for (s in filtered) {
                                val hits = result.hitsIn(s.id)
                                if (hits.isEmpty()) continue
                                val where = s.where(hits)
                                row(gap = 4) {
                                    dot(s.color, false)
                                    text(where, Tokens.Type.SMALL).shrinks()
                                }.shrinks().tooltip(where)
                            }
                        }
                    }.grow()
                    text(SearchItems.number(result.total(ids)), Tokens.Type.TITLE)
                }.padHV(9, 8).fixedHeight(52).label(result.name).onClick { select(result.key) }
            }).pad(0, 0, 8, 0).grow()
        }
    }

    private fun KitBuilder.emptyResults(filtered: List<SearchSource>, term: String) {
        val noData = filtered.none { it.entries().isNotEmpty() } || term.isEmpty()
        val single = filtered.singleOrNull()
        if (active.isEmpty()) {
            text("Nothing to search yet", Tokens.Type.TITLE)
            text("Turn on Island chests, Storage overlay or Search sacks in /soul.", wrap = true)
            return
        }
        if (noData && single != null) {
            text(single.emptyTitle, Tokens.Type.TITLE)
            text(single.emptyText.replace('\n', ' '), wrap = true)
        } else {
            text(if (noData) "Nothing seen yet" else "No matches for \"$term\"", Tokens.Type.TITLE)
            if (noData) text("Open containers once to remember their contents on this profile.", wrap = true)
            for (s in filtered) row(gap = 6) {
                dot(s.color, false)
                text(if (s.entries().isEmpty()) "${s.label}: nothing seen yet" else s.searched(), Tokens.Type.DETAIL, wrap = true).shrinks()
            }
        }
        val elsewhere = if (filter.peek() == ALL) 0 else matched(ALL, term).size
        if (elsewhere > 0) link("${plural(elsewhere, "match", "matches")} in other sources · Show all") { chooseSource(ALL) }
        if (term.isNotEmpty()) {
            text("Only remembered contents and known counts are searchable.", Tokens.Type.DETAIL, wrap = true)
            button("Clear search", onClick = ::clearSearch)
        }
    }

    private fun KitBuilder.overview() {
        caption("Sources")
        text("Find it, wherever it is.", Tokens.Type.PAGE_TITLE)
        text("Choose a result to see where it is and how much each source holds.", wrap = true)
        for (s in active) {
            val coverage = s.coverage()
            box(Tokens.Radius.CONTROL, Tokens.Surface.TILE, Tokens.Border.TILE, hoverFill = Tokens.Surface.CONTROL, gap = 10) {
                dot(s.color, false)
                column(gap = 4) {
                    text(s.label, Tokens.Type.TOOL_TITLE)
                    text(coverage.long, Tokens.Type.DETAIL, if (coverage.none) Tokens.State.WARN else Tokens.Text.DIM, wrap = true)
                }.grow()
                icon(icon("right"), 14)
            }.pad(12).key(s.id).label(s.label).onClick { chooseSource(s.id) }
        }
        text("Only remembered contents and known counts. No scanning or automatic opening.", Tokens.Type.SMALL, wrap = true)
    }

    private fun KitBuilder.details(item: SearchRow) {
        val sources = active.filter { item.has(it.id) }
        row(gap = 12) {
            itemIcon(stack(item), 32)
            column(gap = 4) {
                caption(if (sources.size == 1) "Last seen in ${sources.first().label}" else "Seen in ${sources.size} sources")
                text(item.name, Tokens.Type.HEADING, SearchItems.color(item.item), wrap = true).breakAnywhere = true
            }.grow()
            iconButton(icon("close"), "Clear selection") { select(null) }
        }
        row(gap = 14) {
            column(gap = 3) {
                text(SearchItems.number(item.total(sources.map { it.id })), Tokens.Type.PAGE_TITLE)
                text("Total seen", Tokens.Type.SMALL)
            }
            column(gap = 3, align = Align.END) {
                text(plural(sources.sumOf { item.hitsIn(it.id).size }, "place"), Tokens.Type.TITLE)
                text(sources.joinToString(" · ") { it.places(item.hitsIn(it.id).size) }, Tokens.Type.SMALL, wrap = true)
            }.grow()
        }
        separator()
        scope(gap = 8) {
            val stale = sections.build(this, item, sources)
            text(if (stale) "Older observations included. Items may have moved since."
                else "Last known contents, not a live inventory. See each source for when its counts were updated.",
                Tokens.Type.SMALL, if (stale) Tokens.State.WARN else Tokens.Text.DIM, wrap = true)
        }
    }

    private fun stack(row: SearchRow) = InventoryButtonIcons.stack(row.item.look ?: InventoryButtonIcons.ItemLook(row.item.material))

    override fun keyPressed(event: KeyEvent): Boolean {
        if (tree.hasOverlay) return super.keyPressed(event)
        val key = KitInput.key(event.key())
        val focus = tree.focused
        if (key == Keys.TAB && event.hasControlDown() && Forge.enabled()) {
            switchMode(!planner)
            return true
        }
        if (key == Keys.TAB && !planner && (focus is TextField || !tree.focusVisible)) {
            val ids = listOf(ALL) + active.map { it.id }
            val delta = if (event.hasShiftDown()) -1 else 1
            chooseSource(ids[Math.floorMod(ids.indexOf(filter.peek()) + delta, ids.size)])
            return true
        }
        if (event.key() == InputConstants.KEY_SLASH && focus !is TextField && (!planner || forge.picking)) {
            tree.requestFocus(if (planner) ForgeTab.SEARCH else SEARCH, false)
            return true
        }
        if ((key == Keys.ENTER || key == Keys.KP_ENTER) && focus !is TextField && !tree.focusVisible) {
            if (!planner) {
                matched(filter.peek(), query.peek()).firstOrNull()?.let { select(it.key) }
                return true
            }
            if (forge.picking) return forge.previewFirst()
        }
        if (focus != null && focus !is TextField && VirtualList.handleKey(focus, key)) return true
        return super.keyPressed(event)
    }

    private companion object {
        const val ALL = "all"
        const val SEARCH = "item-search"
        const val SELECTED = 0x293B82F6
        const val SELECTED_EDGE = 0x663B82F6
    }
}
