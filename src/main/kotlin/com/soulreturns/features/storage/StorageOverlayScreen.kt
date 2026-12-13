package com.soulreturns.features.storage

import com.mojang.blaze3d.platform.InputConstants
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.cfg
import com.soulreturns.features.islandchests.groupKey
import com.soulreturns.features.search.SearchEverywhere
import com.soulreturns.features.search.SearchItems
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
import com.soulreturns.soulkit.ui.KitTree
import com.soulreturns.soulkit.ui.LayoutContext
import com.soulreturns.soulkit.ui.Node
import com.soulreturns.soulkit.ui.Placement
import com.soulreturns.soulkit.ui.Redraw
import com.soulreturns.soulkit.ui.Scroll
import com.soulreturns.soulkit.ui.ScrollState
import com.soulreturns.soulkit.ui.SurfaceStyle
import com.soulreturns.soulkit.ui.TextField
import com.soulreturns.soulkit.ui.Track
import com.soulreturns.soulkit.ui.fixedHeight
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.grow
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.key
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

/**
 * The storage overlay (spec `mocks/storage/`): the open Ender Chest page or backpack and every remembered page as one
 * wall of cards in a glass window, the inventory card under it with the settings cog and the search beside it. The
 * chrome is a SoulKit tree hosted by this native container screen ([KitHost]), not a `KitScreen`: the real [ChestMenu]
 * and its [Slot]s stay vanilla's, reprojected onto the cells the tree lays out (the open page's grid and the inventory
 * card), so pickup, right click, shift, number keys, quick craft and outside drops are vanilla's own. Only real server
 * slots take native input; the wall's other cards are pictures whose click requests that page.
 */
class StorageOverlayScreen(menu: ChestMenu, inventory: Inventory, title: Component) : ContainerScreen(menu, inventory, title) {
    /** What survives a page switch (a new screen for the new menu) and a reopen on the same profile. */
    private class ViewState(val scope: String?) {
        var query = ""
        var filter = "all"
        var showEmpty = false
        var scroll = 0f
        val hits = StorageSearchHits<StoragePageId, ItemStack>(ItemStack::copy)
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
        private const val AMBER = Tokens.Tint.AMBER
        private const val MARK = 0xFF72BBFF.toInt()
        private const val CELL = 0x47000000
        private const val CELL_RING = 0x09FFFFFF
        private const val CELL_HOVER = 0x1FFFFFFF
        private const val CELL_HOVER_OPEN = 0x2E93C5FD
        private const val DIM = 0xC8121317.toInt()
        private const val GHOST = 0xB0121317.toInt()
        private val NAME = TypeStyle(12f, 600, 0f, false, 15f)
        private val COUNT = TypeStyle(10.5f, 600, 0f, false, 13f)
        private val PLACEHOLDER = TypeStyle(12.5f, 400, 0f, false, 16f)
        private val PLACEHOLDER_NAME = TypeStyle(12.5f, 600, 0f, false, 16f)
        private val CARD_SHADOW = ShadowStyle(20f, 50f, 0x73000000)

        /** The backpack tiers' colors for the page icon (mock `.pic.bp`); unknown names get a leather brown. */
        private fun backpackColor(label: String): Int = when {
            label.startsWith("Jumbo") -> 0xFFC0843C.toInt()
            label.startsWith("Greater") -> 0xFF5AA0E0.toInt()
            label.startsWith("Large") -> 0xFFD4B04A.toInt()
            label.startsWith("Medium") -> 0xFFA0A0A0.toInt()
            label.startsWith("Small") -> 0xFF8E7B66.toInt()
            else -> 0xFF9C7A55.toInt()
        }
    }

    private val view = StorageOverlay.scopeKey().let { key ->
        remembered?.takeIf { key != null && it.scope == key } ?: ViewState(key).also { remembered = it }
    }

    // ---------------------------------------------------------------- tree state
    private val query = state(view.query)
    private val filter = state(view.filter)
    private val showEmpty = state(view.showEmpty)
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
    private var seenOverview = false
    private var frameKey = ""
    private var nativeItemScale = 1f
    private var mx = 0.0
    private var my = 0.0
    private var mouseX = 0
    private var mouseY = 0
    private var restored = false
    private var revealed = false
    private var toTop = false
    private var pointerInWall = false
    private var lastButton = InputConstants.MOUSE_BUTTON_LEFT
    private var nativeGesture = false
    private var chromeGesture = false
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
    private fun contextReady() = cfg.storageOverlay.enabled && minecraft.player?.containerMenu === menu
    private fun ready() = contextReady() && StorageOverlay.interactionReady(menu) && StorageOverlay.pendingPage() == null
    private fun searching() = view.hits.query.isNotEmpty()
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

    private fun hitsOf(page: StoragePageView): StorageSearchHits.Page<ItemStack>? = view.hits.of(page.id, page.items, ::matches)

    /**
     * The cards in wall order: the filter, empty pages only with Empty & locked on (never the open or opening page),
     * and while [searching] with Hide pages without a match on, only pages with a hit (the open page always stays).
     * Unknown pages are not empty pages.
     */
    private fun entries(searching: Boolean): List<Entry> {
        val pending = StorageOverlay.pendingPage()
        val kind = filter.peek()
        val empty = showEmpty.peek()
        val hide = searching && hideMiss.peek()
        val out = ArrayList<Entry>()
        for (page in StorageOverlay.pages()) {
            if (kind != "all" && page.id.kind != kind) continue
            val keep = page.open || page.id == pending
            val items = page.items
            if (!empty && !keep && items != null && items.all { it.isEmpty }) continue
            if (hide && !keep && (hitsOf(page)?.count ?: 0) == 0) continue
            out.add(Entry(page, null))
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
        val overview = StorageOverlay.overviewReady(menu)
        if (indexedPages !== pages) { searchText.clear(); indexedPages = pages }
        if (pages !== seenPages || closed !== seenClosed || pending != seenPending || mark !== seenMark || ready != seenReady || overview != seenOverview) {
            seenPages = pages; seenClosed = closed; seenPending = pending; seenMark = mark; seenReady = ready; seenOverview = overview
            rev.update { it + 1 }
        }
        searchMark = mark
        val factor = SoulUi.factor()
        nativeItemScale = 1f / factor
        val uiWidth = (width / factor).toInt()
        val uiHeight = (height / factor).toInt()
        val columns = cfg.storageOverlay.columns
        val key = "$uiWidth:$uiHeight:$factor:$columns:${rev.peek()}:${filter.peek()}:${showEmpty.peek()}:${names.peek()}"
        if (key != frameKey) {
            frameKey = key
            val slot = StorageOverlayLayout.slot(factor)
            val shown = entries(searching = false)
            val heights = IntArray(shown.size) { StorageOverlayLayout.cardHeight(shown[it].rows, names.peek(), slot) }
            val fitting = StorageOverlayLayout.columnsFor(uiWidth, columns, slot)
            frame.value = StorageOverlayLayout.frame(uiWidth, uiHeight, columns, factor, StorageOverlayLayout.wallHeight(heights, fitting))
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
                if (open.y < top || open.y + open.h > top + wall.contentH) wall.reveal(open.y, open.y + open.h)
            }
        }
        pointerInWall = wallBox()?.contains(mx, my) == true && !tree.hasOverlay
        // Hovering an item of a card shows the item's tooltip, not the card's name.
        for (card in cards) {
            val tip = card.tip ?: continue
            card.tooltip = if (pointerInWall && card.contains(mx.toFloat(), (my + scrollY()).toFloat()) && itemUnder(card) != null) null else tip
        }
    }

    private fun scrollY(): Float = (wallScroll?.state as? ScrollState)?.pos?.value() ?: 0f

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
        val scale = SoulUi.factor()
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
        extractTransparentBackground(graphics)
    }

    override fun extractContents(graphics: GuiGraphicsExtractor) {
        val g = graphics
        val mouseX = g.mouseX()
        val mouseY = g.mouseY()
        // Runs vanilla's drag-split preview into the slot widgets; they draw nothing themselves ([drawSlot] does).
        if (ready()) extractSlots(g)
    *///?} else {
    override fun extractBackground(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        extractTransparentBackground(g)
    }

    override fun extractContents(g: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
    //?}
        val factor = SoulUi.factor()
        this.mouseX = mouseX; this.mouseY = mouseY
        mx = mouseX / factor.toDouble(); my = mouseY / factor.toDouble()
        sync()
        prepare((width / factor).toInt(), (height / factor).toInt())
        //? if <26.4 {
        hoveredSlot = if (ready() && !tree.hasOverlay) menu.slots.firstOrNull { it.isActive && isHovering(it.x, it.y, 16, 16, mouseX.toDouble(), mouseY.toDouble()) } else null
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
            dockNode = row(gap = StorageOverlayLayout.GROUP_GAP, align = Align.START, justify = Justify.CENTER) {
                scope(align = Align.END) { tools() }.fixedWidth(f.flank)
                add(GlassCard()) {
                    inventoryNode = custom(StorageOverlayLayout.gridWidth(f.slot), StorageOverlayLayout.inventoryGridHeight(f.slot), Redraw.EVERY_FRAME) { d, n ->
                        drawInventory(d, n, f.slot)
                    }
                }.pad(StorageOverlayLayout.INVENTORY_PAD)
                column(gap = 8) {
                    search(min(StorageOverlayLayout.SEARCH_WIDTH, f.flank))
                    scope(gap = 8) { status(f.flank) }
                }.fixedWidth(f.flank)
            }.fixedWidth(f.dockWidth)
        }.pad(0, f.top, 0, 0)
    }

    /** The page wall: one card per entry in a grid of the frame's columns. */
    private fun KitBuilder.wall(f: StorageOverlayLayout.Frame) {
        rev.value
        val q = query.value.trim()
        filter.value; showEmpty.value
        val withNames = names.value
        hideMiss.value
        cards.clear()
        openGrid = null
        val searching = q.isNotEmpty()
        val shown = entries(searching)
        if (shown.isEmpty()) {
            column(gap = 6, align = Align.CENTER) {
                text(if (searching) "No remembered matches" else "No pages to show yet", Tokens.Type.LABEL, 0xFFAAAAAA.toInt())
                text(if (searching) "Unopened pages are not searched." else "Pages you open show up here.", Tokens.Type.SMALL, Tokens.Text.DIM)
            }.also { it.justify = Justify.CENTER }.fixedHeight(StorageOverlayLayout.EMPTY_WALL)
            return
        }
        val pending = StorageOverlay.pendingPage()
        grid(Track.repeat(f.columns, Track.px(f.cardWidth)), gap = StorageOverlayLayout.CARD_GAP) {
            for (entry in shown) card(entry, f.slot, withNames, searching, pending)
        }
    }

    private fun KitBuilder.card(entry: Entry, slot: Float, withNames: Boolean, searching: Boolean, pending: StoragePageId?) {
        val page = entry.page
        val open = page?.open == true
        val opening = page != null && page.id == pending
        val hits = if (searching && page != null) hitsOf(page) else null
        val known = page?.items != null
        val miss = searching && known && (hits?.count ?: 0) == 0
        val badge = if (searching && known && !withNames) hits?.count ?: 0 else -1
        val card = PageCard(entry, open, opening, miss, badge)
        add(card) {
            if (withNames) {
                header(entry, hits, open, opening, miss, searching)
                gap(h = StorageOverlayLayout.HEADER - 22)
            }
            if (page != null && page.items != null) {
                card.grid = add(SlotGrid(page, slot, hits, searching, page.id == searchMark?.page)).also { if (open) openGrid = it }
            } else {
                placeholder(entry, slot, withNames)
            }
        }.pad(StorageOverlayLayout.CARD_PAD_X, StorageOverlayLayout.CARD_PAD_Y, StorageOverlayLayout.CARD_PAD_X, StorageOverlayLayout.CARD_PAD_Y)
            .key("${entry.id.kind}:${entry.id.index}")
        if (page != null && !open && !opening) card.onClick = { openPage(page.id) }
        if (!withNames) {
            card.tip = when {
                page == null -> null
                page.preview -> "${page.label} · from the SkyBlock API, not opened yet"
                else -> page.label
            }
            card.tooltip = card.tip
        }
        cards.add(card)
    }

    private fun KitBuilder.header(entry: Entry, hits: StorageSearchHits.Page<ItemStack>?, open: Boolean, opening: Boolean, miss: Boolean, searching: Boolean) {
        val page = entry.page
        val fade = if (miss) 0.4f else 1f
        row(gap = 7) {
            val ender = entry.id.kind == "ender"
            val tint = if (ender) 0 else backpackColor(entry.label)
            custom(16, 16, Redraw.ON_CHANGE) { d, n -> pageIcon(d, n, ender, tint, fade) }
            text(entry.label, NAME, alpha(Tokens.Text.STRONG, fade)).shrinks()
            when {
                opening -> chip("Opening…", AMBER)
                open -> chip("Open", ACCENT, textColor = Tokens.Accent.LIGHT)
                page?.preview == true -> chip("API", 0xFFAAB0BB.toInt()).tooltip("From the SkyBlock API, not opened yet")
            }
            spacer()
            val items = page?.items
            if (items != null) {
                if (searching) {
                    val count = hits?.count ?: 0
                    if (count > 0) badge(count).also { it.enter = null } else text("0", COUNT, Tokens.Text.FAINT)
                } else {
                    text("${items.count { !it.isEmpty }}/${page.rows * 9}", Tokens.Type.SMALL, alpha(Tokens.Text.DIM, fade))
                }
            }
        }.fixedHeight(22)
    }

    private fun KitBuilder.placeholder(entry: Entry, slot: Float, withNames: Boolean) {
        val locked = entry.closed?.locked == true
        val (title, sub) = when {
            entry.closed == null -> "Not viewed yet" to "Click to open"
            locked -> "Locked" to "Unlock it in Manage storage"
            else -> "No backpack" to "Put one in through Manage storage"
        }
        box(6f, 0x06FFFFFF, 0x0FFFFFFF, horizontal = false, gap = 4) {
            if (!withNames) text(entry.label, PLACEHOLDER_NAME, 0xFFDDDDDD.toInt())
            text(title, PLACEHOLDER, if (entry.closed != null) 0xFF777777.toInt() else 0xFFAAAAAA.toInt())
            text(sub, Tokens.Type.SMALL, Tokens.Text.DIM)
        }.also { it.justify = Justify.CENTER; it.align = Align.CENTER }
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
            iconButton(icon("gear"), "Storage settings") {}.popover(Placement.ABOVE_END, MENU_KEY) { settingsMenu() }
        }
    }

    private fun KitBuilder.settingsMenu() {
        menuNode = column(gap = 2) {
            caption("Show").pad(4, 0, 4, 4)
            segmented(FILTER_LABELS, FILTER_IDS.indexOf(filter.value).coerceAtLeast(0), "Pages") { setFilter(FILTER_IDS[it]) }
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
            listRow("Manage storage", icon = icon("box"), trailing = { text("Hypixel's menu", Tokens.Type.SMALL, Tokens.Text.DIM) }) {
                tree.close(MENU_KEY)
                if (menu.carried.isEmpty) StorageOverlay.manage() else message.value = "Place the held item before managing storage."
            }
        }.fixedWidth(246)
    }

    private fun KitBuilder.search(width: Int) {
        add(SearchPill()) {
            icon(icon("search"), 14, Tokens.Text.DIM)
            searchField = textField(query, "Search all storage…") { onQuery(it) }
                .also { it.bare = true; it.clearable = false }.grow().shrinks()
            scope {
                rev.value
                if (query.value.isBlank()) kbd("Ctrl F")
                else {
                    var items = 0
                    var pages = 0
                    for (page in StorageOverlay.pages()) {
                        if (filter.value != "all" && page.id.kind != filter.value) continue
                        val count = hitsOf(page)?.count ?: 0
                        items += count
                        if (count > 0) pages++
                    }
                    text("$items ${if (items == 1) "item" else "items"} · $pages ${if (pages == 1) "page" else "pages"}", Tokens.Type.SMALL, Tokens.Accent.LABEL)
                }
            }
        }.pad(10, 0, 8, 0).fixedHeight(32).fixedWidth(width).onClick { searchField?.let { tree.setFocus(it, false) } }
    }

    /** Under the search: where Search everywhere landed, and what the overlay is waiting for or refused. */
    private fun KitBuilder.status(width: Int) {
        rev.value
        val note = message.value
        val mark = searchMark
        if (mark != null) markCard(mark, width)
        val line = when {
            note.isNotEmpty() -> note
            StorageOverlay.pendingPage() != null -> "Waiting for the server…"
            StorageOverlay.overviewReady(menu) -> "Click a page to open it."
            !StorageOverlay.interactionReady(menu) -> "Waiting for the server…"
            else -> null
        }
        if (line != null) text(line, Tokens.Type.SMALL, Tokens.Text.DIM, wrap = true).fixedWidth(width).pad(4, 0, 4, 0)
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
    }

    private fun setFilter(kind: String) {
        filter.value = kind
        view.filter = kind
        toTop = true
    }

    private fun setEmpty(on: Boolean) {
        showEmpty.value = on
        view.showEmpty = on
    }

    private fun setNames(on: Boolean) {
        names.value = on
        ConfigManager.update { copy(storageOverlay = storageOverlay.copy(pageNames = on)) }
    }

    private fun setHide(on: Boolean) {
        hideMiss.value = on
        ConfigManager.update { copy(storageOverlay = storageOverlay.copy(hideUnmatched = on)) }
    }

    /** A card's click: the first click only asks for that page; switching needs an empty cursor. */
    private fun openPage(id: StoragePageId) {
        if (lastButton != InputConstants.MOUSE_BUTTON_LEFT) return
        if (StorageOverlay.pendingPage() != null || !contextReady()) return
        if (!menu.carried.isEmpty) { message.value = "Place the held item before switching pages."; return }
        message.value = ""
        StorageOverlay.requestOpen(id)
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
        val hits: StorageSearchHits.Page<ItemStack>?,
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
            val top = y - (this@StorageOverlayScreen.tree.scrollAbove(this))
            val col = floor((px - x) / slot).toInt()
            val row = floor((py - top) / slot).toInt()
            if (col !in 0 until 9 || row !in 0 until page.rows) return null
            return row * 9 + col
        }

        /** Cell [index] on screen (Soul px). */
        fun cell(index: Int): StorageOverlayLayout.Cell =
            StorageOverlayLayout.cell(x.toFloat(), y - this@StorageOverlayScreen.tree.scrollAbove(this), index, slot)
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
            for (i in 0 until page.rows * 9) if (hits.lit(i)) {
                val cx = n.x + i % 9 * slot
                val cy = n.y + i / 9 * slot
                if (cy + slot < d.viewTop || cy > d.viewBottom) continue
                cellPose(g, cx, cy)
                d.glow(0, 0, 18, 18, 0f, 6f, d.color(ACCENT, 0.45f))
                g.pose().popMatrix()
            }
        }
        for (i in 0 until page.rows * 9) {
            val cx = n.x + i % 9 * slot
            val cy = n.y + i / 9 * slot
            if (cy + slot < d.viewTop || cy > d.viewBottom) continue
            val real = if (live) menu.slots.getOrNull(9 + i) else null
            val stack = real?.item ?: items.getOrNull(i) ?: ItemStack.EMPTY
            val lit = hits?.lit(i) == true
            val ghost = if (lit && !matches(stack)) hits!!.stacks[i] else null
            val hovered = pointer && px >= cx && px < cx + slot && py >= cy && py < cy + slot
            cellPose(g, cx, cy)
            when {
                ghost != null -> SoulPanel.draw(g, 0, 0, 18, 18, 0f, 0x1A3B82F6, 0x8C60A5FA.toInt(), 0.75f, scissor)
                lit -> SoulPanel.draw(g, 0, 0, 18, 18, 0f, if (hovered) 0x523B82F6 else 0x383B82F6, HIT_RING, 0.75f, scissor)
                else -> SoulPanel.draw(g, 0, 0, 18, 18, 0f, if (hovered) (if (page.open) CELL_HOVER_OPEN else CELL_HOVER) else CELL, CELL_RING, 0.5f, scissor)
            }
            // Search everywhere's match: the island chest locator's mark, behind the item.
            if (n.marked && markMatches(stack)) SlotMark.draw(g, 1, 1, MARK)
            if (real != null) drawRealSlot(g, real)
            else if (!stack.isEmpty) item(g, stack)
            if (ghost != null) {
                item(g, ghost)
                g.fill(1, 1, 17, 17, GHOST)
            } else if (n.searching && !lit) {
                g.fill(0, 0, 18, 18, DIM)
            }
            g.pose().popMatrix()
        }
        if (scissor != null) g.scissorStack.pop()
    }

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
            val hovered = d.hasPointer && !overlay && c.contains(d.pointerX.toDouble(), d.pointerY.toDouble())
            cellPose(g, c.x, c.y)
            SoulPanel.draw(g, 0, 0, 18, 18, 0f, if (hovered) CELL_HOVER_OPEN else CELL, CELL_RING, 0.5f)
            if (interactive && real != null) drawRealSlot(g, real)
            else if (!stack.isEmpty) item(g, stack)
            g.pose().popMatrix()
        }
    }

    private fun pageIcon(d: KitDraw, n: Node, ender: Boolean, tint: Int, fade: Float) {
        val x0 = n.x; val y0 = n.y; val x1 = n.x + 16; val y1 = n.y + 16
        if (ender) {
            d.panel(x0, y0, x1, y1, 4f, d.color(0xFF175048.toInt(), fade), d.color(0xFF2A8F80.toInt(), fade), 1.5f)
            d.panel(x0 + 2, y1 - 6, x1 - 2, y1 - 2, 1f, d.color(0xFF0B2A26.toInt(), fade))
        } else {
            d.panel(x0, y0, x1, y1, 5f, d.color(tint, fade), d.color(0x26FFFFFF, fade), 1.5f)
            d.panel(x0 + 2, y1 - 6, x1 - 2, y1 - 2, 1f, d.color(0x40000000, fade))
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
        if (!ready() || tree.hasOverlay) return false
        val index = nativeCoordinates[coordinateKey(x, y)] ?: return false
        val factor = SoulUi.factor()
        val px = mouseX / factor; val py = mouseY / factor
        val player = index - menu.rowCount * 9
        if (player >= 0) {
            val n = inventoryNode?.takeIf { it.tree != null } ?: return false
            return player < 36 && StorageOverlayLayout.playerCell(n.x.toFloat(), n.y.toFloat(), player, StorageOverlayLayout.slot(factor)).contains(px, py)
        }
        val grid = openGrid?.takeIf { it.tree != null } ?: return false
        val slot = index - 9
        if (slot < 0 || slot >= grid.page.rows * 9) return false
        if (wallBox()?.contains(px, py) != true) return false
        return grid.cell(slot).contains(px, py)
    }

    //? if >=26.4 {
    /*// 26.4 finds the hovered slot through slot widgets: theirs follows [isHovering], so clicks, drags and keys hit the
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
            g.fill(-1, -1, 17, 17, DarkUi.BACKGROUND)
            return
        }
        val widget = slotWidgets[slot]
        val stack = widget?.shown ?: slot.item
        if (stack.isEmpty) slot.noItemIcon?.let {
            g.blitSprite(GuiPipelines.GUI_TEXTURED, it, 0, 0, 16, 16)
            return
        }
        if (widget?.shown != null) g.fill(0, 0, 16, 16, 0x80FFFFFF.toInt())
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
        !panel.contains(mouseX / SoulUi.factor(), mouseY / SoulUi.factor())

    // ---------------------------------------------------------------- input

    /** Whether ([x], [y]) Soul px is on a cell real slots answer to: the open page's (in the wall's view) or the inventory's. */
    private fun overNativeCell(x: Double, y: Double): Boolean {
        val factor = SoulUi.factor()
        val n = inventoryNode?.takeIf { it.tree != null }
        if (n != null && (0 until 36).any { StorageOverlayLayout.playerCell(n.x.toFloat(), n.y.toFloat(), it, StorageOverlayLayout.slot(factor)).contains(x, y) }) return true
        val grid = openGrid?.takeIf { it.tree != null } ?: return false
        return wallBox()?.contains(x, y) == true && grid.indexAt(x, y) != null
    }

    override fun mouseClicked(click: MouseButtonEvent, doubleClick: Boolean): Boolean {
        nativeGesture = false
        chromeGesture = false
        lastButton = click.button()
        if (host.mouseClicked(click)) { chromeGesture = true; return true }
        if (StorageOverlay.pendingPage() != null || !contextReady() || !ready()) return true
        val x = click.x() / SoulUi.factor(); val y = click.y() / SoulUi.factor()
        // Inside the overlay only real cells take native input; outside it is vanilla's outside click (a drop).
        if (panel.contains(x, y) && !overNativeCell(x, y)) return true
        message.value = ""
        nativeGesture = true
        return super.mouseClicked(click, doubleClick)
    }

    override fun mouseDragged(click: MouseButtonEvent, dragX: Double, dragY: Double): Boolean {
        if (chromeGesture) { host.mouseDragged(click); return true }
        if (!ready() || !nativeGesture) return true
        return super.mouseDragged(click, dragX, dragY)
    }

    override fun mouseReleased(click: MouseButtonEvent): Boolean {
        if (chromeGesture) { chromeGesture = false; host.mouseReleased(click); return true }
        if (!nativeGesture || !ready()) { nativeGesture = false; return true }
        nativeGesture = false
        return super.mouseReleased(click)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (ready() && !tree.hasOverlay && super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) return true
        return host.mouseScrolled(mouseX, mouseY, scrollX, scrollY, minecraft.hasShiftDown())
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        suppressSearchSlash = false
        val key = event.key()
        if (key == InputConstants.KEY_ESCAPE) {
            if (tree.hasOverlay) { tree.closeTop(); return true }
            if (query.peek().isNotEmpty()) {
                query.value = ""
                onQuery("")
                tree.setFocus(null, false)
                return true
            }
            onClose(); return true
        }
        if (!cfg.storageOverlay.enabled) return true
        // The settings menu and the search field take every key while open or focused (E types, it does not close).
        if (tree.hasOverlay || searchFocused()) { host.keyPressed(event); return true }
        val ctrl = (event.modifiers() and InputConstants.MOD_CONTROL) != 0
        if (key == InputConstants.KEY_SLASH || (ctrl && key == InputConstants.KEY_F)) {
            searchField?.takeIf { it.tree != null }?.let { tree.setFocus(it, false); host.syncTextInput() }
            suppressSearchSlash = key == InputConstants.KEY_SLASH
            return true
        }
        if (searchMark != null && SearchEverywhere.matchesBinding(event)) {
            onClose()
            if (minecraft.player?.containerMenu !== menu) SearchEverywhere.requestFromScreen()
            return true
        }
        if (!ready()) return true
        return super.keyPressed(event)
    }

    override fun keyReleased(event: KeyEvent): Boolean {
        if (tree.hasOverlay || searchFocused()) { host.keyReleased(event); return true }
        return super.keyReleased(event)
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
        if (minecraft.player?.containerMenu !== menu) { minecraft.gui.setScreen(null); return }
        if (!menu.carried.isEmpty) { message.value = "Place the held item first."; return }
        // Closing ends the search's fixed hits; a page switch (a new screen) keeps them.
        view.hits.clear()
        super.onClose()
    }

    override fun removed() {
        host.removed()
        if (!StorageOverlay.preservingMenu(menu) && minecraft.player?.containerMenu === menu) super.removed()
    }

    // ---------------------------------------------------------------- nodes

    /** A page card (mock `.card`): tile surface, the open page's accent ring, a pulsing amber ring while it opens. */
    private class PageCard(val entry: Entry, val open: Boolean, val opening: Boolean, val miss: Boolean, val badge: Int) : Flex(false, 0) {
        /** The card's name tooltip with page names off, set aside while an item under the pointer shows its own. */
        var tip: String? = null
        var grid: SlotGrid? = null

        override val hoverable: Boolean get() = true

        override val radius: Float get() = Tokens.Radius.TILE

        override fun dynamic(now: Long): Boolean = opening && !Motion.reduced

        override fun drawSelf(d: KitDraw) {
            val x1 = x + w
            val y1 = y + h
            val r = radius
            val a = if (miss) 0.4f else 1f
            when {
                opening -> {
                    val p = if (Motion.reduced) 1f else Motion.pingPong(600, d.now)
                    d.glow(x, y, x1, y1, r, 26f, d.color(AMBER, 0.25f * p * a))
                    d.panel(x, y, x1, y1, r, d.color(AMBER, 0.06f * a), d.color(AMBER, (0.35f + 0.45f * p) * a))
                }
                open -> {
                    d.glow(x, y, x1, y1, r, 26f, d.color(ACCENT, 0.14f * a))
                    d.panel(x, y, x1, y1, r, d.color(ACCENT, 0.09f * a), d.color(ACCENT, 0.55f * a))
                }
                else -> {
                    val hv = if (onClick != null) state.hover.value(d.now) else 0f
                    d.shadow(x, y, x1, y1, r, Tokens.Shadow.TILE_HOVER, hv * a)
                    d.panel(x, y, x1, y1, r, d.color(Lerp.color(Tokens.Surface.TILE, 0x0EFFFFFF, hv), a), d.color(Lerp.color(Tokens.Border.TILE, 0x17FFFFFF, hv), a))
                }
            }
        }

        /** Page names off: the search's match count as a badge in the top-right corner. */
        override fun drawOver(d: KitDraw) {
            if (badge < 0) return
            val text = badge.toString()
            val tw = d.textWidth(text, COUNT)
            val bw = max(18, ceil(tw).toInt() + 10)
            val bx = x + w - 8 - bw
            val by = y + 6
            if (badge == 0) {
                d.text(text, bx + (bw - tw) / 2f, by + 2.5f, COUNT, Tokens.Text.FAINT)
            } else {
                d.panel(bx, by, bx + bw, by + 18, SoulPanel.PILL, ACCENT)
                d.text(text, bx + (bw - tw) / 2f, by + 2.5f, COUNT, Tokens.Text.STRONG)
            }
        }
    }

    /** The inventory card and the search mark's card (mock `.inv.solo`): glass like the window, a lighter shadow. */
    private class GlassCard : Flex(false, 0) {
        override val radius: Float get() = Tokens.Radius.TILE

        override fun drawSelf(d: KitDraw) {
            val t = d.theme
            d.shadow(x, y, x + w, y + h, radius, CARD_SHADOW)
            d.surface(x, y, x + w, y + h, radius, t.surfaceWindow, t.borderWindow, t.borderWindowHighlight)
        }
    }

    /** The search pill (mock `.spill`): field inset, an accent ring and halo while searching or focused. */
    private inner class SearchPill : Flex(true, 8) {
        override val radius: Float get() = 10f

        override fun dynamic(now: Long): Boolean = true

        override fun drawSelf(d: KitDraw) {
            val active = query.peek().isNotEmpty() || searchFocused()
            if (active) d.panel(x - 3, y - 3, x + w + 3, y + h + 3, SoulPanel.outer(radius, 3f), 0, d.color(ACCENT, 0.16f), 3f)
            d.panel(x, y, x + w, y + h, radius, Tokens.Surface.FIELD, if (active) d.color(ACCENT, 0.7f) else 0x14FFFFFF)
        }
    }
}
