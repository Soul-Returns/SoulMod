package com.soulreturns.features.search.forge

import com.soulreturns.features.search.SackSearchSource
import com.soulreturns.features.search.SearchEverywhere
import com.soulreturns.features.search.forge.ForgeFormat.amount
import com.soulreturns.features.search.forge.ForgeFormat.duration
import com.soulreturns.features.search.forge.ForgeFormat.number
import com.soulreturns.features.search.forge.ForgeItems.name
import com.soulreturns.features.search.plural
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import kotlin.math.floor

internal class ForgeGoalView(
    private val tab: ForgeTab,
    private val d: ForgeData,
    private val m: ForgeModel,
    private val s: ForgeSession,
) {
    private val ready = m.root.times == 1L && ForgeEngine.readyTimes(m.root) == 1L && m.root.recipe?.lock == null
    private val missing = m.gather.count { it.top.missing > 0 }

    fun build(builder: KitBuilder) = with(builder) {
        goalBar()
        val gaps = buildList {
            if (d.owned.known["sacks"] != true) add("Sacks unknown: open your sacks once")
            if (d.owned.known["storage"] == false) add("Storage not seen yet")
            if (d.owned.known["island"] == false) add("No island chests remembered")
        }
        if (gaps.isNotEmpty()) text(gaps.joinToString(" · "), Tokens.Type.SMALL, Tokens.State.WARN, wrap = true)
        row(gap = 16, align = Align.STRETCH) {
            column(gap = 8) { treePane() }.grow(1.23f)
            surface(SurfaceStyle.TILE, gap = 10) {
                val id = s.selected
                if (id == null) planPane() else {
                    link(if (s.gather) "Back to Still to gather" else "Back to Right now") { tab.select(null) }
                    tab.pane("detail", scroll {
                        column(gap = 12) { details(id) }.pad(0, 0, 10, 0)
                    }).grow()
                }
            }.pad(12).grow()
        }.key("goal:${s.profile}:${m.goal}").grow()
    }

    private fun KitBuilder.goalBar() {
        val recipe = m.root.recipe
        val lock = recipe?.lock
        surface(SurfaceStyle.TILE, gap = 6) {
            row(gap = 14) {
                forgeIcon(m.goal, 34)
                column(gap = 3) {
                    caption("Goal · ${d.cats.categoryOf(m.goal) ?: "Forge"}")
                    text(name(m.goal), Tokens.Type.HEADING, ForgeItems.color(m.goal), wrap = true, maxLines = 2).tooltip(name(m.goal))
                }.grow()
                if (ready && recipe != null) {
                    column(gap = 4) {
                        text("Ready to forge", Tokens.Type.TOOL_TITLE, Tokens.State.OK)
                        val count = recipe.inputs.count { it.first != ForgeEngine.COINS }
                        text("All $count inputs owned · ${d.times(recipe.baseSeconds)}", Tokens.Type.DETAIL, wrap = true)
                    }.grow()
                } else {
                    column(gap = 4) {
                        text("${m.time.processes} of ${m.totalProcesses} processes left", Tokens.Type.LABEL)
                        val best = if (d.qf < ForgeEngine.QF_MAX) " · ${duration(m.best.bound, 2)} at QF 20" else ""
                        text("At least ${duration(m.time.bound, 2)} on ${ForgeEngine.SLOTS} slots$best", Tokens.Type.DETAIL, wrap = true)
                    }.grow(1.15f).tooltip {
                        title("Forge time left")
                        line("In sequence: ${duration(m.time.serial)}")
                        line("Longest chain: ${duration(m.time.chain)}")
                        line("On ${ForgeEngine.SLOTS} slots: at least ${duration(m.time.bound)}")
                        if (d.qf < ForgeEngine.QF_MAX) line("With Quick Forge 20: ${duration(m.best.bound)} on ${ForgeEngine.SLOTS} slots, chain ${duration(m.best.chain)}")
                        line("Assumes you refill each slot immediately. Gathering and crafting take extra time.")
                    }
                    column(gap = 4) {
                        text("$missing", Tokens.Type.TITLE, if (missing > 0) Tokens.State.WARN else Tokens.State.OK)
                        text("Still to gather", Tokens.Type.SMALL)
                    }
                }
                button("Change goal") {
                    s.picking = true
                    s.selected = null
                    s.preview = m.goal
                    s.category = d.cats.categoryOf(m.goal) ?: ForgeSession.ALL
                    tab.reset("recipes")
                    tab.reset("preview")
                    tab.tree.invalidate()
                    tab.tree.requestFocus(ForgeTab.SEARCH, false)
                }
            }
            if (lock != null) text("$lock · Plan anyway, forge later.", Tokens.Type.DETAIL, Tokens.State.WARN, wrap = true)
        }.pad(12)
    }

    private fun KitBuilder.treePane() {
        val forge = m.agg.count { it.kind == StepKind.FORGE && it.times > 0 }
        val craft = m.agg.count { it.kind == StepKind.CRAFT && it.times > 0 }
        row(gap = 10) {
            caption("Parts · $forge forge · $craft craft").grow()
            link("Collapse") { expand(false) }
            link("Expand all") { expand(true) }
        }
        if (m.marks.isNotEmpty()) row(gap = 8) {
            text("${m.marks.size} marked by you", Tokens.Type.DETAIL, MARK).grow()
            link("Clear all") {
                if (current()) {
                    Forge.clearMarks(m.goal)
                    tab.refresh()
                }
            }.tooltip("Remove your marks for ${name(m.goal)} only")
        }
        columns("Part", 18)
        tab.pane("tree", scroll {
            column(gap = 3) { branch(m.root) }.pad(0, 0, 10, 0)
        }).grow()
    }

    private fun KitBuilder.columns(label: String, right: Int) {
        row(gap = 6) {
            caption(label, Tokens.Text.DIM).grow()
            caption("Need", Tokens.Text.DIM).fixedWidth(NEED)
            caption("Have", Tokens.Text.DIM).fixedWidth(HAVE)
            caption("Missing", Tokens.Text.DIM).fixedWidth(MISSING)
        }.pad(8, 0, right, 0)
    }

    private fun expand(all: Boolean) {
        s.allOpen = all
        s.open.clear()
        tab.tree.invalidate()
    }

    private fun KitBuilder.branch(n: ForgeNode) {
        val expanded = s.open[n.key] ?: (s.allOpen || n.depth == 0)
        val step = m.byId.getValue(n.id)
        val mark = m.marks[n.id] ?: 0L
        val canMark = n.depth > 0 && n.kind != StepKind.COINS && (step.missing > 0L || mark > 0L)
        val kind = kindLine(n, step)
        val indent = minOf(n.depth, 8) * 10
        val selected = n.id == s.selected
        val background = if (selected) 0x293B82F6 else if (mark > 0) 0x1059DCCB else Tokens.Surface.TILE
        box(Tokens.Radius.CONTROL, background, hoverFill = Tokens.Surface.CONTROL, horizontal = false, gap = 3) {
            row(gap = 6) {
                row(gap = 6) {
                    if (n.children.isNotEmpty()) {
                        val label = if (expanded) "Collapse" else "Expand"
                        iconSquare(icon(if (expanded) "collapse" else "expand"), "$label ${name(n.id)}", 22) {
                            s.open[n.key] = !expanded
                            tab.tree.invalidate()
                        }
                    } else gap(w = 22)
                    forgeIcon(n.id)
                    text(name(n.id), Tokens.Type.LABEL, ForgeItems.color(n.id), wrap = true, maxLines = 2).grow().tooltip(name(n.id))
                }.pad(indent, 0, 0, 0).grow()
                amounts(n.id, n.need, n.found, n.marked)
                column(gap = 2) { stateCell(n.id, n.recipe, n.missing, n.marked, ForgeEngine.status(n)) }.fixedWidth(MISSING)
            }
            row(gap = 6) {
                text(kind, Tokens.Type.SMALL, if (n.recipe?.lock != null) Tokens.State.WARN else Tokens.Text.DIM, wrap = true, maxLines = 2)
                    .grow().tooltip(kind)
                if (canMark) markControl(step, mark)
            }.pad(indent + 28, 0, 0, 0)
            if (mark > 0) row(gap = 8) {
                text(markSummary(n, step, mark), Tokens.Type.SMALL, MARK, wrap = true).grow()
                link("Undo", Tokens.Type.SMALL) { mark(step, 0L) }
            }.pad(indent + 28, 0, 0, 0)
        }.padHV(8, 6).key(n.key).label("${name(n.id)}, $kind").onClick { tab.select(n.id) }
        if (expanded) for (child in n.children) branch(child)
    }

    private fun kindLine(n: ForgeNode, step: ForgeStep): String {
        val recipe = n.recipe ?: return if (n.kind == StepKind.COINS) "Coins · purse + bank" else "Base material"
        recipe.lock?.let { return it }
        val base = if (n.kind == StepKind.FORGE) "Forge · ${d.times(recipe.baseSeconds, 2)}" else "Craft · ${inputs(recipe)}"
        val times = if (n.times > 1) " · ×${number(n.times)}" else if (n.missing == 0L) " · nothing to make" else ""
        return base + times + if (step.at > 1) " · ${amount(step.need)} in goal" else ""
    }

    private fun inputs(recipe: ForgeRecipe): String {
        val input = recipe.inputs.singleOrNull()
        return if (input == null) "${recipe.inputs.size} inputs → 1" else "${number(input.second)} ${name(input.first)} → 1"
    }

    private fun markSummary(node: ForgeNode, step: ForgeStep, mark: Long): String {
        if (node.marked == node.need) return "Marked done by you" + if (node.recipe != null) " · parts below not counted" else ""
        if (step.found > 0L || step.marked < mark) {
            val extra = if (mark > step.marked) " · ${number(mark - step.marked)} not needed now" else ""
            return "Soul found ${number(step.found)} · ${number(step.marked)} of your ${number(mark)} marked used$extra"
        }
        return "${number(mark)} of ${number(step.need)} marked done by you"
    }

    private fun current() = s.profile == SearchEverywhere.profile() && m.goal == Forge.goal()

    private fun mark(step: ForgeStep, value: Long) {
        if (!current()) return
        val saved = Forge.marks(m.goal)[step.id] ?: 0L
        if (saved == value) return
        Forge.setMark(m.goal, step.id, value.coerceIn(0L, step.need))
        tab.refresh()
    }

    private fun KitBuilder.markControl(step: ForgeStep, saved: Long) {
        val tip = "Count parts Soul can't see, such as a part on a drill or in a friend's forge. Only affects this plan."
        if (step.need == 1L) {
            choiceChip(if (saved > 0) "Marked done" else "I have this", saved > 0) { mark(step, if (it) 1L else 0L) }
                .tooltip(if (saved > 0L) "Counts as owned with everything it is made from. Click to undo." else tip)
            return
        }
        row(gap = 4) {
            text("Done", Tokens.Type.SMALL, MARK)
            iconSquare(icon("arrow_down"), "Mark one less", 22) { step(step, -1) }
            add(MarkField(saved, step.need) { mark(step, it) }).key(step.id).label("${name(step.id)} marked done")
                .tooltip("$tip Type a number, use the arrows or scroll while editing. Shift+arrow steps by ten.")
            iconSquare(icon("arrow_up"), "Mark one more", 22) { step(step, 1) }
            text("/ ${amount(step.need)}", Tokens.Type.SMALL).tooltip("Needed in this goal: ${number(step.need)}")
            link("All", Tokens.Type.SMALL) { mark(step, step.need) }
        }.tooltip(tip)
    }

    private fun step(step: ForgeStep, delta: Int) {
        val saved = Forge.marks(m.goal)[step.id] ?: 0L
        mark(step, markValue(saved, step.need, saved.toString(), delta))
    }

    private fun KitBuilder.amounts(id: String, need: Long, have: Long, marked: Long) {
        text(amount(need), Tokens.Type.LABEL).fixedWidth(NEED).tooltip("Need ${number(need)}")
        column(gap = 4) {
            row(gap = 3) {
                text(amount(have), Tokens.Type.LABEL)
                if (marked > 0L) text("+${amount(marked)}", Tokens.Type.SMALL, MARK)
            }
            add(StockBar(d.owned, mapOf(id to have.toDouble()), marked.toDouble(), need))
        }.fixedWidth(HAVE).tooltip {
            title(name(id))
            val parts = d.owned.bySource(id)
            if (parts.isEmpty()) line("None seen yet")
            for (p in parts) {
                val source = ForgeOwned.source(p.source)
                val where = if (source != null && p.where.isNotBlank()) " · ${p.where}" else ""
                line("${source?.label ?: p.where}: ${number(p.count)}$where", sourceColor(p.source))
            }
            if (marked > 0) line("Marked by you: ${number(marked)} · counts as owned in this plan", MARK)
            val short = need - have - marked
            line("Need ${number(need)}" + if (short > 0) " · missing ${number(short)}" else "")
            if (id != ForgeEngine.COINS && d.owned.known["sacks"] != true) line("Sacks unknown: there may be more.", Tokens.State.WARN)
        }
    }

    private fun KitBuilder.stateCell(id: String, recipe: ForgeRecipe?, missing: Long, marked: Long, status: StepStatus) {
        if (status.state == StepState.COVERED) {
            text(if (marked > 0) "Marked" else "Have it", Tokens.Type.LABEL, if (marked > 0) MARK else Tokens.State.OK)
        } else if (status.state == StepState.MISSING) {
            text(amount(missing), Tokens.Type.LABEL, Tokens.State.DANGER).tooltip("Missing ${number(missing)}")
        } else {
            if (recipe != null && recipe.kind == StepKind.CRAFT) {
                recipeLink(id, recipe, status.make, "Craft ${amount(status.make)}")
            } else text("Forge ${amount(status.make)}", Tokens.Type.LABEL, Tokens.State.OK)
            if (status.state == StepState.PARTIAL) text("${amount(status.short)} short", Tokens.Type.SMALL, Tokens.State.DANGER)
        }
    }

    private fun KitBuilder.recipeLink(id: String, recipe: ForgeRecipe, count: Long, label: String) {
        val fetch = d.owned.fetch(recipe, count)
        link(label) { Forge.viewRecipe(id) }.tooltip {
            title("Open the recipe in game")
            line("Sends /viewrecipe $id")
            if (fetch.isNotEmpty()) line("Fetch first: $fetch", Tokens.State.WARN)
        }
    }

    private fun KitBuilder.planPane() {
        val count = m.plan.forge.size + m.plan.craft.size
        segmentedItems(listOf(StripItem("Right now", count = count), StripItem("Still to gather", count = missing)),
            if (s.gather) 1 else 0, "Forge plan") {
            s.gather = it == 1
            tab.reset("plan")
            tab.tree.invalidate()
        }
        tab.pane("plan", scroll {
            column(gap = 10) {
                if (s.gather) gather() else rightNow()
            }.pad(0, 0, 10, 0)
        }).grow()
    }

    private fun KitBuilder.rightNow() {
        val plan = m.plan
        val slots = if (d.slots.isEmpty()) "Slots not read · assumes ${ForgeEngine.SLOTS} free" else "Forge slots · ${d.free} free"
        caption(slots)
        row(gap = 4, align = Align.STRETCH) {
            for (b in d.slots.filterIsInstance<Forge.Busy>()) scope {
                val left = b.secondsLeft(tab.second.value * 1000L)
                val prefix = if (b.approx) "~" else ""
                slot(b.outputId, prefix + duration(left, 2), Tokens.State.OK).tooltip {
                    title(name(b.outputId))
                    line("Running · $prefix${duration(left, 3)} left")
                    if (b.approx) {
                        val boost = if (d.qfInfo.known) " at Quick Forge ${Math.round(d.qf * 100)}%" else ""
                        line("Estimated from your SkyBlock profile$boost. Open The Forge to confirm.")
                    }
                }
            }.key("slot:${b.slot}:${b.outputId}").grow()
            for (done in d.slots.filterIsInstance<Forge.Done>()) {
                slot(done.outputId, "Ready", Tokens.State.OK).grow().tooltip("${name(done.outputId)} · Ready to collect in The Forge.")
            }
            for (unknown in d.slots.filterIsInstance<Forge.Unknown>()) {
                slot(unknown.outputId, "?", Tokens.State.WARN).grow().tooltip("Slot not read · Open The Forge to refresh.")
            }
            for (id in plan.slots) {
                val base = m.byId.getValue(id).recipe!!.baseSeconds
                slot(id, d.duration(base, 2), Tokens.Accent.LIGHT).grow().tooltip {
                    title(name(id)); line("Ready to start · ${d.times(base)}")
                }
            }
            repeat(plan.freeAfter) { slot(null, "Free", Tokens.Text.DIM).grow().tooltip("Free forge slot") }
        }
        if (ready) text("${name(m.goal)} is ready to forge.", Tokens.Type.LABEL, Tokens.State.OK, wrap = true)
        separator("Forge now")
        for (next in plan.forge) {
            val step = next.step
            val recipe = step.recipe!!
            val start = if (next.now == 0L) "${step.ready} ready · no free slot" else "Start ${next.now} now" +
                if (step.ready > next.now) " · ${step.ready - next.now} more when a slot frees" else ""
            actionRow(step.id, "${number(step.times)} left") {
                text(start, Tokens.Type.DETAIL, if (next.now > 0L) Tokens.State.OK else Tokens.State.WARN, wrap = true)
                text(d.times(recipe.baseSeconds, 2), Tokens.Type.SMALL, wrap = true)
                fetch(recipe, next.now)
            }
        }
        if (plan.forge.isEmpty()) text(if (plan.waiting.isEmpty()) "Nothing left to forge." else "No forge process has all its inputs yet.", Tokens.Type.DETAIL, wrap = true)
        if (plan.craft.isNotEmpty()) separator("Craft now")
        for (step in plan.craft) {
            val recipe = step.recipe!!
            actionRow(step.id, "×${amount(step.ready)}") {
                text("${inputs(recipe)} · ${number(step.ready)} of ${number(step.times)} ready", Tokens.Type.DETAIL, wrap = true)
                recipeLink(step.id, recipe, step.ready, "Open recipe")
                fetch(recipe, step.ready)
            }
        }
        val waiting = plan.waiting.filterNot { it.step.kind == StepKind.FORGE && it.step.ready > 0L }
        if (waiting.isNotEmpty()) separator("Waiting")
        for (wait in waiting) {
            val step = wait.step
            val block = wait.block
            actionRow(step.id, "×${amount(step.times - step.ready)}") {
                val reason = if (wait.locked) step.recipe?.lock ?: "Locked" else if (block == null) "Waiting for inputs"
                    else "${name(block.id)} · ${number(block.use)} of ${number(block.need)}"
                text(reason, Tokens.Type.DETAIL, if (wait.locked) Tokens.State.WARN else Tokens.Text.DIM, wrap = true)
            }
        }
    }

    private fun KitBuilder.slot(id: String?, label: String, tint: Int): Box =
        box(Tokens.Radius.CONTROL, Tokens.Surface.FIELD, Tokens.Border.TILE, horizontal = false, gap = 4) {
            row(justify = Justify.CENTER) {
                if (id != null) forgeIcon(id, 20) else icon(icon("clock"), 20, Tokens.Text.DIM)
            }
            text(label, Tokens.Type.SMALL, tint).alignSelf(Align.CENTER)
        }.padHV(2, 6)

    private fun KitBuilder.actionRow(id: String, count: String, content: KitBuilder.() -> Unit) {
        box(Tokens.Radius.CONTROL, Tokens.Surface.TILE, hoverFill = Tokens.Surface.CONTROL, gap = 10) {
            forgeIcon(id, 24)
            column(gap = 3) {
                row(gap = 6) {
                    text(name(id), Tokens.Type.LABEL, ForgeItems.color(id), wrap = true).grow()
                    text(count, Tokens.Type.DETAIL, Tokens.Text.PRIMARY)
                }
                content()
            }.grow()
        }.pad(9).label(name(id)).onClick { tab.select(id) }
    }

    private fun KitBuilder.fetch(recipe: ForgeRecipe, count: Long) {
        val fetch = d.owned.fetch(recipe, count)
        if (fetch.isNotEmpty()) text("Fetch first: $fetch", Tokens.Type.SMALL, Tokens.State.WARN, wrap = true)
    }

    private fun KitBuilder.gather() {
        flow(gap = 10, rowGap = 4) {
            for (source in ForgeOwned.SOURCES) {
                if (source.id == "forge" && m.agg.none { a -> d.owned.bySource(a.id).any { it.source == source.id } }) continue
                legend(source.color, source.label)
            }
            if (m.gather.any { it.top.id == ForgeEngine.COINS }) legend(ForgeOwned.COIN_COLOR, "Purse + bank")
            if (m.marks.isNotEmpty()) row(gap = 4) {
                add(StockBar(d.owned, emptyMap(), 1.0, 1)).fixedWidth(16)
                text("Marked by you", Tokens.Type.SMALL, MARK)
            }
        }
        columns("Material", 8)
        for (row in m.gather) {
            val top = row.top
            val id = top.id
            val forms = row.forms.isNotEmpty()
            val expanded = forms && id in s.gatherOpen
            box(Tokens.Radius.CONTROL, Tokens.Surface.TILE, hoverFill = Tokens.Surface.CONTROL, horizontal = false, gap = 6) {
                gatherAmounts(top)
                if (forms) row(gap = 6) {
                    icon(icon(if (expanded) "collapse" else "expand"), 12)
                    text("Make from ${plural(row.forms.size, "lower form")}", Tokens.Type.SMALL).grow()
                    link("Details", Tokens.Type.SMALL) { tab.select(id) }
                }
                val total = d.owned.have(id) + floor(row.lower + row.marked + 1e-9).toLong()
                val pct = (100.0 * (row.found.values.sum() + row.marked) / top.need + 1e-9).toInt().coerceIn(0, 100)
                row(gap = 8) {
                    text("${amount(total)} of ${amount(top.need)}", Tokens.Type.SMALL)
                    add(StockBar(d.owned, row.found, row.marked, top.need)).grow()
                    text("$pct%", Tokens.Type.SMALL)
                }.tooltip("${number(total)} of ${number(top.need)} including lower forms and your marks")
            }.pad(8).key(id).label(name(id)).onClick {
                if (forms) {
                    if (expanded) s.gatherOpen.remove(id) else s.gatherOpen.add(id)
                    tab.tree.invalidate()
                } else tab.select(id)
            }
            if (expanded) {
                text("Missing ${number(top.missing)} ${name(id)}? Craft them from:", Tokens.Type.DETAIL, wrap = true)
                for (form in row.forms) {
                    val item = form.step
                    box(Tokens.Radius.ROW, Tokens.Surface.FIELD, hoverFill = Tokens.Surface.CONTROL, horizontal = false, gap = 4) {
                        gatherAmounts(item)
                        text("${number(form.per)} per ${name(form.of)}", Tokens.Type.SMALL, wrap = true)
                    }.pad(16, 6, 8, 6).label(name(item.id)).onClick { tab.select(item.id) }
                }
            }
        }
    }

    private fun KitBuilder.legend(color: Int, label: String) {
        row(gap = 5) { dot(color, false); text(label, Tokens.Type.SMALL) }
    }

    private fun KitBuilder.gatherAmounts(step: ForgeStep) {
        val id = step.id
        row(gap = 6) {
            row(gap = 6) {
                forgeIcon(id, 18).label("View ${name(id)}").onClick { tab.select(id) }
                text(name(id), Tokens.Type.LABEL, ForgeItems.color(id), wrap = true).grow()
            }.grow()
            amounts(id, step.need, d.owned.have(id), step.marked)
            column {
                if (step.missing > 0L) text(amount(step.missing), Tokens.Type.LABEL, Tokens.State.DANGER).tooltip("Missing ${number(step.missing)}")
                else text(if (step.marked > 0) "Marked" else "Have it", Tokens.Type.LABEL, if (step.marked > 0) MARK else Tokens.State.OK)
            }.fixedWidth(MISSING)
        }
    }

    private fun KitBuilder.details(id: String) {
        val step = m.byId[id]
        val recipe = step?.recipe
        val active = SearchEverywhere.active()
        val sourceIds = active.map { it.id }
        val searchRow = SearchEverywhere.index.rows.asSequence().filter { it.item.skyblockId == id }.maxByOrNull { it.total(sourceIds) }
        row(gap = 10) {
            forgeIcon(id, 28)
            column(gap = 3) {
                text(name(id), Tokens.Type.HEADING, ForgeItems.color(id), wrap = true)
                val kind = if (recipe?.kind == StepKind.FORGE) "Forge · ${d.times(recipe.baseSeconds)} each"
                    else if (recipe != null) "Craft" else if (id == ForgeEngine.COINS) "Purse + bank" else "Base material"
                text(kind, Tokens.Type.DETAIL, wrap = true)
            }.grow()
        }
        if (searchRow != null) link("Show in Search") { tab.showInSearch(searchRow) }
        if (step != null) {
            val status = ForgeEngine.status(step)
            columns("Total", 0)
            row(gap = 6) {
                spacer()
                amounts(id, step.need, d.owned.have(id), step.marked)
                column { stateCell(id, recipe, step.missing, step.marked, status) }.fixedWidth(MISSING)
            }
            if (recipe != null) {
                separator("Inputs")
                recipe.lock?.let { text(it, Tokens.Type.DETAIL, Tokens.State.WARN, wrap = true) }
                for ((input, count) in recipe.inputs) {
                    val target = input in m.byId || d.owned.have(input) > 0
                    listRow(name(input), leading = { forgeIcon(input, 18) }, trailing = { text(number(count), Tokens.Type.LABEL) },
                        wrap = true, onClick = if (target) ({ tab.select(input) }) else null)
                }
                if (step.kind == StepKind.CRAFT && status.make > 0L) {
                    recipeLink(id, recipe, status.make, "Open recipe in game")
                    fetch(recipe, status.make)
                }
                if (step.times > 0) {
                    val forge = step.kind == StepKind.FORGE
                    val total = if (forge) " · ${d.times(recipe.baseSeconds * step.times, 2)} in sequence" else ""
                    text("${number(step.times)} ${if (forge) "processes" else "crafts"} to go · ${number(step.ready)} can start now$total", Tokens.Type.DETAIL, wrap = true)
                }
            }
        } else text("Owned: ${number(d.owned.have(id))}", Tokens.Type.LABEL)
        val parents = m.agg.filter { parent -> parent.times > 0 && parent.recipe?.inputs?.any { it.first == id } == true }
        if (parents.isNotEmpty()) {
            separator("Used for")
            flow { for (parent in parents) link(name(parent.id)) { tab.select(parent.id) } }
        }
        separator("Where you have it")
        val sources = active.filter { it.id != SackSearchSource.ID && searchRow?.has(it.id) == true }
        if (searchRow != null && sources.isNotEmpty()) scope(gap = 6) { tab.sections.build(this, searchRow, sources) }
        val parts = d.owned.bySource(id).filter { part -> sources.none { it.id == part.source } }
        for (p in parts) {
            val label = ForgeOwned.source(p.source)?.label ?: p.where.replaceFirstChar { it.uppercase() }
            listRow(label, sub = p.where.takeUnless { label.equals(it, ignoreCase = true) },
                leading = { dot(sourceColor(p.source), false) }, trailing = { text(number(p.count), Tokens.Type.LABEL) }, wrap = true)
        }
        if (sources.isEmpty() && parts.isEmpty()) text("None remembered yet.", Tokens.Type.DETAIL)
        if (id != ForgeEngine.COINS && d.owned.known["sacks"] != true) text("Sacks unknown · open your sacks once to read counts.", Tokens.Type.SMALL, Tokens.State.WARN, wrap = true)
    }

    private companion object {
        const val NEED = 48
        const val HAVE = 70
        const val MISSING = 76
    }
}
