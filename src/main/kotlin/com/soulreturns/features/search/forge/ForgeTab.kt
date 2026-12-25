package com.soulreturns.features.search.forge

import com.soulreturns.data.recipes.RecipeCatalogClient
import com.soulreturns.data.recipes.RecipeIndex
import com.soulreturns.data.skyblock.SkyblockSelfProfile
import com.soulreturns.features.inventorybuttons.InventoryButtonIcons
import com.soulreturns.features.search.SearchEverywhere
import com.soulreturns.features.search.SearchRow
import com.soulreturns.features.search.SearchScrolls
import com.soulreturns.features.search.SearchSections
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*

internal class ForgeData(
    val owned: OwnedSnapshot,
    val index: RecipeIndex,
    val profile: ForgeProfileData,
    val book: ForgeBookData,
    val catalog: String,
    now: Long,
) {
    val locks = profile.locked
    val qfInfo = Forge.quickForge()
    val qf = qfInfo.fraction
    val slots = Forge.slots(now, qf)
    val free = if (slots.isEmpty()) ForgeEngine.SLOTS else slots.count { it is Forge.Idle }
    val expiresAt = slots.filterIsInstance<Forge.Busy>().minOfOrNull { it.endsAt } ?: Long.MAX_VALUE
    val model = ForgeModel.of(profile.goal, index, locks, owned, qf, free, Forge.marks(profile.goal))
    val cats get() = ForgeCategories.current(index, book)
    val available = catalog != "loading" && catalog != "offline"

    fun duration(base: Long, max: Int = 4) = ForgeFormat.duration(ForgeEngine.shownSeconds(base, qf), max)

    fun times(base: Long, max: Int = 4): String {
        val current = duration(base, max)
        if (qf >= ForgeEngine.QF_MAX) return current
        val best = ForgeEngine.shownSeconds(base, ForgeEngine.QF_MAX)
        return "$current · ${ForgeFormat.duration(best, max)} at QF 20"
    }
}

internal fun KitBuilder.forgeIcon(id: String, size: Int = 20) =
    itemIcon(InventoryButtonIcons.stack(ForgeItems.info(id).look), size)

/** Only navigation and scroll offsets outlive the screen. K returns here after a locator or /viewrecipe. */
internal class ForgeSession private constructor(val profile: String?) {
    var picking = false
    var category = ALL
    val query = state("")
    var preview: String? = null
    var selected: String? = null
    var gather = false
    val open = HashMap<String, Boolean>()
    var allOpen = false
    val gatherOpen = HashSet<String>()
    val positions = HashMap<String, Float>()

    companion object {
        const val ALL = "all"
        const val UNSORTED = "\u0000unsorted"
        private var session = ForgeSession(null)

        fun forProfile(id: String?): ForgeSession {
            if (session.profile != id) session = ForgeSession(id)
            return session
        }
    }
}

internal class ForgeTab(
    val tree: KitTree,
    val sections: SearchSections,
    val showInSearch: (SearchRow) -> Unit,
) {
    var session = ForgeSession.forProfile(SearchEverywhere.profile())
        private set
    lateinit var data: ForgeData
        private set
    val picking get() = ::data.isInitialized && data.available && (session.picking || data.model == null)
    val second = state(0L)
    private val minute = state(0L)
    private val editing = state(false)
    private val picker = ForgePicker(this)
    private var scrolls = SearchScrolls(session.positions)

    fun refresh() {
        val current = ForgeSession.forProfile(SearchEverywhere.profile())
        val changed = current !== session
        if (changed) {
            session = current
            scrolls = SearchScrolls(session.positions)
            tree.invalidate()
        }
        Forge.syncApi()
        SkyblockSelfProfile.refreshIfStale(5 * 60_000L)
        val now = System.currentTimeMillis()
        val owned = ForgeOwned.snapshot()
        val index = RecipeCatalogClient.index
        val profile = ForgeStore.read()
        val book = ForgeStore.book()
        val catalog = RecipeCatalogClient.state()
        minute.value = now / 60_000L
        second.value = now / 1000L
        if (!changed && ::data.isInitialized && data.owned === owned && data.index === index && data.profile == profile &&
            data.book === book && data.catalog == catalog && now < data.expiresAt) return
        data = ForgeData(owned, index, profile, book, catalog, now)
        session.selected?.let { id ->
            if (data.model?.byId?.containsKey(id) != true && owned.have(id) <= 0L) session.selected = null
        }
        if (session.category != ForgeSession.ALL && session.category != ForgeSession.UNSORTED && session.category !in data.cats.categories) {
            session.category = ForgeSession.ALL
        }
        tree.invalidate()
    }

    fun beforeFrame() {
        editing.value = tree.focused is MarkField
        scrolls.beforeFrame()
    }

    fun removed() = scrolls.save()
    fun pane(key: String, node: Scroll) = scrolls.pane(key, node)
    fun reset(key: String) = scrolls.reset(key)

    fun previewFirst(): Boolean {
        picker.previewFirst(data, session, session.query.peek())
        return true
    }

    fun select(id: String?) {
        session.selected = id
        reset("detail")
        tree.invalidate()
    }

    fun escape(): Boolean {
        if (session.selected != null) select(null)
        else if (session.picking && ::data.isInitialized && data.model != null) {
            session.picking = false
            tree.invalidate()
        } else return false
        return true
    }

    fun status(builder: KitBuilder) = with(builder) {
        val qf = data.qfInfo
        val boost = if (!qf.known) "Quick Forge not read yet · base times" else if (qf.fraction > 0) {
            "Quick Forge ${Math.round(qf.fraction * 100)}%" + (qf.level?.let { " (level $it)" } ?: "") + " · times are yours"
        } else "No Quick Forge on the active tree"
        val slots = if (data.slots.isEmpty()) "Forge slots not seen yet" else "${data.free} of ${ForgeEngine.SLOTS} forge slots free"
        text(boost, Tokens.Type.DETAIL, if (qf.known) Tokens.Text.DIM else Tokens.State.WARN)
            .tooltip(if (qf.known) boost else "Open Heart of the Mountain or a Forge recipe page to read Quick Forge.")
        text(slots, Tokens.Type.DETAIL).tooltip(if (data.slots.isEmpty()) "Open The Forge once to read your slots." else slots)
        spacer()
        scope {
            val age = data.index.updatedAt?.let { ago(minute.value - it / 60_000L) }
            val label = when (data.catalog) {
                "stale" -> "Offline · recipes from ${age ?: "an unknown date"}"
                "loaded" -> "Recipes updated ${age ?: "recently"}"
                "loading" -> "Loading recipes…"
                else -> "Recipes not downloaded"
            }
            text(label, Tokens.Type.SMALL, if (data.catalog == "stale" || !data.available) Tokens.State.WARN else Tokens.Text.DIM)
                .tooltip(label)
        }.shrinks()
    }

    private fun ago(minutes: Long): String {
        if (minutes < 1) return "just now"
        val value = if (minutes < 60) minutes else if (minutes < 1440) minutes / 60 else minutes / 1440
        val unit = if (minutes < 60) "minute" else if (minutes < 1440) "hour" else "day"
        return "$value $unit${if (value == 1L) "" else "s"} ago"
    }

    fun footer(builder: KitBuilder) = with(builder) {
        val note = "Owned = island chests, storage, sacks, inventory and the forge. Last seen, not live."
        text(note, Tokens.Type.SMALL).grow().tooltip(note)
        scope {
            row(gap = 10) {
                if (editing.value) {
                    keyHint("Enter", action = "Set")
                    keyHint("Up", "Down", joiner = "/", action = "Step")
                    keyHint("Esc", action = "Cancel")
                } else {
                    keyHint("Ctrl", "Tab", action = "Search")
                    if (picking) keyHint("Enter", action = "Preview first")
                    keyHint("Esc", action = if (session.selected != null) "Back" else if (session.picking && data.model != null) "Back to goal" else "Close")
                }
            }
        }
    }

    fun body(builder: KitBuilder) = with(builder) {
        val model = data.model
        if (!data.available) {
            val loading = data.catalog == "loading"
            center {
                column(gap = 14, align = Align.CENTER) {
                    if (loading) spinner(24) else icon(icon("offline"), 24, Tokens.State.WARN)
                    text(if (loading) "Loading forge recipes…" else "Forge recipes not downloaded yet", Tokens.Type.TITLE)
                    data.profile.goal?.let { text("Saved goal: ${ForgeItems.name(it)}") }
                    text("Recipes work offline after the first download. You can still search your items.", Tokens.Type.DETAIL, wrap = true)
                    if (!loading) button("Retry", icon("refresh")) { RecipeCatalogClient.retry(); refresh() }
                }
            }.grow()
        } else if (session.picking || model == null) picker.build(this, data, session)
        else ForgeGoalView(this@ForgeTab, data, model, session).build(this)
    }

    companion object {
        const val SEARCH = "forge-search"
    }
}
