package com.soulreturns.features.storage

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.cfg
import com.soulreturns.features.islandchests.groupKey
import com.soulreturns.features.search.SearchEverywhere
import com.soulreturns.features.search.SearchItems
import com.soulreturns.soulkit.color.Chroma
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.motion.Motion
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.scale.SoulUi
import com.soulreturns.soulkit.theme.ShadowStyle
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.ChipStyle
import com.soulreturns.soulkit.ui.Flex
import com.soulreturns.soulkit.ui.Justify
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitDraw
import com.soulreturns.soulkit.ui.KitHost
import com.soulreturns.soulkit.ui.KitInput
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.Keys
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.Placement
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.Scroll
import com.soulreturns.soulkit.ui.ScrollState
import com.soulreturns.soulkit.ui.Spinner
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.TextField
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
import com.soulreturns.soulkit.ui.label
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.onClick
import com.soulreturns.soulkit.ui.pad
import com.soulreturns.soulkit.ui.popover
import com.soulreturns.soulkit.ui.segmented
import com.soulreturns.soulkit.ui.separator
import com.soulreturns.soulkit.ui.shrinks
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.textField
import com.soulreturns.soulkit.ui.tooltip
import com.soulreturns.ui.SlotMark
import com.soulreturns.util.KeyCombo
//? if >=26.4 {
/*import com.soulreturns.soulkit.render.GuiPipelines
import com.soulreturns.features.darkui.DarkUi
import net.minecraft.client.gui.components.inventory.SlotWidget
import net.minecraft.world.inventory.ContainerInput
*///?}
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import java.util.IdentityHashMap
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** The wall hosts SoulKit chrome but reprojects only the original [ChestMenu]'s real slots for vanilla input. */
class StorageOverlayScreen(menu: ChestMenu, inventory: Inventory, title: Component) : ContainerScreen(menu, inventory, title) {
    /** What survives a page switch (a new screen for the new menu) and a reopen on the same profile. */
    private class ViewState(val scope: String?) {
        var query = ""
        var filter = "all"
        var scroll = 0f
        var lastOpen: StoragePageId? = null
        val hits = StorageSearchHits<StoragePageId, ItemStack>()
    }

    /** A card of the wall: a page (remembered, API preview or not viewed yet), or an empty or locked backpack slot. */
    private class Entry(val page: StoragePageView?, val closed: StorageClosedSlot?) {
        val id: StoragePageId get() = page?.id ?: closed!!.id
        val label: String get() = page?.label ?: "Backpack ${closed!!.id.index}"
        /** Rows of known contents, or null for a placeholder. */
        val rows: Int? get() = page?.takeIf { it.items != null }?.rows
    }

    companion object {
        private var remembered: ViewState? = null
        private val formatting = Regex("§.")
        private val FILTER_IDS = listOf("all", "ender", "backpack")
        private val FILTER_LABELS = listOf("All", "Ender Chest", "Backpacks")
        private const val MENU_KEY = "storage-settings"
        private const val ACCENT = Tokens.Accent.BASE
        private const val HIT_RING = 0xFF60A5FA.toInt()
        private const val MARK = 0xFF72BBFF.toInt()
        private const val CELL = 0x47000000
        private const val CELL_RING = 0x09FFFFFF
        private const val CELL_HOVER_OPEN = 0x2E93C5FD
        private const val DIM = 0xC8121317.toInt()
        private val NAME = TypeStyle(12f, 600, 0f, false, 15f)
        private val COUNT = TypeStyle(10.5f, 600, 0f, false, 13f)
        private val PLACEHOLDER = TypeStyle(12.5f, 400, 0f, false, 16f)
        private val PLACEHOLDER_NAME = TypeStyle(12.5f, 600, 0f, false, 16f)
        private val CARD_SHADOW = ShadowStyle(20f, 50f, 0x73000000)

        internal fun endSearchSession() {
            remembered?.hits?.clear()
            remembered?.lastOpen = null
        }

        private fun backpackColor(label: String): Int = when {
            label.startsWith("Jumbo", ignoreCase = true) -> 0xFFC0843C.toInt()
            label.startsWith("Greater", ignoreCase = true) -> 0xFF5AA0E0.toInt()
            label.startsWith("Large", ignoreCase = true) -> 0xFFD4B04A.toInt()
            label.startsWith("Medium", ignoreCase = true) -> 0xFFA0A0A0.toInt()
            label.startsWith("Small", ignoreCase = true) -> 0xFF8E7B66.toInt()
            else -> 0xFF9C7A55.toInt()
        }
    }

    private val view = StorageOverlay.scopeKey().let { key ->
        remembered?.takeIf { key != null && it.scope == key } ?: ViewState(key).also { remembered = it }
    }

    // ---------------------------------------------------------------- tree state
    private val query = state(view.query)
    private val filter = state(view.filter)
    private val showEmpty = state(cfg.storageOverlay.showEmpty)
    private val names = state(cfg.storageOverlay.pageNames)
    private val hideMiss = state(cfg.storageOverlay.hideUnmatched)
    /** Bumped when what the wall shows changed outside the tree (pages, pending switch, readiness, search mark). */
    private val rev = state(0)
    private val message = state("")
    private val frame = state(StorageOverlayLayout.frame(1, 1, 3, 1f, 0))

    private val tree = KitTree { build() }
    private val host = KitHost(tree, this)

    // ---------------------------------------------------------------- nodes of the last build
    private var windowNode: Node? = null
    private var dockNode: Node? = null
    private var wallScroll: Scroll? = null
    private var inventoryNode: Node? = null
    private var searchField: TextField? = null
    private var menuNode: Node? = null
    private val cards = ArrayList<PageCard>()
    private var openGrid: SlotGrid? = null

    // ---------------------------------------------------------------- frame bookkeeping
    private val nativeCoordinates = HashMap<Long, Int>(menu.slots.size)
    private val searchText = IdentityHashMap<ItemStack, String>()
    private var indexedPages: List<StoragePageView>? = null
    private var seenPages: List<StoragePageView>? = null
    private var seenClosed: List<StorageClosedSlot>? = null
    private var seenPending: StoragePageId? = null
    private var seenMark: StorageOverlay.SearchMark? = null
    private var seenReady = false
    private var seenCanNavigate = false
    private var layoutDirty = true
    private var layoutWidth = 0
    private var layoutHeight = 0
    private var layoutFactor = 0f
    private var layoutColumns = 0
    private var nativeItemScale = 1f
    private var mx = 0.0
    private var my = 0.0
    private var mouseX = 0
    private var mouseY = 0
    private var restored = false
    private var revealed = false
    private var toTop = false
    private var pointerInWall = false
    private var nativeButton: Int? = null
    private var chromeButton: Int? = null
    private var escapeDown = false
    private var suppressSearchSlash = false
    private var searchMark: StorageOverlay.SearchMark? = null
    private var markKey: StorageOverlay.SearchMark? = null
    private val markCache = IdentityHashMap<ItemStack, Boolean>()
    /** The window and the dock row in Soul px: what counts as inside the overlay (clicks elsewhere drop the cursor). */
    private var panel = StorageOverlayLayout.Rect(0, 0, 0, 0)

    /**
     * The overlay in GUI px, REI's screen bounds for this screen (`StorageReiPlugin`): REI places its side panels,
     * its notice box and its search bar around this instead of the vanilla chest frame hidden under the wall.
     */
    internal var guiPanel = StorageOverlayLayout.Rect(0, 0, 0, 0)
        private set
    /** GUI-px boxes REI keeps its item list out of: the window, the dock row and the open settings menu. A new list only when one moves. */
    internal var occupiedBoxes: List<StorageOverlayLayout.Rect> = emptyList()
        private set

    init {
        for (slot in menu.slots) nativeCoordinates[coordinateKey(slot.x, slot.y)] = slot.index
        view.hits.query(view.query.trim())
    }

    private fun coordinateKey(x: Int, y: Int) = (x.toLong() shl 32) xor (y.toLong() and 0xffffffffL)
    private fun ready() = StorageOverlay.interactionReady(menu)
    private fun showingOpen(page: StoragePageView): Boolean =
        page.open || (seenPending != null && page.id == view.lastOpen)
    private fun searchFocused() = tree.focused?.takesText == true

    private fun matches(stack: ItemStack): Boolean {
        if (stack.isEmpty) return false
        val q = view.hits.query
        if (q.isEmpty()) return true
        val text = searchText.getOrPut(stack) {
            buildString {
                append(stack.hoverName.string)
                for (line in stack.get(DataComponents.LORE)?.lines().orEmpty()) { append('\n'); append(line.string) }
            }.replace(formatting, "")
        }
        return text.contains(q, ignoreCase = true)
    }

    private fun hitsOf(page: StoragePageView): StorageSearchHits.Page? = view.hits.of(page.id, page.items, ::matches)

    /**
     * The cards in wall order: the filter, empty pages only with Empty & locked on (never the open or opening page),
     * and while [searching] with Hide pages without a match on, only pages with a hit (the open page always stays).
     * Unknown pages are not empty pages.
     */
    private fun entries(hide: Boolean): List<Entry> {
        val kind = filter.peek()
        val empty = showEmpty.peek()
        val out = ArrayList<Entry>()
        for (page in StorageOverlay.pages()) {
            if (kind != "all" && page.id.kind != kind) continue
            val keep = showingOpen(page) || page.id == seenPending
            val knownEmpty = page.items?.all { it.isEmpty } == true
            if (showStoragePage(keep, empty, knownEmpty, hitsOf(page)?.count ?: 0, hide)) out.add(Entry(page, null))
        }
        if (empty && !hide && kind != "ender") {
            for (slot in StorageOverlay.closedSlots()) out.add(Entry(null, slot))
            out.sortWith(compareBy<Entry>({ if (it.id.kind == "ender") 0 else 1 }, { it.id.index }))
        }
        return out
    }

    // ---------------------------------------------------------------- per frame

    /** Notices what changed outside the tree since the last frame and sizes the overlay for the screen. */
    private fun sync() {
        val pages = StorageOverlay.pages()
        val closed = StorageOverlay.closedSlots()
        val pending = StorageOverlay.pendingPage()
        val mark = StorageOverlay.searchMark()
        val ready = ready()
        val canNavigate = StorageOverlay.canNavigate(this)
        if (indexedPages !== pages) { searchText.clear(); markCache.clear(); indexedPages = pages }
        if (pages !== seenPages || closed !== seenClosed || pending != seenPending || mark !== seenMark || ready != seenReady || canNavigate != seenCanNavigate) {
            view.lastOpen = pages.firstOrNull { it.open }?.id ?: view.lastOpen
            seenPages = pages; seenClosed = closed; seenPending = pending; seenMark = mark; seenReady = ready; seenCanNavigate = canNavigate
            layoutDirty = true
            rev.update { it + 1 }
        }
        searchMark = mark
        val factor = host.factor()
        nativeItemScale = 1f / factor
        val uiWidth = (width / factor).toInt()
        val uiHeight = (height / factor).toInt()
        val columns = cfg.storageOverlay.columns
        if (layoutDirty || uiWidth != layoutWidth || uiHeight != layoutHeight || factor != layoutFactor || columns != layoutColumns) {
            layoutDirty = false
            layoutWidth = uiWidth
            layoutHeight = uiHeight
            layoutFactor = factor
            layoutColumns = columns
            val slot = StorageOverlayLayout.slot(factor)
            val shown = entries(hide = false)
            val heights = IntArray(shown.size) { StorageOverlayLayout.cardHeight(shown[it].rows, names.peek(), slot) }
            val fitting = StorageOverlayLayout.columnsFor(uiWidth, columns, slot)
            frame.value = StorageOverlayLayout.frame(uiWidth, uiHeight, columns, factor, StorageOverlayLayout.wallHeight(heights, fitting), mark != null)
        }
    }

    /** Before drawing: the restored or reset wall position, the open page in view, the native hover, card tooltips. */
    private fun prepare(uiWidth: Int, uiHeight: Int) {
        tree.update(uiWidth, uiHeight)
        val scroll = wallScroll?.state as? ScrollState
        if (scroll != null) {
            if (!restored) { scroll.jumpTo(view.scroll); restored = true }
            if (toTop) { scroll.jumpTo(0f); toTop = false }
            val open = cards.firstOrNull { it.entry.page?.open == true }
            if (!revealed && open != null) {
                revealed = true
                val wall = wallScroll!!
                val top = wall.contentY + scroll.target
                val bottom = top + wall.contentH
                if (open.h > wall.contentH) {
                    if (open.y >= bottom || open.y + open.h <= top) scroll.jumpTo((open.y - wall.contentY).toFloat())
                } else if (open.y < top || open.y + open.h > bottom) {
                    wall.reveal(open.y, open.y + open.h)
                }
            }
        }
        pointerInWall = wallBox()?.contains(mx, my) == true && !tree.hasOverlay
    }

    /** The wall's scroll box in Soul px (the scroll is not inside another, so its box is where it shows). */
    private fun wallBox(): StorageOverlayLayout.Rect? = wallScroll?.takeIf { it.tree != null }?.let { StorageOverlayLayout.Rect(it.x, it.y, it.w, it.h) }

    /** The item under the pointer in [card]'s grid (live or remembered), or null. */
    private fun itemUnder(card: PageCard): ItemStack? {
        val grid = card.grid ?: return null
        val index = grid.indexAt(mx, my) ?: return null
        val live = if (grid.page.open && ready()) menu.slots.getOrNull(9 + index)?.item else null
        return (live ?: grid.page.items?.getOrNull(index))?.takeUnless { it.isEmpty }
    }

    private fun afterFrame() {
        (wallScroll?.state as? ScrollState)?.let { view.scroll = it.target }
        val window = windowNode?.takeIf { it.tree != null } ?: return
        val dock = dockNode?.takeIf { it.tree != null } ?: return
        val left = min(window.x, dock.x)
        val right = max(window.x + window.w, dock.x + dock.w)
        panel = StorageOverlayLayout.Rect(left, window.y, right - left, dock.y + dock.h - window.y)
        val menuBox = menuNode?.parent?.takeIf { it.tree != null && tree.openOverlays.any { o -> o.key == MENU_KEY } }
        val scale = host.factor()
        val nextPanel = guiBox(panel.x, panel.y, panel.width, panel.height, scale)
        val boxes = buildList {
            add(guiBox(window.x, window.y, window.w, window.h, scale))
            add(guiBox(dock.x, dock.y, dock.w, dock.h, scale))
            if (menuBox != null) add(guiBox(menuBox.x, menuBox.y, menuBox.w, menuBox.h, scale))
        }
        if (nextPanel != guiPanel) guiPanel = nextPanel
        if (boxes != occupiedBoxes) occupiedBoxes = boxes
    }

    private fun guiBox(x: Int, y: Int, w: Int, h: Int, scale: Float): StorageOverlayLayout.Rect {
        val gx = floor(x * scale).toInt(); val gy = floor(y * scale).toInt()
        return StorageOverlayLayout.Rect(gx, gy, ceil((x + w) * scale).toInt() - gx, ceil((y + h) * scale).toInt() - gy)
    }

    //? if >=26.4 {
    /*override fun extractBackground(graphics: GuiGraphicsExtractor) {
        backdrop(graphics)
    }
    *///?} else {
    override fun extractBackground(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        backdrop(g)
    }
    //?}

    /** The world stays blurred without dimming or tinting it. */
    private fun backdrop(g: GuiGraphicsExtractor) {
        if (!tree.overlayBlur) extractBlurredBackground(g)
    }

    //? if >=26.4 {
    /*override fun extractContents(graphics: GuiGraphicsExtractor) {
        val g = graphics
        val mouseX = g.mouseX()
        val mouseY = g.mouseY()
    *///?} else {
    override fun extractContents(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
    //?}
        host.maxFactor = StorageOverlayLayout.fitFactor(width, height, SoulUi.factor())
        val factor = host.factor()
        this.mouseX = mouseX; this.mouseY = mouseY
        mx = mouseX / factor.toDouble(); my = mouseY / factor.toDouble()
        sync()
        prepare((width / factor).toInt(), (height / factor).toInt())
        //? if >=26.4 {
        /*// Keep vanilla's drag-split preview, now that the slot widgets can hit their laid-out cells.
        if (ready()) extractSlots(g)
        *///?} else {
        hoveredSlot = nativeSlotAt(mx, my)
        //?}
        host.frame(g, width, height, mouseX, mouseY)
        afterFrame()
    }

    // ---------------------------------------------------------------- the tree

    private fun KitBuilder.build() {
        val f = frame.value
        column(align = Align.CENTER) {
            windowNode = surface(SurfaceStyle.WINDOW) {
                wallScroll = scroll {
                    scope { wall(f) }.pad(StorageOverlayLayout.WALL_PAD_LEFT, StorageOverlayLayout.WALL_PAD_TOP,
                        StorageOverlayLayout.SCROLL_GUTTER, StorageOverlayLayout.WALL_PAD_BOTTOM)
                }.key("wall").fixedHeight(f.wallHeight)
            }.pad(StorageOverlayLayout.WINDOW_PAD_LEFT, StorageOverlayLayout.WINDOW_PAD_TOP,
                StorageOverlayLayout.WINDOW_PAD_RIGHT, StorageOverlayLayout.WINDOW_PAD_BOTTOM).fixedWidth(f.window.width)
            gap(h = StorageOverlayLayout.GROUP_GAP)
            dockNode = if (f.beside) {
                row(gap = StorageOverlayLayout.GROUP_GAP, align = Align.START, justify = Justify.CENTER) {
                    scope(align = Align.END) { tools() }.fixedWidth(f.flank)
                    inventory(f.slot)
                    searchControls(f, f.flank)
                }.fixedWidth(f.dockWidth)
            } else {
                column(gap = StorageOverlayLayout.CONTROLS_GAP, align = Align.CENTER) {
                    row(gap = StorageOverlayLayout.GROUP_GAP, align = Align.START) {
                        scope(align = Align.END) { tools() }.fixedWidth(StorageOverlayLayout.TOOLS_WIDTH)
                        searchControls(f, f.searchWidth)
                    }
                    inventory(f.slot)
                }.fixedWidth(f.dockWidth)
            }
        }.pad(0, f.top, 0, 0)
    }

    private fun KitBuilder.inventory(slot: Float) {
        add(GlassCard()) {
            inventoryNode = custom(StorageOverlayLayout.gridWidth(slot), StorageOverlayLayout.inventoryGridHeight(slot), Redraw.EVERY_FRAME) { d, n ->
                drawInventory(d, n, slot)
            }.label("Inventory")
        }.pad(StorageOverlayLayout.INVENTORY_PAD)
    }

    private fun KitBuilder.searchControls(f: StorageOverlayLayout.Frame, width: Int) {
        column(gap = StorageOverlayLayout.CONTROLS_GAP) {
            search(f.searchWidth)
            if (f.statusHeight > 0) {
                scroll { scope(gap = StorageOverlayLayout.CONTROLS_GAP) { status(f.searchWidth) } }
                    .key("status").sized(f.searchWidth, f.statusHeight)
            }
        }.fixedWidth(width)
    }

    /** The page wall: one card per entry in a grid of the frame's columns. */
    private fun KitBuilder.wall(f: StorageOverlayLayout.Frame) {
        rev.value
        val q = query.value.trim()
        filter.value; showEmpty.value
        val withNames = names.value
        val hide = hideMiss.value
        cards.clear()
        openGrid = null
        val searching = q.isNotEmpty()
        val shown = entries(searching && hide)
        if (shown.isEmpty()) {
            column(gap = 6, align = Align.CENTER) {
                text(if (searching) "No remembered matches" else "No pages to show yet", Tokens.Type.LABEL, 0xFFAAAAAA.toInt())
                text(if (searching) "Unopened pages are not searched." else "Pages you open show up here.", Tokens.Type.SMALL, Tokens.Text.SECONDARY, wrap = true)
            }.also { it.justify = Justify.CENTER }.fixedHeight(StorageOverlayLayout.EMPTY_WALL)
            return
        }
        column(gap = StorageOverlayLayout.CARD_GAP, align = Align.START) {
            for (start in shown.indices step f.columns) {
                row(gap = StorageOverlayLayout.CARD_GAP, align = Align.START) {
                    for (i in start until min(start + f.columns, shown.size)) card(shown[i], f, withNames, searching)
                }.key("row:$start")
            }
        }
    }

    private fun KitBuilder.card(entry: Entry, f: StorageOverlayLayout.Frame, withNames: Boolean, searching: Boolean) {
        val slot = f.slot
        val page = entry.page
        val open = page != null && showingOpen(page)
        val opening = page != null && page.id == seenPending
        val hits = if (searching && page != null) hitsOf(page) else null
        val known = page?.items != null
        val miss = searching && (hits?.count ?: 0) == 0
        val badge = if (searching && known && !withNames) hits?.count ?: 0 else -1
        val card = PageCard(entry, open, opening, miss, badge)
        add(card) {
            if (withNames) {
                header(entry, hits, open, opening, miss, searching, StorageOverlayLayout.headerWraps(slot))
                gap(h = StorageOverlayLayout.HEADER_GAP)
            }
            if (page != null && page.items != null) {
                card.grid = add(SlotGrid(page, slot, hits, searching, page.id == searchMark?.page)).also { if (page.open) openGrid = it }
            } else {
                placeholder(entry, slot, withNames)
            }
        }.pad(StorageOverlayLayout.CARD_PAD_X, StorageOverlayLayout.CARD_PAD_Y, StorageOverlayLayout.CARD_PAD_X, StorageOverlayLayout.CARD_PAD_Y)
            .fixedWidth(f.cardWidth).key("${entry.id.kind}:${entry.id.index}")
        card.label = when {
            opening -> "${entry.label}, opening"
            open -> "${entry.label}, open"
            page?.preview == true -> "${entry.label}, API preview"
            entry.closed != null -> "${entry.label}, ${if (entry.closed.locked) "locked" else "no backpack"}"
            else -> entry.label
        }
        if (page != null && !open && !opening && seenCanNavigate) card.onClick = { openPage(page.id) }
        cards.add(card)
    }

    private fun KitBuilder.header(entry: Entry, hits: StorageSearchHits.Page?, open: Boolean, opening: Boolean, miss: Boolean, searching: Boolean, wrap: Boolean) {
        val fade = if (miss && !open && !opening) 0.65f else 1f
        val page = entry.page
        val title: KitBuilder.() -> Unit = {
            val ender = entry.id.kind == "ender"
            val tint = if (ender) 0xFF65D6BE.toInt() else backpackColor(entry.label)
            icon(icon(if (ender) "chest" else "box"), 15, alpha(tint, fade))
            text(entry.label, NAME, alpha(Tokens.Text.STRONG, fade)).grow().shrinks()
        }
        val state: KitBuilder.() -> Unit = {
            when {
                opening -> chip("Opening…", ACCENT, textColor = Tokens.Accent.LIGHT)
                open -> chip("Open", ACCENT, textColor = Tokens.Accent.LIGHT)
                page?.preview == true -> chip("API", 0xFFAAB0BB.toInt()).tooltip("From the SkyBlock API, not opened yet")
            }
            if (wrap) spacer().grow()
            val items = page?.items
            if (items != null) {
                if (searching) {
                    val count = hits?.count ?: 0
                    if (count > 0) badge(count).also { it.enter = null } else text("0", COUNT, Tokens.Text.FAINT)
                } else {
                    text("${items.count { !it.isEmpty }}/${page.rows * 9}", Tokens.Type.SMALL, alpha(Tokens.Text.SECONDARY, fade))
                }
            }
        }
        if (wrap) {
            row(gap = 4, block = title).fixedHeight(StorageOverlayLayout.HEADER_ROW)
            row(gap = 4, block = state).fixedHeight(StorageOverlayLayout.HEADER_ROW)
        } else {
            row(gap = 4) {
                title()
                state()
            }.fixedHeight(StorageOverlayLayout.HEADER_ROW)
        }
    }

    private fun KitBuilder.placeholder(entry: Entry, slot: Float, withNames: Boolean) {
        val locked = entry.closed?.locked == true
        val (title, sub) = when {
            entry.closed == null -> "Not viewed yet" to "Click to open"
            locked -> "Locked" to "Unlock it in Manage storage"
            else -> "No backpack" to "Put one in through Manage storage"
        }
        column(gap = 3, align = Align.CENTER) {
            if (!withNames) text(entry.label, PLACEHOLDER_NAME, Tokens.Text.SECONDARY).shrinks()
            text(title, PLACEHOLDER, Tokens.Text.STRONG)
            text(sub, Tokens.Type.SMALL, if (entry.closed == null) Tokens.Accent.LABEL else Tokens.Text.SECONDARY, wrap = true, maxLines = 2)
        }.also { it.justify = Justify.CENTER }
            .sized(StorageOverlayLayout.gridWidth(slot), StorageOverlayLayout.gridHeight(StorageOverlayLayout.PLACEHOLDER_ROWS, slot))
    }

    /** Left of the inventory: the active filter as a chip (a click clears it) and the settings cog with its menu. */
    private fun KitBuilder.tools() {
        row(gap = 8) {
            val kind = filter.value
            if (kind != "all") {
                chip("${FILTER_LABELS[FILTER_IDS.indexOf(kind)]} ×", ACCENT, style = ChipStyle.STATUS, textColor = Tokens.Accent.LIGHT)
                    .tooltip("Show all pages").onClick { setFilter("all") }
            }
            iconButton(icon("gear"), "Storage settings") {}.also { it.filled = true; it.tooltip = null }
                .sized(34, 34).popover(Placement.ABOVE_END, MENU_KEY) { settingsMenu() }
        }
    }

    private fun KitBuilder.settingsMenu() {
        menuNode = scroll {
            column(gap = 2) {
                caption("Show").pad(4, 0, 4, 4)
                segmented(FILTER_LABELS, FILTER_IDS.indexOf(filter.value), "Pages") { setFilter(FILTER_IDS[it]) }
                gap(h = 4)
                listRow("Empty & locked pages", icon = icon("eye"), trailing = { toggle(showEmpty, "Empty & locked pages") { setEmpty(it) } }) {
                    setEmpty(!showEmpty.peek())
                }
                listRow("Page names", icon = icon("tag"), trailing = { toggle(names, "Page names") { setNames(it) } }) {
                    setNames(!names.peek())
                }
                listRow("Hide pages without a match", icon = icon("search"), trailing = { toggle(hideMiss, "Hide pages without a match") { setHide(it) } }) {
                    setHide(!hideMiss.peek())
                }
                separator()
                listRow("Manage storage", icon = icon("box"), trailing = { text("Hypixel's menu", Tokens.Type.SMALL, Tokens.Text.SECONDARY) }) {
                    tree.close(MENU_KEY)
                    message.value = when {
                        !menu.carried.isEmpty -> "Place the held item before managing storage."
                        nativeButton != null -> "Finish moving the item first."
                        StorageOverlay.manage() -> ""
                        else -> "Storage management is not available here."
                    }
                }
            }.pad(0, 0, 9, 0)
        }.fixedWidth(256)
    }

    private fun KitBuilder.search(width: Int) {
        val inline = width >= StorageOverlayLayout.INLINE_SEARCH_WIDTH
        add(SearchPill()) {
            row(gap = 6) {
                icon(icon("search"), 14, Tokens.Text.SECONDARY)
                searchField = textField(query, if (inline) "Search all storage…" else "Search…") { onQuery(it) }
                    .also { it.bare = true; it.clearable = false }.label("Search all storage").grow().shrinks()
                if (inline) searchSummary()
            }.pad(10, 0, 8, 0).fixedHeight(StorageOverlayLayout.SEARCH_HEIGHT)
            if (!inline) row { searchSummary() }.pad(10, 0, 8, 0).fixedHeight(StorageOverlayLayout.SEARCH_SUMMARY_HEIGHT)
        }.fixedWidth(width).onClick { searchField?.let { tree.setFocus(it, false) } }
    }

    private fun KitBuilder.searchSummary() {
        scope {
            rev.value
            if (query.value.isBlank()) {
                kbd("Ctrl F")
            } else {
                var items = 0
                var pages = 0
                val kind = filter.value
                for (page in StorageOverlay.pages()) {
                    if (kind != "all" && page.id.kind != kind) continue
                    val count = hitsOf(page)?.count ?: 0
                    items += count
                    if (count > 0) pages++
                }
                text("$items ${if (items == 1) "item" else "items"} · $pages ${if (pages == 1) "page" else "pages"}", Tokens.Type.SMALL, Tokens.Accent.LABEL)
            }
        }
    }

    /** Under the search: where Search everywhere landed, and what the overlay refused (a page being opened shows a spinner on its card instead). */
    private fun KitBuilder.status(width: Int) {
        rev.value
        val note = message.value
        val mark = searchMark
        if (note.isNotEmpty()) {
            surface(SurfaceStyle.POPUP) {
                text(note, Tokens.Type.SMALL, Tokens.Text.PRIMARY, wrap = true)
            }.pad(7).fixedWidth(width)
        }
        if (mark != null) markCard(mark, width)
    }

    private fun KitBuilder.markCard(mark: StorageOverlay.SearchMark, width: Int) {
        val pages = StorageOverlay.pages()
        val label = pages.firstOrNull { it.id == mark.page }?.label ?: "this page"
        val marked = countMarked(mark, pages)
        add(GlassCard()) {
            row(gap = 8, align = Align.START) {
                custom(16, 16, Redraw.EVERY_FRAME) { d, n -> SearchItems.icon(d.g, mark.item, n.x, n.y, 16) }
                column(gap = 2) {
                    text(SearchItems.name(mark.item), NAME, SearchItems.color(mark.item)).shrinks()
                    text("${SearchItems.number(mark.count)} in $label · $marked ${if (marked == 1) "stack" else "stacks"} marked",
                        Tokens.Type.SMALL, 0xFFB9D5F8.toInt(), wrap = true)
                    text("${KeyCombo.label(cfg.islandChests.searchKey)} ${SearchEverywhere.backLabel()} · Esc Close", Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true)
                }.grow().shrinks()
            }
        }.pad(10).fixedWidth(width)
    }

    // ---------------------------------------------------------------- state changes

    private fun onQuery(text: String) {
        view.query = text
        view.hits.query(text.trim())
        toTop = true
        message.value = ""
    }

    private fun setFilter(kind: String) {
        layoutDirty = true
        filter.value = kind
        view.filter = kind
        toTop = true
    }

    private fun setEmpty(on: Boolean) {
        layoutDirty = true
        showEmpty.value = on
        ConfigManager.update { copy(storageOverlay = storageOverlay.copy(showEmpty = on)) }
    }

    private fun setNames(on: Boolean) {
        layoutDirty = true
        names.value = on
        ConfigManager.update { copy(storageOverlay = storageOverlay.copy(pageNames = on)) }
    }

    private fun setHide(on: Boolean) {
        hideMiss.value = on
        ConfigManager.update { copy(storageOverlay = storageOverlay.copy(hideUnmatched = on)) }
    }

    /** A card's click: the first click only asks for that page; switching needs an empty cursor. */
    private fun openPage(id: StoragePageId) {
        if (!StorageOverlay.canNavigate(this) || nativeButton != null) return
        if (!menu.carried.isEmpty) { message.value = "Place the held item before switching pages."; return }
        if (StorageOverlay.requestOpen(id)) message.value = "" else navigationFailed(StorageNavigation.Target.Page(id))
    }

    internal fun navigationFailed(target: StorageNavigation.Target) {
        message.value = when (target) {
            is StorageNavigation.Target.Page -> {
                val label = StorageOverlay.pages().firstOrNull { it.id == target.id }?.label
                if (label == null) "Couldn't open that page. Try again." else "Couldn't open $label. Try again."
            }
            StorageNavigation.Target.Management -> "Couldn't open the storage menu. Try again."
        }
    }

    // ---------------------------------------------------------------- search mark

    private fun markMatches(stack: ItemStack): Boolean {
        val mark = searchMark ?: return false
        if (stack.isEmpty) return false
        if (markKey !== mark) { markCache.clear(); markKey = mark }
        return markCache.getOrPut(stack) { SearchItems.of(stack)?.groupKey() == mark.itemKey }
    }

    private fun countMarked(mark: StorageOverlay.SearchMark, pages: List<StoragePageView>): Int {
        val page = pages.firstOrNull { it.id == mark.page } ?: return 0
        val live = page.open && ready()
        val items = page.items ?: return 0
        return (0 until page.rows * 9).count { slot ->
            markMatches(if (live) menu.slots.getOrNull(9 + slot)?.item ?: ItemStack.EMPTY else items.getOrNull(slot) ?: ItemStack.EMPTY)
        }
    }

    // ---------------------------------------------------------------- drawing slots

    /** One page's 9-wide grid of slot cells (18 GUI px each), drawn every frame: items are extracted afresh. */
    private inner class SlotGrid(
        val page: StoragePageView,
        val slot: Float,
        val hits: StorageSearchHits.Page?,
        val searching: Boolean,
        val marked: Boolean,
    ) : Node() {
        override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long =
            size(StorageOverlayLayout.gridWidth(slot), StorageOverlayLayout.gridHeight(page.rows, slot))

        override fun dynamic(now: Long): Boolean = true

        override fun drawSelf(d: KitDraw) = drawGrid(d, this)

        /** The cell at ([px], [py]) Soul px on screen, or null. */
        fun indexAt(px: Double, py: Double): Int? {
            if (tree == null) return null
            return StorageOverlayLayout.gridIndex(x.toFloat(), y - this@StorageOverlayScreen.tree.scrollAbove(this), px, py, page.rows, slot)
        }
    }

    private fun drawGrid(d: KitDraw, n: SlotGrid) {
        val g = d.g
        val page = n.page
        val items = page.items ?: return
        val live = page.open && ready()
        val slot = n.slot
        val scissor = d.scissor
        if (scissor != null) g.scissorStack.push(scissor)
        val px = d.pointerX
        val py = d.pointerY
        val pointer = d.hasPointer && pointerInWall
        val hits = n.hits
        // Lit cells glow onto their neighbours: glows first, then every cell over them.
        if (hits != null && hits.count > 0) {
            for (i in 0 until page.rows * 9) if (hits.hadHit(i)) {
                val cx = n.x + i % 9 * slot
                val cy = n.y + i / 9 * slot
                if (cy + slot <= d.viewTop || cy >= d.viewBottom || !matches(stackAt(items, live, i))) continue
                cellPose(g, cx, cy)
                d.glow(0, 0, 18, 18, 0f, 6f, d.color(ACCENT, 0.45f))
                g.pose().popMatrix()
            }
        }
        for (i in 0 until page.rows * 9) {
            val cx = n.x + i % 9 * slot
            val cy = n.y + i / 9 * slot
            if (cy + slot <= d.viewTop || cy >= d.viewBottom) continue
            val real = if (live) menu.slots.getOrNull(9 + i) else null
            val stack = stackAt(items, live, i)
            // A hit taken out just turns back into a plain cell; the page itself stays on the wall (fixed hits).
            val lit = hits != null && hits.hadHit(i) && hits.lit(i, matches(stack))
            val hovered = live && pointer && px >= cx && px < cx + slot && py >= cy && py < cy + slot
            cellPose(g, cx, cy)
            when {
                lit -> SoulPanel.draw(g, 0, 0, 18, 18, 0f, if (hovered) 0x523B82F6 else 0x383B82F6, HIT_RING, 0.75f, scissor)
                else -> SoulPanel.draw(g, 0, 0, 18, 18, 0f, if (hovered) CELL_HOVER_OPEN else CELL, CELL_RING, 0.5f, scissor)
            }
            // Search everywhere's match: the island chest locator's mark, behind the item.
            if (n.marked && markMatches(stack)) SlotMark.draw(g, 1, 1, MARK)
            if (real != null) drawRealSlot(g, real)
            else if (!stack.isEmpty) item(g, stack)
            if (n.searching && !lit) Chroma.fill(g, 0, 0, 18, 18, DIM)
            g.pose().popMatrix()
        }
        if (scissor != null) g.scissorStack.pop()
    }

    private fun stackAt(items: List<ItemStack>, live: Boolean, i: Int): ItemStack =
        (if (live) menu.slots.getOrNull(9 + i)?.item else null) ?: items.getOrNull(i) ?: ItemStack.EMPTY

    /** Pushes a pose at a cell's top-left in native GUI px: Soul's pose scale cancelled, so items keep their vanilla size. */
    private fun cellPose(g: GuiGraphicsExtractor, x: Float, y: Float) {
        g.pose().pushMatrix()
        g.pose().translate(x, y)
        g.pose().scale(nativeItemScale, nativeItemScale)
    }

    private fun item(g: GuiGraphicsExtractor, stack: ItemStack) {
        g.fakeItem(stack, 1, 1)
        g.itemDecorations(font, stack, 1, 1)
    }

    private fun drawRealSlot(g: GuiGraphicsExtractor, slot: Slot) {
        g.pose().pushMatrix()
        g.pose().translate(1f, 1f)
        //? if >=26.4 {
        /*drawSlot(g, slot)
        *///?} else {
        g.pose().translate(-slot.x.toFloat(), -slot.y.toFloat())
        super.extractSlot(g, slot, mouseX, mouseY)
        //?}
        g.pose().popMatrix()
    }

    private fun drawInventory(d: KitDraw, n: Node, slot: Float) {
        val g = d.g
        val interactive = ready()
        val overlay = tree.hasOverlay
        for (i in 0 until 36) {
            val c = StorageOverlayLayout.playerCell(n.x.toFloat(), n.y.toFloat(), i, slot)
            val real = menu.slots.getOrNull(menu.rowCount * 9 + i)
            val stack = (if (interactive) real?.item else minecraft.player?.inventory?.getItem(if (i < 27) i + 9 else i - 27)) ?: ItemStack.EMPTY
            val hovered = interactive && d.hasPointer && !overlay && c.contains(d.pointerX.toDouble(), d.pointerY.toDouble())
            cellPose(g, c.x, c.y)
            SoulPanel.draw(g, 0, 0, 18, 18, 0f, if (hovered) CELL_HOVER_OPEN else CELL, CELL_RING, 0.5f)
            if (interactive && real != null) drawRealSlot(g, real)
            else if (!stack.isEmpty) item(g, stack)
            g.pose().popMatrix()
        }
    }

    private fun alpha(color: Int, factor: Float): Int =
        if (factor >= 1f) color else (((color ushr 24) * factor).toInt() shl 24) or (color and 0xFFFFFF)

    // ---------------------------------------------------------------- tooltips and hit tests

    //? if >=26.4 {
    /*override fun extractCarriedItem(graphics: GuiGraphicsExtractor) {
        if (ready()) super.extractCarriedItem(graphics)
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor) {
        super.extractRenderState(graphics)
        extractTooltip(graphics, graphics.mouseX(), graphics.mouseY())
    }

    // 26.4 draws slot tooltips from the slot widgets, which sit where vanilla would put them; Soul's cells are elsewhere.
    private fun extractTooltip(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val hovered = if (ready()) hoveredSlot?.slot() else null
        if (hovered != null && hovered.hasItem() && menu.carried.isEmpty) g.setTooltipForNextFrame(font, hovered.item, mouseX, mouseY)
    *///?} else {
    override fun extractCarriedItem(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        if (!ready()) return
        super.extractCarriedItem(g, mouseX, mouseY)
    }

    override fun extractTooltip(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        if (ready()) super.extractTooltip(g, mouseX, mouseY)
    //?}
        // Remembered cards: their items' tooltips (the live page's come from its real slots above).
        if (hoveredSlot != null || !menu.carried.isEmpty || !pointerInWall) return
        for (card in cards) {
            val grid = card.grid ?: continue
            if (grid.page.open && ready()) continue
            val stack = itemUnder(card) ?: continue
            g.setTooltipForNextFrame(font, stack, mouseX, mouseY)
            return
        }
    }

    // Vanilla's private getHoveredSlot delegates here for clicks, drags and releases. Keep the original Slot
    // instances/indices and map the whole displayed cell, not its 16 px item icon.
    override fun isHovering(x: Int, y: Int, width: Int, height: Int, mouseX: Double, mouseY: Double): Boolean {
        val index = nativeCoordinates[coordinateKey(x, y)] ?: return false
        if (!StorageOverlayLayout.allowsNativeSlot(index)) return false
        val factor = host.factor()
        return nativeSlotAt(mouseX / factor, mouseY / factor)?.index == index
    }

    // Shift-double-click can reach slots that were never hovered, including the hidden navigation row.
    fun allowsSlotClick(index: Int): Boolean = ready() && !tree.hasOverlay && StorageOverlayLayout.allowsNativeSlot(index)

    //? if >=26.4 {
    /*override fun slotClicked(slot: SlotWidget?, index: Int, button: Int, input: ContainerInput) {
        if (allowsSlotClick(slot?.slot()?.index ?: index)) super.slotClicked(slot, index, button, input)
    }

    // 26.4 finds the hovered slot through slot widgets: theirs follows [isHovering], so clicks, drags and keys hit the
    // cell Soul draws. They draw nothing; they only carry vanilla's drag-split preview to [drawSlot].
    private inner class StorageSlotWidget(slot: Slot) : SlotWidget(slot, minecraft, imageWidth, leftPos, topPos, SlotWidget.defaultTooltip(minecraft)) {
        var shown: ItemStack? = null
        var shownCount: String? = null

        override fun overrideItemToRender(overrideItemStack: ItemStack?, overrideItemCount: String?) {
            super.overrideItemToRender(overrideItemStack, overrideItemCount)
            shown = overrideItemStack
            shownCount = overrideItemCount
        }

        override fun isMouseOver(mouseX: Double, mouseY: Double): Boolean = slot().isActive && isHovering(slot().x, slot().y, 16, 16, mouseX, mouseY)

        override fun extractWidgetRenderState(graphics: GuiGraphicsExtractor) {}

        override fun extractTooltipForNextRenderPass(graphics: GuiGraphicsExtractor) {}
    }

    private val slotWidgets = IdentityHashMap<Slot, StorageSlotWidget>()

    override fun updateSlotWidgets() {
        slotWidgets.clear()
        val widgets = menu.slots.map { StorageSlotWidget(it).also { w -> slotWidgets[it] = w } }
        setSlotWidgets(widgets)
    }

    // 26.3's extractSlot at the origin (with Dark UI's filler hook): the drag-split preview when there is one, else
    // the slot's item.
    private fun drawSlot(g: GuiGraphicsExtractor, slot: Slot) {
        if (DarkUi.isFiller(slot.item)) {
            Chroma.fill(g, -1, -1, 17, 17, DarkUi.BACKGROUND)
            return
        }
        val widget = slotWidgets[slot]
        val stack = widget?.shown ?: slot.item
        if (stack.isEmpty) slot.noItemIcon?.let {
            g.blitSprite(GuiPipelines.GUI_TEXTURED, it, 0, 0, 16, 16)
            return
        }
        if (widget?.shown != null) Chroma.fill(g, 0, 0, 16, 16, 0x80FFFFFF.toInt())
        val seed = slot.x + slot.y * imageWidth
        if (slot.isFake) g.fakeItem(stack, 0, 0, seed) else g.item(stack, 0, 0, seed)
        g.itemDecorations(font, stack, 0, 0, widget?.shownCount)
    }
    *///?}

    //? if >=26.4 {
    /*override fun hasClickedOutside(mouseX: Double, mouseY: Double): Boolean =
    *///?} else {
    override fun hasClickedOutside(mouseX: Double, mouseY: Double, left: Int, top: Int): Boolean =
    //?}
        !panel.contains(mouseX / host.factor(), mouseY / host.factor())

    // ---------------------------------------------------------------- input

    private fun nativeSlotAt(x: Double, y: Double): Slot? {
        if (!ready() || tree.hasOverlay) return null
        inventoryNode?.takeIf { it.tree != null }?.let { n ->
            val index = StorageOverlayLayout.playerIndex(n.x.toFloat(), n.y.toFloat(), x, y, frame.peek().slot)
            if (index != null) return menu.getSlot(menu.rowCount * 9 + index).takeIf { it.isActive }
        }
        if (wallBox()?.contains(x, y) != true) return null
        val index = openGrid?.indexAt(x, y) ?: return null
        return menu.getSlot(9 + index).takeIf { it.isActive }
    }

    override fun mouseClicked(click: MouseButtonEvent, doubleClick: Boolean): Boolean {
        val button = click.button()
        if (chromeButton != null) return true
        if (nativeButton == null && host.mouseClicked(click)) { chromeButton = button; return true }
        if (!ready() || panel.width == 0) return true
        val x = click.x() / host.factor(); val y = click.y() / host.factor()
        // The gaps and cached cards are never outside-drop targets.
        if (panel.contains(x, y) && nativeSlotAt(x, y) == null) return true
        message.value = ""
        if (nativeButton == null) nativeButton = button
        return super.mouseClicked(click, doubleClick)
    }

    override fun mouseDragged(click: MouseButtonEvent, dragX: Double, dragY: Double): Boolean {
        if (chromeButton != null) { host.mouseDragged(click); return true }
        if (!ready() || nativeButton != click.button()) return true
        return super.mouseDragged(click, dragX, dragY)
    }

    override fun mouseReleased(click: MouseButtonEvent): Boolean {
        val button = click.button()
        if (chromeButton != null) {
            if (chromeButton == button) { chromeButton = null; host.mouseReleased(click) }
            return true
        }
        if (nativeButton == null) return true
        if (nativeButton == button) nativeButton = null
        return if (ready()) super.mouseReleased(click) else true
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        val slot = nativeSlotAt(mouseX / host.factor(), mouseY / host.factor())
        //? if <26.4 {
        hoveredSlot = slot
        //?}
        if (slot != null && super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) return true
        return host.mouseScrolled(mouseX, mouseY, scrollX, scrollY, minecraft.hasShiftDown())
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        suppressSearchSlash = false
        val key = event.key()
        if (key == InputConstants.KEY_ESCAPE) {
            if (escapeDown) return true
            escapeDown = true
            if (tree.hasOverlay) { tree.closeTop(); host.syncTextInput(); return true }
            if (query.peek().isNotEmpty()) {
                query.value = ""
                onQuery("")
                tree.setFocus(null, false)
                host.syncTextInput()
                return true
            }
            onClose(); return true
        }
        if (!cfg.storageOverlay.enabled) return true
        val ctrl = (event.modifiers() and InputConstants.MOD_CONTROL) != 0
        if (tree.hasOverlay) { host.keyPressed(event); return true }
        if ((key == InputConstants.KEY_SLASH && !searchFocused()) || (ctrl && key == InputConstants.KEY_F)) {
            searchField?.takeIf { it.tree != null }?.let { tree.setFocus(it, false); host.syncTextInput() }
            suppressSearchSlash = key == InputConstants.KEY_SLASH
            return true
        }
        if (searchFocused()) { host.keyPressed(event); return true }
        if (searchMark != null && SearchEverywhere.matchesBinding(event)) {
            onClose()
            if (minecraft.player?.containerMenu !== menu) SearchEverywhere.requestFromScreen()
            return true
        }
        if (minecraft.options.keyInventory.matches(event)) { onClose(); return true }
        when (KitInput.key(key)) {
            Keys.TAB, Keys.UP, Keys.DOWN, Keys.LEFT, Keys.RIGHT, Keys.ENTER, Keys.KP_ENTER, Keys.SPACE ->
                if (host.keyPressed(event)) return true
        }
        if (!ready()) return true
        //? if <26.4 {
        val factor = host.factor()
        hoveredSlot = nativeSlotAt(minecraft.mouseHandler.getScaledXPos(minecraft.window) / factor,
            minecraft.mouseHandler.getScaledYPos(minecraft.window) / factor)
        //?}
        return super.keyPressed(event)
    }

    override fun keyReleased(event: KeyEvent): Boolean {
        if (event.key() == InputConstants.KEY_ESCAPE) escapeDown = false
        val taken = host.keyReleased(event)
        return taken || tree.hasOverlay || searchFocused() || super.keyReleased(event)
    }

    override fun charTyped(event: CharacterEvent): Boolean {
        if (suppressSearchSlash) {
            suppressSearchSlash = false
            if (event.codepoint() == '/'.code) return true
        }
        if (searchFocused()) { host.charTyped(event); return true }
        return if (ready()) super.charTyped(event) else true
    }

    override fun onClose() {
        val bound = minecraft.player?.containerMenu === menu
        if (bound && !menu.carried.isEmpty) { message.value = "Place the held item first."; return }
        StorageOverlay.cancelNavigation(this)
        endSearchSession()
        if (bound) super.onClose() else minecraft.gui.setScreen(null)
    }

    override fun removed() {
        host.removed()
        nativeButton = null
        chromeButton = null
        escapeDown = false
        if (!StorageOverlay.navigationInFlight()) endSearchSession()
        if (!StorageOverlay.preservingMenu(menu) && minecraft.player?.containerMenu === menu) super.removed()
    }

    // ---------------------------------------------------------------- nodes

    /** Highlights the open page and covers the pending page with a spinner until it is confirmed. */
    private class PageCard(val entry: Entry, val open: Boolean, val opening: Boolean, val miss: Boolean, val badge: Int) : Flex(false, 0) {
        var grid: SlotGrid? = null

        override val hoverable: Boolean get() = onClick != null

        override val radius: Float get() = Tokens.Radius.TILE

        override fun dynamic(now: Long): Boolean = opening && !Motion.reduced

        override fun drawSelf(d: KitDraw) {
            val x1 = x + w
            val y1 = y + h
            val r = radius
            val a = if (miss) 0.4f else 1f
            if (open || opening) {
                val accent = d.theme.accent
                d.glow(x, y, x1, y1, r, 12f, d.color(accent, 0.16f))
                d.panel(x, y, x1, y1, r, d.color(accent, 0.10f * a), accent, 1.5f)
                SoulPanel.slice(d.g, x + 1, y + 1, x1 - 1, y1 - 1, SoulPanel.inner(r, 1f),
                    x + 1, y + 1, x + 4, y1 - 1, d.color(accent), d.scissor)
            } else {
                val hv = if (onClick == null) 0f else max(state.hover.value(d.now), state.press.value(d.now))
                d.shadow(x, y, x1, y1, r, Tokens.Shadow.TILE_HOVER, hv * a)
                d.panel(x, y, x1, y1, r, d.color(Lerp.color(d.theme.surfaceTile, Tokens.Surface.ROW_HOVER, hv), a),
                    d.color(Lerp.color(d.theme.borderTile, 0x17FFFFFF, hv), a))
            }
        }

        /** The opening page's scrim and spinner; with page names off, the search's match count as a badge in the top-right corner. */
        override fun drawOver(d: KitDraw) {
            if (badge >= 0) {
                val text = badge.toString()
                val tw = d.textWidth(text, COUNT)
                val bw = max(18, ceil(tw).toInt() + 10)
                val bx = x + w - 12 - bw
                val by = y - 2
                d.panel(bx, by, bx + bw, by + 14, SoulPanel.PILL, if (badge == 0) d.theme.surfacePopup else d.theme.accent)
                d.text(text, bx + (bw - tw) / 2f, by + 1.5f, COUNT, if (badge == 0) Tokens.Text.SECONDARY else Tokens.Text.STRONG)
            }
            if (opening) {
                d.panel(x + 1, y + 1, x + w - 1, y + h - 1, SoulPanel.inner(radius, 1f), 0x88000000.toInt())
                Spinner.draw(d, x + w / 2f, y + h / 2f, 28, d.theme.accent)
            }
        }
    }

    /** Glass like the window, with a lighter shadow. */
    private class GlassCard : Flex(false, 0) {
        override val radius: Float get() = Tokens.Radius.TILE

        override fun drawSelf(d: KitDraw) {
            val t = d.theme
            d.shadow(x, y, x + w, y + h, radius, CARD_SHADOW)
            d.surface(x, y, x + w, y + h, radius, t.surfaceWindow, t.borderWindow, t.borderWindowHighlight)
        }
    }

    private inner class SearchPill : Flex(false, 0) {
        override val radius: Float get() = Tokens.Radius.CONTROL

        override val focusable: Boolean get() = false

        override fun dynamic(now: Long): Boolean = true

        override fun drawSelf(d: KitDraw) {
            val active = query.peek().isNotEmpty() || searchFocused()
            if (active) d.panel(x - 3, y - 3, x + w + 3, y + h + 3, SoulPanel.outer(radius, 3f), 0, d.color(ACCENT, 0.16f), 3f)
            d.panel(x, y, x + w, y + h, radius, d.theme.surfaceWindow, if (active) d.color(ACCENT, 0.7f) else d.theme.borderWindow)
        }
    }
}
