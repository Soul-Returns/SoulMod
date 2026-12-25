package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.BlobItem
import com.soulreturns.data.hypixel.SackSummary
import com.soulreturns.data.hypixel.ItemBlobs
import com.soulreturns.data.hypixel.backpackBlobs
import com.soulreturns.data.hypixel.enderChestBlob
import com.soulreturns.data.hypixel.enderChestPages
import com.soulreturns.data.hypixel.fishingBagBlob
import com.soulreturns.data.hypixel.humanizeItemId
import com.soulreturns.data.hypixel.inventoryBlob
import com.soulreturns.data.hypixel.inventoryDisplayOrder
import com.soulreturns.data.hypixel.mergeSacks
import com.soulreturns.data.hypixel.ownedSacks
import com.soulreturns.data.hypixel.sacksBagBlob
import com.soulreturns.data.hypixel.personalVaultBlob
import com.soulreturns.data.hypixel.potionBagBlob
import com.soulreturns.data.hypixel.quiverBlob
import com.soulreturns.data.items.ItemCatalogClient
import com.soulreturns.data.prices.PriceCache
import com.soulreturns.data.prices.PriceCatalogClient
import com.soulreturns.data.sacks.SackCatalogClient
import com.soulreturns.data.sacks.SackCatalogIndex
import com.soulreturns.data.skyblock.SkyblockProfileState
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileApiOff
import com.soulreturns.features.profileviewer.gui.profileCard
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import com.soulreturns.features.sacks.SackSource
import com.soulreturns.features.sacks.SackState
import com.soulreturns.features.storage.StorageOverlay
import com.soulreturns.features.storage.StoragePageView
import com.soulreturns.features.storage.storageScope
import com.soulreturns.stats.PlayerDataset
import com.soulreturns.util.MojangUuid
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack
import java.io.IOException
import java.nio.file.Files
import java.util.Locale
import kotlin.math.max

/**
 * Catalog reads of the section, behind seams so a headless test can run the section without a client
 * (the catalogs cannot initialize there).
 */
internal object InventoryLookups {
    /** What one unit of [id] is worth, 0 when no price is known. */
    @Volatile
    var price: (String) -> Long = { id -> try { PriceCache.value(id) } catch (_: LinkageError) { 0L } }

    /** The catalog's display name of a SkyBlock id, null when the catalog does not know it. */
    @Volatile
    var itemName: (String) -> String? = { id -> try { ItemCatalogClient.byId(id)?.displayName } catch (_: LinkageError) { null } }

    /** The in-game name the backend saw for a market key (runes: `ZOMBIE_SLAYER_RUNE;1`), null when it has none. */
    @Volatile
    var marketName: (String) -> String? = { key -> try { PriceCatalogClient.name(key) } catch (_: LinkageError) { null } }

    /** Which items each sack holds (the backend's sack catalog); empty before the first download. */
    @Volatile
    var sackCatalog: () -> SackCatalogIndex = { try { SackCatalogClient.index } catch (_: LinkageError) { SackCatalogIndex.EMPTY } }
}

object InventoriesSection : ProfileSection {
    override val id = "inventories"
    override val title = "Inventories"
    override val group = ProfileSection.GROUP_ITEMS
    override val icon = "pv_chest"
    override val subtitle = "Every container, searchable at once"

    override fun locked(ctx: ProfileContext): String? = if (ctx.member.apiAccessDisabled) "Inventory API off: only sacks" else null

    private val CONTAINERS = listOf(
        "all" to "Everything", "inv" to "Inventory", "ender" to "Ender Chest", "bp" to "Backpacks", "sacks" to "Sacks",
        "vault" to "Personal Vault", "potion" to "Potion Bag", "fishing" to "Fishing Bag", "quiver" to "Quiver",
    )
    private val SORTS = listOf("Value", "Count", "Name")

    /**
     * One page card's data: [items] drive search and value, [stacks] the drawing (null while the blob
     * still decodes), [failed] a blob that could not be read.
     */
    private class Page(val title: String, val items: List<BlobItem?>, val stacks: List<ItemStack?>?, val icon: ItemStack?, val failed: Boolean = false)

    override fun build(ctx: ProfileContext, ui: KitBuilder) {
        with(ui) { withControls(ctx, ui) { content -> content() } }
    }

    internal fun withControls(ctx: ProfileContext, ui: KitBuilder, body: (KitBuilder.() -> Unit) -> Unit) {
        val state = ctx.state
        val apiOn = !ctx.member.apiAccessDisabled
        val raw = state.text("$id.q")
        val typed = raw.trim()
        val q = typed.lowercase(Locale.ROOT)
        val storage = if (!apiOn && ctx.isSelf) SoulLocal.storage(ctx) else null
        val pages = if (apiOn) apiPages(ctx) else storage?.let { linkedMapOf("ender" to it.ender, "bp" to it.backpacks) }
        val sacks = mergeSacks(ctx.member.sacks, if (ctx.isSelf) SoulLocal.sacks(ctx) else null)
        val hideEmpty = state.flag("$id.hideEmpty")
        val sort = state.get("$id.sackSort") ?: "value"
        fun available(key: String) = when (key) {
            "sacks" -> true
            "all" -> pages != null
            else -> !pages?.get(key).isNullOrEmpty()
        }
        val view = state.get("$id.container")?.takeIf(::available) ?: if (pages != null) "all" else "sacks"
        val counts = HashMap<String, Int>()
        if (pages != null) for ((key, list) in pages) {
            counts[key] = list.sumOf { page -> page.items.count { it?.matches(q) == true } }
        }
        val catalog = InventoryLookups.sackCatalog()
        val groups = if (view == "sacks" || q.isNotEmpty()) SackView.group(ctx.member.ownedSacks.orEmpty(), catalog, sacks.lines) else null
        val matchingGroups: Set<String> = if (q.isEmpty() || groups == null) emptySet() else buildSet {
            fun include(group: SackGroup) {
                if (group.name.contains(q, ignoreCase = true)) for (line in group.lines) add(line.id)
            }
            groups.groups.forEach(::include)
            groups.other?.let(::include)
        }
        fun matches(item: String) = q.isEmpty() || item in matchingGroups || sackName(item).contains(q, ignoreCase = true)
        counts["sacks"] = sacks.lines.count { it.count > 0 && matches(it.id) }
        counts["all"] = counts.values.sum()
        val entries = CONTAINERS.map { (key, label) ->
            val enabled = available(key)
            StripItem(label, icon = if (!enabled && (!apiOn || key == "vault")) icon("lock") else null,
                count = if (q.isNotEmpty() && enabled) counts[key] ?: 0 else null, enabled = enabled)
        }
        val strip = ui.segmentedItems(entries, CONTAINERS.indexOfFirst { it.first == view }, "Container") {
            state.set("$id.container", CONTAINERS[it].first)
            ctx.refresh()
        }
        if (entries.any { !it.enabled }) strip.tooltip {
            for ((key, label) in CONTAINERS) if (!available(key)) {
                line("$label: " + when {
                    key == "vault" -> "Personal Vault API off"
                    !apiOn -> "Inventory API off"
                    else -> "Nothing stored here"
                })
            }
        }
        body {
            if (!apiOn) profileApiOff(ctx, "Inventory API", "inventories, Ender Chest and backpacks")
            row(gap = 10) {
                textField(raw, "Find an item", icon("search")) {
                    state.set("$id.q", it)
                    state.set("$id.sackJump", "")
                    ctx.refresh()
                }.fixedWidth(minOf(220, ctx.width / 2)).key("$id.q").label("Find an item")
                val n = counts[view] ?: 0
                text("$n item${if (n == 1) "" else "s"}", color = Tokens.Text.SECONDARY)
            }
            if (view == "sacks") {
                row(gap = 8) {
                    text("Sort", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
                    segmented(SORTS, SORTS.indexOfFirst { it.equals(sort, true) }, "Sort") {
                        state.set("$id.sackSort", SORTS[it].lowercase(Locale.ROOT))
                        ctx.refresh()
                    }.shrinks()
                    checkbox(hideEmpty, "Hide empty") {
                        state.toggle("$id.hideEmpty")
                        ctx.refresh()
                    }
                }
                sackBody(ctx, sacks, apiOn, checkNotNull(groups), catalog, q, hideEmpty, sort, ::matches)
            } else {
                if (storage != null) {
                    val seen = storage.at?.let { " (${Format.ago(ctx.nowMs - it)})" }.orEmpty()
                    banner("Saved storage", "Your Inventory API is off, so these are the Ender Chest and backpack pages Soul saw in your game$seen.")
                }
                val all = if (view == "all") pages?.values?.flatten().orEmpty() else pages?.get(view).orEmpty()
                val shown = if (q.isEmpty()) all else all.filter { page -> page.items.any { it?.matches(q) == true } }
                if (shown.isEmpty()) {
                    if (q.isNotEmpty()) emptyState(icon("search"), "Nothing matches \"$typed\"", "Searched names and lore of every item.")
                    else emptyState(icon("box"), "Nothing stored here", "No item contents came with this profile.")
                } else {
                    val cols = minOf(shown.size, max(1, (ctx.width + 10) / 300))
                    val width = (ctx.width + 10) / cols - 10
                    grid(Track.repeat(cols), gap = 10) {
                        for (page in shown) pageCard(ctx, page, q, width)
                    }
                }
            }
        }
    }

    private fun apiPages(ctx: ProfileContext): Map<String, List<Page>> {
        val m = ctx.member
        val out = LinkedHashMap<String, List<Page>>()
        m.inventoryBlob?.let { out["inv"] = listOf(single(ctx, "Inventory", it, null, reorder = true)) }
        m.enderChestBlob?.let { out["ender"] = ender(ctx, it) }
        val bps = m.backpackBlobs.map { bp ->
            val icon = bp.iconBlob?.let { ctx.items.get(it) }?.takeIf { it.ready }?.stacks?.firstOrNull()
            single(ctx, "Backpack ${bp.slot}", bp.data, icon, reorder = false)
        }
        if (bps.isNotEmpty()) out["bp"] = bps
        m.personalVaultBlob?.let { out["vault"] = listOf(single(ctx, "Personal Vault", it, null, reorder = false)) }
        m.potionBagBlob?.let { out["potion"] = listOf(single(ctx, "Potion Bag", it, null, reorder = false)) }
        m.fishingBagBlob?.let { out["fishing"] = listOf(single(ctx, "Fishing Bag", it, null, reorder = false)) }
        m.quiverBlob?.let { out["quiver"] = listOf(single(ctx, "Quiver", it, null, reorder = false)) }
        return out
    }

    private fun single(ctx: ProfileContext, title: String, blob: String, icon: ItemStack?, reorder: Boolean): Page {
        val info = ItemBlobs.parse(blob) ?: return Page(title, emptyList(), null, icon, failed = true)
        val decoded = ctx.items.get(blob)
        val items = if (reorder) inventoryDisplayOrder(info) else info
        val stacks = if (!decoded.ready) null else if (reorder) inventoryDisplayOrder(decoded.stacks) else decoded.stacks
        return Page(title, items, stacks, icon, failed = decoded.failed)
    }

    private fun ender(ctx: ProfileContext, blob: String): List<Page> {
        val info = ItemBlobs.parse(blob) ?: return listOf(Page("Ender Chest", emptyList(), null, null, failed = true))
        val decoded = ctx.items.get(blob)
        val stacks = if (decoded.ready) enderChestPages(decoded.stacks) else null
        return enderChestPages(info).mapIndexed { i, items -> Page("Ender Chest ${i + 1}", items, stacks?.getOrNull(i), null, failed = decoded.failed) }
    }

    private fun coins(v: Long): String = if (v >= 10_000) Format.short(v) else Format.num(v)

    private fun sackName(id: String): String = InventoryLookups.itemName(id) ?: SackView.runeName(id) ?: humanizeItemId(id)

    private fun KitBuilder.pageCard(ctx: ProfileContext, page: Page, q: String, width: Int) {
        var priced = false
        var worth = 0L
        for (item in page.items) {
            val itemId = item?.id ?: continue
            priced = true
            worth += InventoryLookups.price(itemId) * item.count
        }
        val value = if (worth > 0) coins(worth) else if (priced) "—" else "0"
        val hits = if (q.isEmpty()) emptyList() else page.items.mapNotNull { if (it?.matches(q) == true) it.plainName else null }
        profileCard(page.title) {
            row(gap = 6) {
                page.icon?.let { itemSlot(it, 22) { GearSection.inspect(ctx, it, page.title) } }
                if (q.isNotEmpty()) text("${hits.size} match${if (hits.size == 1) "" else "es"}", Tokens.Type.DETAIL, Tokens.Tint.CYAN)
                spacer()
                text(value, Tokens.Type.DETAIL, Tokens.Tint.AMBER).tooltip("Estimated value in coins")
            }
            when {
                page.failed -> text("This container could not be read.", color = Tokens.Text.SECONDARY, wrap = true)
                page.stacks == null -> skeletonLines(2)
                page.stacks.isEmpty() -> text("Nothing stored here", color = Tokens.Text.SECONDARY)
                else -> {
                    val stacks = page.stacks
                    val slots = object : AbstractList<ItemStack>() {
                        override val size get() = stacks.size
                        override fun get(index: Int) = stacks[index] ?: ItemStack.EMPTY
                    }
                    itemGrid(slots, 9, slotSize = ((width - 64) / 9).coerceIn(12, 42), mark = SlotMark.DOT,
                        markOf = { i -> if (q.isNotEmpty() && page.items.getOrNull(i)?.matches(q) == true) Tokens.Tint.CYAN else 0 },
                    ) { i ->
                        stacks[i]?.takeUnless { it.isEmpty }?.let { GearSection.inspect(ctx, it, page.title) }
                    }
                }
            }
            if (hits.isNotEmpty()) text(hits.joinToString(" · "), Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true)
        }
    }

    private fun KitBuilder.sackBody(
        ctx: ProfileContext,
        sacks: SackSummary,
        apiOn: Boolean,
        grouping: SackGrouping,
        catalog: SackCatalogIndex,
        q: String,
        hideEmpty: Boolean,
        sort: String,
        matches: (String) -> Boolean,
    ) {
        val state = ctx.state
        if (sacks.newestSoulAt != null) text("Counts from your sack menus (${Format.ago(ctx.nowMs - sacks.newestSoulAt)}), newer than Hypixel's.", wrap = true)
        if (!apiOn) text("Sacks still show: Hypixel sends sack counts even with the Inventory API off.", wrap = true)
        val price: (String) -> Long = { InventoryLookups.price(SackView.marketKey(it)) }
        val shown = SackView.tiles(grouping, { (!hideEmpty || it.count > 0) && matches(it.id) }, hideEmpty || q.isNotEmpty(), sort, ::sackName, price)
        if (sacks.lines.isEmpty() || shown.isEmpty()) {
            if (q.isNotEmpty()) emptyState(icon("search"), "No sack item matches", "Try another word.")
            else emptyState(icon("box"), "No sack counts", "Hypixel sent none for this profile.")
            return
        }
        val totals = SackView.totals(sacks.lines, price)
        val topSack = if (q.isEmpty() && sort == "value") shown else SackView.tiles(grouping, { it.count > 0 }, true, "value", ::sackName, price)
        val top = topSack.firstOrNull { it.key != SackView.OTHER_KEY && it.value > 0 }
        fun jump(target: SackView.Jump?) {
            if (target == null) return
            if (q.isNotEmpty() && SackView.hides(shown, target)) {
                state.set("$id.q", "")
                ctx.tree.setFocus(null, false)
            }
            state.set("$id.sackSel", target.tile)
            state.set("$id.sackJump", target.encode())
            ctx.refresh()
        }
        grid(Track.repeat(if (ctx.width >= 780) 4 else 2), gap = 8) {
            sackSummary("Total value", if (totals.value > 0) coins(totals.value) else "—", "at bazaar sell price", Tokens.Tint.AMBER)
            sackSummary("Items stored", Format.num(totals.items), "${Format.num(totals.kinds)} kinds")
            totals.top?.let { item ->
                val detail = if (totals.topValue > 0) "${coins(totals.topValue)} coins · " else ""
                sackSummary("Most valuable", sackName(item.id), "$detail${Format.num(item.count)} stored", tip = "Click to show it in its sack") {
                    val all = if (q.isEmpty() && !hideEmpty) shown else SackView.tiles(grouping, { true }, false, sort, ::sackName, price)
                    jump(SackView.jumpToItem(all, item.id, System.currentTimeMillis()))
                }
            }
            if (top != null) sackSummary("Top sack", top.name, "${coins(top.value)} coins worth", top.color, "Click to open this sack") {
                jump(SackView.Jump(top.key, null, System.currentTimeMillis()))
            }
        }
        if (catalog.isEmpty) text("Soul has not learned which items belong to which sack yet, so they are listed together.", color = Tokens.Text.SECONDARY, wrap = true)
        else if (grouping.unknown.isNotEmpty()) text("${grouping.unknown.size} of the sacks in this Sack of Sacks have no item list yet; their items sit under Other items.", color = Tokens.Text.SECONDARY, wrap = true)
        val decoded = ctx.member.sacksBagBlob?.let { ctx.items.get(it) }?.takeIf { it.ready }
        sackTiles(ctx, shown) { tile -> tile.owned?.let { decoded?.stacks?.getOrNull(it.slot) } }
    }

    /** Read-only fill-ins for the player's own profile: pages Soul saw in game and sack counts from its menus. */
    private object SoulLocal {
        class Storage(val ender: List<Page>, val backpacks: List<Page>, val at: Long?)

        /**
         * The Ender Chest and backpack pages `storage.json` holds, only while the loaded storage is this
         * very account and profile (the overlay keeps one scope at a time). Pages never opened are skipped.
         */
        fun storage(ctx: ProfileContext): Storage? {
            val scope = storageScope(ctx.identity.uuidUndashed, ctx.profile.profileId) ?: return null
            if (StorageOverlay.scopeKey() != scope) return null
            val seen = StorageOverlay.pages().filter { it.items != null }
            if (seen.isEmpty()) return null
            fun page(view: StoragePageView, title: String): Page {
                val stacks = view.items!!
                return Page(title, stacks.map { info(it) }, stacks, null)
            }
            val ender = seen.filter { it.id.kind == "ender" }.sortedBy { it.id.index }.map { page(it, "Ender Chest ${it.id.index}") }
            val bps = seen.filter { it.id.kind == "backpack" }.sortedBy { it.id.index }.map { page(it, "Backpack ${it.id.index}") }
            val at = try {
                Files.getLastModifiedTime(PlayerDataset.file("storage.json")).toMillis()
            } catch (_: IOException) {
                null
            }
            return Storage(ender, bps, at)
        }

        private fun info(stack: ItemStack): BlobItem? {
            if (stack.isEmpty) return null
            val id = stack.get(DataComponents.CUSTOM_DATA)?.copyTag()?.getStringOr("id", "")?.takeIf { it.isNotEmpty() }
            val lore = stack.get(DataComponents.LORE)?.lines()?.map { it.string }.orEmpty()
            return BlobItem(id, stack.hoverName.string, lore, stack.count, recombobulated = false)
        }

        /** Counts read from the player's sack menus or `[Sacks]` chat (not the API prefill), when this profile is the one in game. */
        fun sacks(ctx: ProfileContext): Map<String, Pair<Long, Long>>? {
            val current = SkyblockProfileState.current ?: return null
            val joined = MojangUuid.undashedOrNull(SkyblockProfileState.profileId)
            val same = if (joined != null) joined.equals(MojangUuid.undashedOrNull(ctx.profile.profileId), ignoreCase = true) else current.equals(ctx.profile.cuteName, ignoreCase = true)
            if (!same) return null
            return SackState.allCounts().filterValues { it.source != SackSource.API && it.updatedAt > 0L }.mapValues { it.value.count to it.value.updatedAt }
        }
    }
}
