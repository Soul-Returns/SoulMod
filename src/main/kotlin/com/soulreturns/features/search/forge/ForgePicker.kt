package com.soulreturns.features.search.forge

import com.soulreturns.features.search.SearchEverywhere
import com.soulreturns.features.search.plural
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import java.util.Locale

internal class ForgePicker(private val tab: ForgeTab) {
    private var placement: ForgeCategories? = null
    private var recipes = emptyList<String>()
    private var counts = emptyMap<String, Int>()
    private var cached: Preview? = null

    private fun order(cats: ForgeCategories, ids: Set<String>) {
        if (cats === placement) return
        placement = cats
        val ranks = cats.categories.withIndex().associate { it.value to it.index }
        recipes = ids.sortedWith(compareBy<String>({ ranks[cats.categoryOf(it)] ?: Int.MAX_VALUE },
            { cats.orderOf(it) }, { ForgeItems.name(it).lowercase(Locale.ROOT) }, { it }))
        counts = recipes.groupingBy { cats.categoryOf(it) ?: ForgeSession.UNSORTED }.eachCount()
    }

    private fun matching(s: ForgeSession, cats: ForgeCategories, query: String): List<String> {
        val q = query.trim().lowercase(Locale.ROOT)
        val category = s.category
        if (category == ForgeSession.ALL && q.isEmpty()) return recipes
        val matches = ArrayList<String>()
        val other = ArrayList<String>()
        for (id in recipes) {
            if (category != ForgeSession.ALL && (cats.categoryOf(id) ?: ForgeSession.UNSORTED) != category) continue
            if (q.isEmpty()) matches += id else {
                val name = ForgeItems.name(id).lowercase(Locale.ROOT)
                if (name.startsWith(q)) matches += id else if (q in name) other += id
            }
        }
        matches.addAll(other)
        return matches
    }

    fun build(builder: KitBuilder, d: ForgeData, s: ForgeSession) = with(builder) {
        val cats = d.cats
        order(cats, d.index.forge.keys)
        row(gap = 16, align = Align.STRETCH) {
            tab.pane("categories", scroll {
                column(gap = 5) {
                    caption("Categories")
                    category(s, ForgeSession.ALL, "All recipes", recipes.size)
                    for (category in cats.categories) category(s, category, category, counts[category] ?: 0)
                    counts[ForgeSession.UNSORTED]?.let { category(s, ForgeSession.UNSORTED, "Not sorted yet", it) }
                    if (cats.categories.isEmpty()) text("Open the Forge's category pages once to sort recipes.", Tokens.Type.DETAIL, wrap = true)
                    d.model?.goal?.let { id ->
                        separator("Current goal")
                        listRow(ForgeItems.name(id), sub = "Back to goal", leading = { forgeIcon(id) }, wrap = true) { returnToGoal(s) }
                    }
                }.pad(10, 4, 9, 0)
            }).fixedWidth(192)
            column(gap = 10) {
                textField(s.query, "Search forge recipes…", icon("search")) { tab.reset("recipes") }
                    .key(ForgeTab.SEARCH).label("Search forge recipes").onSubmit { term ->
                        previewFirst(d, s, term)
                    }.autoFocus = true
                scope(gap = 8) {
                    val term = s.query.value
                    val matches = matching(s, cats, term)
                    val locked = matches.count { it in d.locks }
                    row(gap = 8) {
                        caption(plural(matches.size, "recipe")).grow()
                        if (locked > 0) text("$locked locked", Tokens.Type.SMALL, Tokens.State.WARN)
                    }
                    if (matches.isEmpty()) {
                        center {
                            column(gap = 10, align = Align.CENTER) {
                                text("No recipes found", Tokens.Type.TOOL_TITLE)
                                if (term.isNotEmpty()) button("Clear search") {
                                    s.query.value = ""
                                    tab.tree.requestFocus(ForgeTab.SEARCH, false)
                                }
                            }
                        }.grow()
                    } else tab.pane("recipes", virtualList(matches.size, estimate = 44, gap = 2, key = { matches[it] }) { i ->
                        val id = matches[i]
                        val entry = d.index.forge.getValue(id)
                        val lock = d.locks[id]
                        val ready = lock == null && entry.inputs.all { (key, need) -> d.owned.have(key) >= need } &&
                            (entry.coins <= 0L || d.owned.have(ForgeEngine.COINS) >= entry.coins)
                        val inputs = entry.inputs.size + if (entry.coins > 0) 1 else 0
                        val sub = lock ?: "${d.duration(entry.baseSeconds)} · ${plural(inputs, "input")}"
                        listRow(ForgeItems.name(id), sub, selected = s.preview == id, leading = { forgeIcon(id, 24) }, trailing = {
                            if (id == d.model?.goal) chip("Goal", Tokens.Accent.LIGHT)
                            else if (ready) chip("Can forge", Tokens.State.OK)
                            else if (lock != null) icon(icon("lock"), 14, Tokens.State.WARN)
                        }) { preview(s, id) }.fixedHeight(44).tooltip { title(ForgeItems.name(id)); line(sub) }
                    }).pad(0, 0, 8, 0).grow()
                }.grow()
            }.grow()
            surface(SurfaceStyle.TILE) {
                tab.pane("preview", scroll {
                    column(gap = 12) {
                        val id = s.preview
                        if (id == null || id !in d.index.forge) introduction(d) else previewPane(d, s, id)
                    }.pad(0, 0, 8, 0)
                }).grow()
            }.pad(14).grow(1.04f)
        }.key("picker:${s.profile}").grow()
    }

    private fun KitBuilder.category(s: ForgeSession, id: String, label: String, count: Int) {
        railItem(label, null, selected = s.category == id, trailing = { badge(count) }) {
            s.category = id
            s.preview = null
            tab.reset("recipes")
            tab.reset("preview")
            tab.tree.invalidate()
        }.key(id).tooltip(label)
    }

    fun previewFirst(d: ForgeData, s: ForgeSession, term: String) {
        matching(s, d.cats, term).firstOrNull()?.let { preview(s, it) }
    }

    private fun preview(s: ForgeSession, id: String) {
        s.preview = id
        tab.reset("preview")
        tab.tree.invalidate()
    }

    private fun returnToGoal(s: ForgeSession) {
        s.picking = false
        tab.tree.invalidate()
    }

    private fun KitBuilder.introduction(d: ForgeData) {
        caption("Forge planner")
        text("What do you want to make?", Tokens.Type.PAGE_TITLE, wrap = true)
        text("Choose a recipe to preview it. Set a goal to see which parts you own, what to gather and what you can start right now.", wrap = true)
        separator("Counted as owned")
        for (source in ForgeOwned.SOURCES) {
            if (source.id == "forge") continue
            val known = d.owned.known[source.id] == true
            val coverage = SearchEverywhere.sources.firstOrNull { it.id == source.id && it.enabled() }?.coverage()?.long
            val detail = if (source.id == "inventory") "Live" else if (source.id == "sacks" && !known) "Open your sacks once to read counts."
                else coverage ?: if (known) "Counts remembered" else "Not seen yet"
            row(gap = 8) {
                dot(source.color, false)
                column(gap = 3) {
                    text(source.label, Tokens.Type.LABEL)
                    text(detail, Tokens.Type.SMALL, if (!known && source.id != "inventory") Tokens.State.WARN else Tokens.Text.DIM, wrap = true)
                }.grow()
            }
        }
        val times = if (d.qfInfo.known) "Your Quick Forge: ${Math.round(d.qf * 100)}%." else "Quick Forge not read yet."
        text("$times Your goal is remembered per profile.", Tokens.Type.DETAIL, wrap = true)
    }

    private class Preview(val key: List<Any>, val time: TimeLeft, val best: TimeLeft, val missing: Int)

    private fun estimate(d: ForgeData, id: String): Preview {
        val marks = Forge.marks(id)
        val key = listOf(id, d.index, d.locks, d.owned, d.qf, marks)
        cached?.let { if (it.key == key) return it }
        val root = ForgeEngine.expand(id, ForgeRecipes(d.index, d.locks), d.owned::have) { marks[it] ?: 0L }
        val agg = ForgeEngine.aggregate(root)
        val time = ForgeEngine.timeLeft(root, agg, ForgeEngine.SLOTS, d.qf)
        val best = ForgeEngine.timeLeft(root, agg, ForgeEngine.SLOTS, ForgeEngine.QF_MAX)
        return Preview(key, time, best, ForgeEngine.gather(agg).count { it.missing > 0 }).also { cached = it }
    }

    private fun KitBuilder.previewPane(d: ForgeData, s: ForgeSession, id: String) {
        val entry = d.index.forge.getValue(id)
        row(gap = 12) {
            forgeIcon(id, 32)
            column(gap = 4) {
                caption(d.cats.categoryOf(id) ?: "Forge")
                text(ForgeItems.name(id), Tokens.Type.HEADING, ForgeItems.color(id), wrap = true)
                text(d.times(entry.baseSeconds), Tokens.Type.DETAIL, wrap = true)
            }.grow()
        }
        d.locks[id]?.let { text("$it · You can still plan this goal.", Tokens.Type.DETAIL, Tokens.State.WARN, wrap = true) }
        val goal = d.model?.goal
        val label = if (goal == id) "This is your goal" else if (goal == null) "Set as goal" else "Make this the goal"
        button(label, variant = if (goal == id) ButtonVariant.DEFAULT else ButtonVariant.ACCENT) {
            if (goal != id && s.profile == SearchEverywhere.profile()) {
                Forge.setGoal(id)
                s.open.clear()
                s.allOpen = false
                s.selected = null
                tab.reset("tree")
                tab.reset("plan")
                tab.refresh()
            }
            returnToGoal(s)
        }
        if (goal != null && id != goal) text("Replaces ${ForgeItems.name(goal)}", Tokens.Type.SMALL, wrap = true)
        separator("Inputs · owned / needed")
        column(gap = 6) {
            for ((input, need) in entry.inputs) ingredient(d, input, need)
            if (entry.coins > 0) ingredient(d, ForgeEngine.COINS, entry.coins)
        }
        val preview = estimate(d, id)
        val time = preview.time
        val best = if (d.qf < ForgeEngine.QF_MAX) " · ${ForgeFormat.duration(preview.best.bound)} at QF 20" else ""
        separator("Whole plan")
        text(if (time.processes <= 1L) "Only this process" else "${time.processes} forge processes", Tokens.Type.TOOL_TITLE)
        text("At least ${ForgeFormat.duration(time.bound)} on ${ForgeEngine.SLOTS} slots$best", Tokens.Type.DETAIL, wrap = true)
        text(if (preview.missing == 0) "All materials covered" else "${plural(preview.missing, "material")} still to gather",
            Tokens.Type.DETAIL, if (preview.missing == 0) Tokens.State.OK else Tokens.State.WARN)
    }

    private fun KitBuilder.ingredient(d: ForgeData, id: String, need: Long) {
        val owned = d.owned.have(id)
        row(gap = 8) {
            forgeIcon(id, 18)
            text(ForgeItems.name(id), Tokens.Type.LABEL, ForgeItems.color(id), wrap = true).grow()
            if (owned >= need) icon(icon("check"), 14, Tokens.State.OK)
            text("${ForgeFormat.number(minOf(need, owned))} / ${ForgeFormat.number(need)}", Tokens.Type.DETAIL,
                if (owned >= need) Tokens.State.OK else Tokens.Text.PRIMARY)
        }
    }
}
