package com.soulreturns.features.search.forge

import com.soulreturns.config.gui.render.SoulPanel
import com.soulreturns.config.gui.render.SoulRenderPipelines
import com.soulreturns.features.search.SackSearchSource
import com.soulreturns.features.search.SearchEverywhere
import com.soulreturns.features.search.SearchEverywhereLayout
import com.soulreturns.features.search.SearchEverywhereLayout.Rect
import com.soulreturns.features.search.SearchRow
import com.soulreturns.features.search.SectionAction
import net.minecraft.client.gui.GuiGraphicsExtractor
import kotlin.math.max
import kotlin.math.min

/**
 * The goal view of the Forge tab, layout "tree" (`forge.js` goalView): goal bar, notice strip, then the tree pane
 * on the left and Right now | Still to gather (or a material's details) on the right. Under 660 Soul px the two
 * panes stack and the part below the goal bar scrolls as one.
 */
internal class ForgeGoalView(private val ui: ForgeUi, private val showInSearch: (SearchRow) -> Unit) {
    private val c get() = ui.c
    private val d get() = ui.d
    private val s = ForgeSession
    private lateinit var m: ForgeModel
    private var compact = false
    private var lastSplitContent = 0

    // ---------------------------------------------------------------- entry

    fun draw(g: GuiGraphicsExtractor, body: Rect, compactMode: Boolean) {
        m = d.model ?: return
        s.markRect = null
        compact = compactMode
        val notice = noticeText()
        val layout = ForgeLayout.goal(body, notice != null, compact)
        goalBar(g, layout.bar)
        if (notice != null && layout.notice != null) {
            val r = layout.notice
            g.fill(r.x, r.y, r.right, r.bottom, 0xFF221D14.toInt())
            g.fill(r.x, r.bottom - 1, r.right, r.bottom, 0xFF3A3020.toInt())
            c.clip(g, r)
            c.text(g, c.fit(notice, r.width - 40, ui.em(10)), r.x + 20, r.y, r.bottom, ForgeColors.AMBER, ui.em(10), false)
            c.endClip(g)
        }
        val split = layout.split
        if (compact) {
            s.bodyScroll.content = lastSplitContent
            s.bodyScroll.view = split.height
            s.bodyScroll.clamp()
            val shift = s.bodyScroll.pos.toInt()
            val treeInner = Rect(layout.leftInner.x, layout.leftInner.y - shift, layout.leftInner.right, split.bottom + 100000)
            val treeH = treePane(g, treeInner, split)
            val rightTop = treeInner.y + treeH
            val rightInner = Rect(layout.rightInner.x, rightTop, layout.rightInner.right, split.bottom + 100000)
            val rightH = rightPane(g, rightInner, split)
            lastSplitContent = ForgeLayout.PANE_TOP + treeH + rightH + 8
            c.bodyScrollbar(g, s.bodyScroll, split)
        } else {
            g.fill(layout.left.right - 1, split.y, layout.left.right, split.bottom, ForgeColors.EDGE)
            g.fill(layout.right.x, split.y, layout.right.right, split.bottom, 0x88181818.toInt())
            treePane(g, layout.leftInner, Rect(layout.left.x, split.y, layout.left.right - 1, split.bottom))
            rightPane(g, layout.rightInner, layout.right)
        }
    }

    private fun noticeText(): String? {
        val gaps = ArrayList<String>()
        if (!d.known("sacks")) gaps += "Sacks unknown: open your sacks once"
        if (d.owned.known["storage"] == false) gaps += "Storage not seen yet"
        if (d.owned.known["island"] == false) gaps += "No island chests remembered"
        return if (gaps.isEmpty()) null else "Counts may be low · " + gaps.joinToString(" · ")
    }

    private fun intersect(a: Rect, b: Rect) = Rect(max(a.x, b.x), max(a.y, b.y), min(a.right, b.right), min(a.bottom, b.bottom).coerceAtLeast(max(a.y, b.y)))

    private fun visible(vis: IntArray) = vis[2] > vis[0] && vis[3] > vis[1]

    // ---------------------------------------------------------------- goal bar

    private fun goalBar(g: GuiGraphicsExtractor, bar: Rect) {
        val id = m.goal
        g.fill(bar.x, bar.y, bar.right, bar.bottom, 0xFF1B1B1B.toInt())
        g.fill(bar.x, bar.bottom - 1, bar.right, bar.bottom, ForgeColors.EDGE)
        val vis = c.clip(g, bar)
        if (!visible(vis)) { c.endClip(g); return }
        ui.itemIcon(g, id, bar.x + 20, bar.y + 10, 42)
        val root = m.root
        val lock = root.recipe?.lock
        val btnLabel = "Change goal"
        val btnW = c.width(btnLabel, ui.em(12)) + 24
        val btnX1 = bar.right - 20
        c.button(g, btnX1, bar.y + 17, 28, SectionAction(btnLabel) { s.picking = true; s.preview = id; s.cat = d.cats.categoryOf(id) ?: "all"; s.recipeScroll.pos = 0f; ForgeTab.focusRequested = true }, vis, 12, 12)
        var statsRight = btnX1 - btnW - 12
        if (!compact) {
            val ready = root.times == 1L && ForgeEngine.readyTimes(root) == 1L
            val t = m.time
            val b = m.best
            if (ready && lock == null) {
                val n = root.recipe!!.inputs.count { it.first != ForgeEngine.COINS }
                val best = ui.bestDur(root.recipe.baseSeconds, 4)
                statsRight = okStat(g, statsRight, bar, vis, "Ready to forge", "all $n inputs owned · ${ui.dur(root.recipe.baseSeconds)}" + (best?.let { " · $it at QF 20" } ?: ""))
            } else {
                val leftMat = m.gather.count { it.top.missing > 0 }
                statsRight = stat(g, statsRight, bar, vis, "$leftMat", "of ${m.gather.size} materials missing", null) - 18
                val timeValue = if (t.processes > 0) ForgeFormat.duration(t.bound, 2) else "–"
                val label = "at least, on ${ForgeEngine.SLOTS} slots" + if (d.qf < ForgeEngine.QF_MAX && t.processes > 0) " · ${ForgeFormat.duration(b.bound, 2)} at QF 20" else ""
                val tip = arrayListOf("§fForge time left", "§7In sequence §f${ForgeFormat.duration(t.serial, 3)}", "§7Longest chain §f${ForgeFormat.duration(t.chain, 3)}",
                    "§7On ${ForgeEngine.SLOTS} slots §fat least ${ForgeFormat.duration(t.bound, 3)}")
                if (d.qf < ForgeEngine.QF_MAX) tip += "§8With Quick Forge 20: ${ForgeFormat.duration(b.bound, 3)} on ${ForgeEngine.SLOTS} slots, chain ${ForgeFormat.duration(b.chain, 3)}"
                tip += "§8If every slot is refilled as soon as it finishes"
                statsRight = stat(g, statsRight, bar, vis, timeValue, label, tip) - 18
                statsRight = stat(g, statsRight, bar, vis, ui.num(t.processes), "forges left of ${ui.num(m.totalProcesses)}", null)
            }
        }
        val nameX = bar.x + 74
        val nameRight = statsRight - 12
        val category = d.cats.categoryOf(id)
        val eyebrowTop = bar.y + if (lock != null) 7 else 13
        var x = c.tracked(g, "GOAL" + (category?.let { " · ${it.uppercase()}" } ?: ""), nameX, eyebrowTop, eyebrowTop + 15, 9, ForgeColors.DIM)
        if (lock != null) {
            x = c.tracked(g, " · ", x, eyebrowTop, eyebrowTop + 15, 9, ForgeColors.DIM)
            c.icon(g, "lock", x + 3, eyebrowTop + 3, 9, ForgeColors.MISS)
            c.tracked(g, "LOCKED", x + 14, eyebrowTop, eyebrowTop + 15, 9, ForgeColors.MISS)
        }
        c.text(g, c.fit(ui.name(id), nameRight - nameX, ui.em(18)), nameX, eyebrowTop + 15, eyebrowTop + 37, ui.color(id), ui.em(18), false)
        if (lock != null) c.text(g, c.fit("$lock · plan anyway, forge later", nameRight - nameX, ui.em(10)), nameX, eyebrowTop + 37, eyebrowTop + 52, ForgeColors.MISS, ui.em(10), false)
        c.endClip(g)
    }

    /** One `.stat`: value (17 px) over a 9 px label, right-aligned at [right]; returns the left edge. */
    private fun stat(g: GuiGraphicsExtractor, right: Int, bar: Rect, vis: IntArray, value: String, label: String, tip: List<String>?): Int {
        val w = max(c.width(value, ui.em(17)), c.width(label, ui.em(9)))
        val r = Rect(right - w, bar.y + 14, right, bar.y + 48)
        c.text(g, value, right - c.width(value, ui.em(17)), bar.y + 15, bar.y + 36, ForgeColors.TEXT, ui.em(17), false)
        c.text(g, label, right - c.width(label, ui.em(9)), bar.y + 36, bar.y + 48, 0xFF888888.toInt(), ui.em(9), false)
        if (tip != null && c.hovered(r, vis)) c.tip(r, tip)
        return r.x
    }

    /** `.stat.ok`: green check, 15 px title and a 9 px line; returns the left edge. */
    private fun okStat(g: GuiGraphicsExtractor, right: Int, bar: Rect, vis: IntArray, title: String, line: String): Int {
        val w = max(c.width(title, ui.em(15)), c.width(line, ui.em(9)))
        val left = right - w - 26
        c.icon(g, "check", left, bar.y + 22, 18, ForgeColors.OK)
        c.text(g, title, left + 26, bar.y + 15, bar.y + 34, ForgeColors.OK, ui.em(15), false)
        c.text(g, line, left + 26, bar.y + 34, bar.y + 46, 0xFF888888.toInt(), ui.em(9), false)
        return left
    }

    // ---------------------------------------------------------------- tree

    private fun isOpen(n: ForgeNode) = s.open[n.key] ?: (s.allOpen || n.depth == 0)

    private fun flatten(n: ForgeNode, out: ArrayList<ForgeNode>) {
        out += n
        if (n.children.isNotEmpty() && isOpen(n)) for (ch in n.children) flatten(ch, out)
    }

    /** Draws the tree pane inside [inner]; returns its content height (header included) for the stacked layout. */
    private fun treePane(g: GuiGraphicsExtractor, inner: Rect, view: Rect): Int {
        val rows = ArrayList<ForgeNode>().also { flatten(m.root, it) }
        val made = m.agg.filter { it.times > 0 }
        val headerRect = intersect(Rect(inner.x - ForgeLayout.LEFT_PAD_X, inner.y, inner.right + ForgeLayout.LEFT_PAD_RIGHT, inner.y + ForgeLayout.TREE_TOP), view)
        var vis = c.clip(g, headerRect)
        if (visible(vis)) {
            val mid = inner.y + ForgeLayout.PANE_HEADER
            var x = c.tracked(g, "TREE", inner.x, inner.y, mid, 9, ForgeColors.DIM) + 8
            val forgeSteps = made.count { it.kind == StepKind.FORGE }
            val craftSteps = made.count { it.kind == StepKind.CRAFT }
            if (m.marks.isNotEmpty()) {
                c.icon(g, "ct_edit", x, (inner.y + mid) / 2 - 4, 8, ForgeColors.MARK)
                x += 11
                val marked = "${m.marks.size} marked by you"
                c.text(g, marked, x, inner.y, mid, ForgeColors.MARK, ui.em(10), false)
                x += c.width(marked, ui.em(10))
                // Trailing spaces have no width in the atlas: a separator is padded by hand.
                val dot = { c.text(g, "·", x + 4, inner.y, mid, ForgeColors.DIM, ui.em(10), false); x += 8 + c.width("·", ui.em(10)) }
                dot()
                val clear = "Clear all"
                val cw = c.width(clear, ui.em(10))
                c.text(g, clear, x, inner.y, mid, ForgeColors.LINK, ui.em(10), false)
                c.region(Rect(x, inner.y, x + cw, mid), vis) { MarkEditor.cancel(); Forge.clearMarks(m.goal) }
                x += cw
                dot()
            }
            c.text(g, "$forgeSteps forge + $craftSteps craft steps left", x, inner.y, mid, ForgeColors.DIM, ui.em(10), false)
            var tx = inner.right
            for ((label, action) in listOf("Collapse" to { s.allOpen = false; s.open.clear() }, "Expand all" to { s.allOpen = true; s.open.clear() })) {
                val w = c.width(label, ui.em(10))
                tx -= w
                val r = Rect(tx, inner.y, tx + w, mid)
                c.text(g, label, tx, inner.y, mid, ForgeColors.LINK, ui.em(10), false)
                c.region(r, vis, action)
                tx -= 10
            }
            val cols = ForgeLayout.treeHeader(inner)
            c.text(g, "Item", inner.x + 4, mid, mid + ForgeLayout.COLS, ForgeColors.FAINT, ui.em(9), false)
            for ((label, r) in listOf("Need" to cols.need, "Have" to cols.have, "Missing" to cols.miss)) {
                c.text(g, label, r.right - c.width(label, ui.em(9)), r.y, r.bottom, ForgeColors.FAINT, ui.em(9), false)
            }
            g.fill(inner.x, inner.y + ForgeLayout.TREE_TOP - 1, inner.right, inner.y + ForgeLayout.TREE_TOP, 0xFF262626.toInt())
        }
        c.endClip(g)
        val area = Rect(inner.x, inner.y + ForgeLayout.TREE_TOP, inner.right, inner.bottom)
        val scrollPos = if (compact) 0 else {
            s.treeScroll.content = rows.size * ForgeLayout.TREE_ROW
            s.treeScroll.view = area.height
            s.treeScroll.clamp()
            s.treeScroll.pos.toInt()
        }
        vis = c.clip(g, intersect(area, view))
        if (visible(vis)) for ((i, n) in rows.withIndex()) {
            val row = ForgeLayout.treeRow(inner, i, scrollPos)
            if (row.bottom <= vis[1] || row.y >= vis[3]) continue
            treeRow(g, n, row, vis)
        }
        c.endClip(g)
        if (!compact) c.scrollbar(g, s.treeScroll, area.x, max(area.y, view.y), area.right, max(area.y, min(area.bottom, view.bottom)))
        return ForgeLayout.TREE_TOP + rows.size * ForgeLayout.TREE_ROW
    }

    private fun treeRow(g: GuiGraphicsExtractor, n: ForgeNode, row: Rect, vis: IntArray) {
        val selected = s.sel == n.id
        val hover = c.hovered(row, vis)
        val mark = m.marks[n.id] ?: 0L
        if (selected) {
            c.panel(g, row.x, row.y, row.right, row.bottom, ForgeColors.SEL_BG, ForgeColors.SEL_EDGE, SoulPanel.SMALL)
        } else if (hover) c.rrect(g, row.x, row.y, row.right, row.bottom, ForgeColors.ROW_HOVER, SoulRenderPipelines.ROUND_SMALL)
        if (mark > 0 && n.depth > 0) markTint(g, row)
        c.region(row, vis) { s.select(n.id) }
        val cells = ForgeLayout.treeCells(row, n.depth)
        val step = m.byId[n.id]
        val covered = n.missing == 0L
        val mid = row.y + ForgeLayout.TREE_ROW / 2
        if (n.children.isNotEmpty()) {
            val open = isOpen(n)
            val cx = cells.caret.x + 5f
            val cy = mid.toFloat()
            if (open) c.polygon(g, floatArrayOf(cx - 4f, cy - 2.5f, cx + 4f, cy - 2.5f, cx, cy + 2.5f), 0xFF888888.toInt())
            else c.polygon(g, floatArrayOf(cx - 2f, cy - 4f, cx + 3f, cy, cx - 2f, cy + 4f), 0xFF888888.toInt())
            c.region(cells.caret, vis) { s.open[n.key] = !open }
        } else c.rrect(g, cells.caret.x + 3, mid - 2, cells.caret.x + 7, mid + 2, 0xFF3A3A3A.toInt(), SoulRenderPipelines.ROUND_PILL)
        ui.itemIcon(g, n.id, cells.icon.x, cells.icon.y, 20)
        val nameEnd = markControl(g, n, step, mark, row, cells.nameX, cells.nameRight, vis, hover) - 6
        val nameColor = if (covered) ForgeColors.withAlpha(ui.color(n.id), 0xB3) else ui.color(n.id)
        c.text(g, c.fit(ui.name(n.id), nameEnd - cells.nameX, ui.em(12)), cells.nameX, row.y + 3, row.y + 17, nameColor, ui.em(12), false)
        val chip = listOf(Run("", 0, chip = n.kind.name.lowercase()))
        val kind = if (mark > 0 && step != null && n.depth > 0) chip + markRuns(n, step, mark).let { full ->
                if (ui.runsWidth(chip + full, ui.em(9)) <= cells.nameRight - cells.nameX) full else markRuns(n, step, mark, short = true) }
            else if (covered && n.kind != StepKind.BASE && n.kind != StepKind.COINS && n.depth > 0) chip + Run("covered, nothing to make", ForgeColors.DIM)
            else ui.kindRuns(n, step)
        val textRight = cells.nameRight
        val undoable = mark > 0 && step != null && step.need == 1L && n.depth > 0
        val undo = " Undo"
        val undoW = if (undoable) c.width(undo, ui.em(9)) else 0
        // Undo outranks the "parts below" note when the line is short.
        val line = if (undoable && kind.last().text == BELOW && ui.runsWidth(kind, ui.em(9)) + undoW > textRight - cells.nameX) kind.dropLast(1) else kind
        val end = ui.runs(g, cells.nameX, row.y + 17, row.y + 29, textRight, line, ui.em(9))
        if (undoable && end + undoW <= textRight) {
            c.text(g, undo, end, row.y + 17, row.y + 29, ForgeColors.LINK, ui.em(9), false)
            c.region(Rect(end + 3, row.y + 17, end + undoW, row.y + 29), vis) { MarkEditor.set(m, n.id, 0) }
        }
        val col = cells.columns
        val need = ui.amt(n.need)
        c.text(g, need, col.need.right - c.width(need, ui.em(12)), row.y, row.bottom, ForgeColors.TEXT, ui.em(12), false)
        haveCell(g, col.have.right, row.y + 4, row.y + 19, n.found, n.marked, 12, ForgeColors.TEXT)
        ui.haveBar(g, Rect(col.have.x, row.y + 23, col.have.right, row.y + 26), n.id, n.found, n.marked, n.need)
        val haveRect = Rect(col.have.x, row.y + 2, col.have.right, row.bottom - 2)
        if (c.hovered(haveRect, vis)) c.tip(haveRect, ui.breakdown(n.id, n.found, n.need, n.marked))
        ui.missingCell(g, col.miss.right, row.y, row.bottom, n, vis)
    }

    /** `.tr.marked`: teal fading out to the right by 60 % of the row, as slices of the row's rounded shape. */
    private fun markTint(g: GuiGraphicsExtractor, row: Rect) {
        val steps = 12
        val span = row.width * 0.6f
        for (i in 0 until steps) {
            val x0 = row.x + (span * i / steps).toInt()
            val x1 = row.x + (span * (i + 1) / steps).toInt()
            val alpha = (0x1A * (steps - i - 0.5f) / steps).toInt()
            if (x1 > x0 && alpha > 0) c.slice(g, row, SoulPanel.SMALL, Rect(x0, row.y, x1, row.bottom), ForgeColors.withAlpha(ForgeColors.MARK, alpha))
        }
    }

    /**
     * The kind line of a marked id (mock `subLine`): what is marked, how much of it counts, what is not needed now.
     * [short] words it tighter for a narrow tree, keeping every number.
     */
    private fun markRuns(n: ForgeNode, step: ForgeStep, mark: Long, short: Boolean = false): List<Run> {
        val idle = mark - step.marked
        val rest = if (idle > 0) listOf(Run(" · ${ui.amt(idle)} not needed" + if (short) "" else " now", ForgeColors.DIM)) else emptyList()
        if (step.need == 1L && step.found == 0L) {
            val below = if (n.recipe != null) listOf(Run(BELOW, ForgeColors.DIM)) else emptyList()
            return listOf(Run("marked done by you", ForgeColors.MARK, icon = "ct_edit")) + below
        }
        if (step.found > 0) return listOf(Run((if (short) "found " else "Soul found ") + "${ui.amt(step.found)} · ", ForgeColors.DIM),
            Run("${ui.amt(step.marked)} of " + if (short) "${ui.amt(mark)} used" else "your ${ui.amt(mark)} marked used", ForgeColors.MARK, icon = "ct_edit")) + rest
        return listOf(Run("${ui.amt(mark)} of ${ui.amt(step.need)} marked" + if (short) "" else " done by you", ForgeColors.MARK, icon = "ct_edit")) + rest
    }

    /** Have: Soul's own count, then the marked part as a teal `+N` with the pencil (mock `haveCell`); right-aligned at [right]. */
    private fun haveCell(g: GuiGraphicsExtractor, right: Int, top: Int, bottom: Int, found: Long, marked: Long, size: Int, color: Int) {
        val a = if (found > 0) ui.amt(found) else "0"
        val b = if (marked > 0) " +${ui.amt(marked)}" else ""
        val wa = c.width(a, ui.em(size))
        val wb = if (marked > 0) c.width(b, ui.em(size)) + 10 else 0
        val x = right - wa - wb
        c.text(g, a, x, top, bottom, if (found > 0) color else ForgeColors.DIM, ui.em(size), false)
        if (marked <= 0) return
        c.text(g, b, x + wa, top, bottom, ForgeColors.MARK, ui.em(size), false)
        c.icon(g, "ct_edit", right - 8, (top + bottom) / 2 - 4, 8, ForgeColors.MARK)
    }

    /**
     * The mark control at the right of a tree row's name line (approved mock `forge-planner`, design A: `.ctl` in
     * `.nm`, so the sub-line below keeps the full width), on hover and always while [mark] is set or being typed: a
     * pill "I have this" / "Marked done" for an id the goal needs once, else "done [stepper] / N  all", N = the id's
     * whole need in the goal (every row of the id shows the same counter). Its regions are registered after the
     * row's, so a click here never also selects the row. On a tree too narrow to keep [MIN_NAME] px of the name
     * ([left] = the name's x), the marked pill shows only its pencil and the stepper drops "done". Returns its left
     * edge ([right] when nothing is drawn).
     */
    private fun markControl(g: GuiGraphicsExtractor, n: ForgeNode, step: ForgeStep?, mark: Long, row: Rect, left: Int, right: Int, vis: IntArray, hover: Boolean): Int {
        if (step == null || n.depth == 0 || n.kind == StepKind.COINS) return right
        val editing = s.markEdit == n.id
        if (mark <= 0 && step.missing <= 0 && !editing) return right
        if (!hover && mark <= 0 && !editing) return right
        val mid = row.y + 10
        val size = ui.em(9)
        if (step.need == 1L) {
            val marked = mark > 0
            val full = if (marked) "Marked done" else "I have this"
            val label = if (marked && right - left - (c.width(full, size) + 28) < MIN_NAME) "" else full
            val w = if (label.isEmpty()) 24 else c.width(label, size) + 16 + 12
            val r = Rect(right - w, mid - 7, right, mid + 7)
            val over = c.hovered(r, vis)
            if (marked) c.panel(g, r.x, r.y, r.right, r.bottom, ForgeColors.MARK_BG, ForgeColors.MARK_EDGE, SoulPanel.PILL)
            else c.panel(g, r.x, r.y, r.right, r.bottom, if (over) ForgeColors.ROW_HOVER2 else 0, if (over) 0xFF555555.toInt() else 0xFF3A3A3A.toInt(), SoulPanel.PILL)
            if (marked) c.icon(g, "ct_edit", r.x + 8, mid - 4, 8, ForgeColors.MARK)
            else c.panel(g, r.x + 8, mid - 4, r.x + 16, mid + 4, 0, if (over) 0xFFDDDDDD.toInt() else 0xFF999999.toInt(), 1.5f)
            c.text(g, label, r.x + 20, r.y, r.bottom, if (marked) ForgeColors.MARK else if (over) 0xFFDDDDDD.toInt() else 0xFFBBBBBB.toInt(), size, false)
            c.region(r, vis) { MarkEditor.set(m, n.id, if (marked) 0 else 1) }
            if (over) c.tip(r, if (marked) listOf("§fMarked done by you", "§7Counts as owned in this plan,", "§7with everything it is made from.", "§8Click to undo")
                else listOf("§fMark as done", "§7You have it somewhere Soul", "§7can't see (on a drill, a friend's forge…)."))
            return r.x
        }
        val total = step.need
        val all = "all"
        val allW = c.width(all, size)
        val allRect = Rect(right - allW, mid - 7, right, mid + 7)
        c.text(g, all, allRect.x, allRect.y, allRect.bottom, ForgeColors.LINK, size, false)
        c.region(allRect, vis) { MarkEditor.set(m, n.id, total) }
        val of = "/ ${ui.amt(total)}"
        val ofW = c.width(of, size)
        var x = allRect.x - 5 - ofW
        c.text(g, of, x, mid - 7, mid + 7, ForgeColors.DIM, size, false)
        val box = Rect(x - 4 - ForgeLayout.STEPPER_W, mid - 7, x - 4, mid + 7)
        stepper(g, n.id, box, if (editing) null else mark, vis)
        val done = "done"
        val doneW = c.width(done, size)
        if (box.x - 4 - doneW - left < MIN_NAME) return box.x
        x = box.x - 4 - doneW
        c.text(g, done, x, mid - 7, mid + 7, ForgeColors.MARK, size, false)
        return x
    }

    /**
     * The kit's `.s-step` (mock `stepper`): the number (click to type it), arrows on the right for one more / one
     * less. [value] null = being typed ([ForgeSession.markField]); the wheel steps it only while typing, so scrolling
     * the tree never changes a mark.
     */
    private fun stepper(g: GuiGraphicsExtractor, id: String, r: Rect, value: Long?, vis: IntArray) {
        val over = c.hovered(r, vis)
        val editing = value == null
        c.panel(g, r.x, r.y, r.right, r.bottom, 0xE0242424.toInt(), if (editing) 0xFF3B82F6.toInt() else if (over) 0xFF444444.toInt() else 0xFF333333.toInt(), SoulPanel.SMALL)
        val size = ui.em(10)
        val numRight = r.right - 12
        val text = value?.let { ForgeFormat.number(it) } ?: s.markField.text
        val tw = c.width(text, size)
        val tx = r.x + (numRight - r.x - tw) / 2 + 1
        if (editing) {
            val f = s.markField
            if (f.anchor != f.cursor && text.isNotEmpty()) g.fill(tx - 1, r.y + 3, tx + tw + 1, r.bottom - 3, 0x663B82F6)
            if ((System.currentTimeMillis() / 500) % 2 == 0L) {
                val cx = tx + c.width(text.substring(0, f.cursor.coerceAtMost(text.length)), size)
                g.fill(cx, r.y + 3, cx + 1, r.bottom - 3, ForgeColors.TEXT)
            }
            s.markRect = r
            c.wheel(r, vis) { d -> MarkEditor.step(m, id, d) }
        }
        c.text(g, text, tx, r.y, r.bottom, ForgeColors.TEXT, size, false)
        val ax = r.right - 7f
        val half = r.height / 2
        val upOver = c.hovered(Rect(r.right - 12, r.y, r.right, r.y + half), vis)
        val downOver = c.hovered(Rect(r.right - 12, r.y + half, r.right, r.bottom), vis)
        val arrow = { on: Boolean -> if (on) ForgeColors.TEXT else if (over) 0xFF888888.toInt() else 0xFF5C5C5C.toInt() }
        c.polygon(g, floatArrayOf(ax - 2.5f, r.y + half - 2f, ax + 2.5f, r.y + half - 2f, ax, r.y + half - 5f), arrow(upOver))
        c.polygon(g, floatArrayOf(ax - 2.5f, r.y + half + 2f, ax + 2.5f, r.y + half + 2f, ax, r.y + half + 5f), arrow(downOver))
        if (!editing) c.region(Rect(r.x, r.y, numRight, r.bottom), vis) { MarkEditor.begin(m, id) }
        c.region(Rect(numRight, r.y, r.right, r.y + half), vis) { MarkEditor.step(m, id, 1) }
        c.region(Rect(numRight, r.y + half, r.right, r.bottom), vis) { MarkEditor.step(m, id, -1) }
        if (over && !editing) c.tip(r, listOf("§fMark some as done", "§7For parts Soul can't see: on a drill,", "§7in a friend's forge, on another profile.",
            "§7Click the number to type it, arrows step it.", "§8Counts as owned in this plan"))
    }

    // ---------------------------------------------------------------- right column

    /** Draws the right column inside [inner] (details of a material, else the tabs); returns its content height. */
    private fun rightPane(g: GuiGraphicsExtractor, inner: Rect, view: Rect): Int {
        val sel = s.sel?.takeIf { m.byId.containsKey(it) || d.owned.have(it) > 0 }
        if (sel == null && s.sel != null) s.sel = null
        if (sel != null) return detailPane(g, inner, view, sel)
        val seg = ForgeLayout.segmented(inner)
        val segVis = c.clip(g, intersect(seg, view))
        if (visible(segVis)) {
            val now = m.plan.forge.size + m.plan.craft.size
            val gather = m.gather.count { it.top.missing > 0 }
            c.panel(g, seg.x, seg.y, seg.right, seg.bottom, 0xFF1D1D1D.toInt(), 0xFF333333.toInt(), SoulPanel.SMALL)
            val half = (seg.width - 8) / 2
            val segment = SoulPanel.nested(SoulPanel.SMALL, 3f, SoulPanel.SMALL)
            for ((i, tab) in listOf("now" to "Right now $now", "gather" to "Still to gather $gather").withIndex()) {
                val bx = seg.x + 3 + i * (half + 2)
                val r = Rect(bx, seg.y + 3, bx + half, seg.bottom - 3)
                val on = (s.tab == "gather") == (i == 1)
                val hover = c.hovered(r, segVis)
                if (on) {
                    c.panel(g, r.x, r.y, r.right, r.bottom, ForgeColors.SEL_BG, ForgeColors.SEL_EDGE, segment)
                } else if (hover) c.panel(g, r.x, r.y, r.right, r.bottom, 0xFF252525.toInt(), 0, segment)
                val count = tab.second.substringAfterLast(' ')
                val label = tab.second.removeSuffix(" $count")
                val lw = c.width(label, ui.em(11))
                val cw = c.width(count, ui.em(10))
                val x = r.x + (r.width - lw - 4 - cw) / 2
                c.text(g, label, x, r.y, r.bottom, if (on || hover) ForgeColors.TEXT else 0xFF999999.toInt(), ui.em(11), false)
                c.text(g, count, x + lw + 4, r.y, r.bottom, 0xFF9DB4D1.toInt(), ui.em(10), false)
                c.region(r, segVis) { s.tab = tab.first; s.select(null); s.sideScroll.pos = 0f }
            }
        }
        c.endClip(g)
        val scroll = ForgeLayout.sideScroll(inner)
        val contentRight = scroll.right - ForgeLayout.SCROLL_PAD
        val pos = if (compact) 0 else s.sideScroll.pos.toInt()
        val vis = c.clip(g, intersect(scroll, view))
        var h = 0
        if (visible(vis)) h = if (s.tab == "gather") gatherPane(g, scroll.x, scroll.y - pos, contentRight, vis) else nowPane(g, scroll.x, scroll.y - pos, contentRight, vis)
        c.endClip(g)
        if (!compact) {
            s.sideScroll.content = h + 8
            s.sideScroll.view = scroll.height
            s.sideScroll.clamp()
            c.scrollbar(g, s.sideScroll, scroll.x, max(scroll.y, view.y), scroll.right, max(max(scroll.y, view.y), min(scroll.bottom, view.bottom)))
        }
        return ForgeLayout.SEG + ForgeLayout.SEG_GAP + h + 8
    }

    private fun sectionHeader(g: GuiGraphicsExtractor, x: Int, right: Int, y: Int, first: Boolean, label: String, small: String): Int {
        val top = y + if (first) 2 else 12
        c.tracked(g, label, x + 2, top, top + 15, 9, 0xFF999999.toInt())
        c.text(g, small, right - 2 - c.width(small, ui.em(9)), top, top + 15, ForgeColors.FAINT, ui.em(9), false)
        return if (first) ForgeLayout.SEC_FIRST else ForgeLayout.SEC_NEXT
    }

    private fun row(g: GuiGraphicsExtractor, r: Rect, vis: IntArray, id: String) {
        val hover = c.hovered(r, vis)
        if (hover) c.rrect(g, r.x, r.y, r.right, r.bottom, ForgeColors.ROW_HOVER2, SoulRenderPipelines.ROUND_SMALL)
        c.region(r, vis) { s.select(id) }
    }

    private fun dashed(g: GuiGraphicsExtractor, r: Rect, color: Int) {
        var x = r.x
        while (x < r.right) { val e = min(x + 3, r.right); g.fill(x, r.y, e, r.y + 1, color); g.fill(x, r.bottom - 1, e, r.bottom, color); x += 6 }
        var y = r.y
        while (y < r.bottom) { val e = min(y + 3, r.bottom); g.fill(r.x, y, r.x + 1, e, color); g.fill(r.right - 1, y, r.right, e, color); y += 6 }
    }

    private fun slotStrip(g: GuiGraphicsExtractor, x: Int, y: Int, vis: IntArray) {
        class Cell(val kind: String, val id: String?, val sub: String, val tip: List<String>, val key: String? = null)
        val cells = ArrayList<Cell>()
        val pct = Math.round(d.qf * 100)
        val now = System.currentTimeMillis()
        for (b in d.busy) {
            val left = b.secondsLeft(now)
            // The end moment is stored; only the countdown changes, so the tooltip is keyed by the slot, not its text.
            val tip = arrayListOf("§f${ui.name(b.outputId)}", "§7Running · §a${if (b.approx) "~" else ""}${ForgeFormat.duration(left, 3)} left")
            if (b.approx) tip += "§8Estimated from your SkyBlock profile${if (d.qfInfo.known) " at Quick Forge $pct%" else ""}. Open The Forge to confirm."
            cells += Cell("busy", b.outputId, (if (b.approx) "~" else "") + ForgeFormat.duration(left, 2), tip, "forge-slot:${b.slot}:${b.outputId}")
        }
        for (dn in d.done) cells += Cell("done", dn.outputId, "ready", listOf("§f${ui.name(dn.outputId)}", "§aReady to collect", "§8Claim it in The Forge."), "forge-slot:${dn.slot}:${dn.outputId}:done")
        for (u in d.slots.filterIsInstance<Forge.Unknown>()) cells += Cell("unknown", null, "?", listOf("§fSlot not read", "§7Open The Forge to refresh"))
        for (id in m.plan.slots) {
            val base = m.byId[id]?.recipe?.baseSeconds ?: 0
            cells += Cell("plan", id, ui.dur(base).split(' ').take(2).joinToString(" "), listOf("§f${ui.name(id)}", "§aReady to start", "§7${ui.dur(base)} at Quick Forge $pct%"))
        }
        while (cells.size < ForgeEngine.SLOTS) cells += Cell("idle", null, "idle", emptyList())
        for ((i, cell) in cells.take(ForgeEngine.SLOTS).withIndex()) {
            val r = ForgeLayout.slot(x, y, i)
            val (edge, fill, text) = if (cell.kind == "busy") Triple(0xFF5A3F2C.toInt(), 0xFF2A2019.toInt(), 0xFFE8A882.toInt())
                else if (cell.kind == "done") Triple(ForgeColors.PILL_EDGE, ForgeColors.PILL_BG, ForgeColors.OK)
                else if (cell.kind == "plan") Triple(ForgeColors.SEL_EDGE, ForgeColors.SEL_BG, 0xFFB9D5F8.toInt())
                else Triple(0xFF303030.toInt(), 0, 0xFF888888.toInt())
            if (cell.kind == "idle" || cell.kind == "unknown") dashed(g, r, edge)
            else {
                c.panel(g, r.x, r.y, r.right, r.bottom, fill, edge, SoulPanel.SMALL)
            }
            if (cell.id != null) {
                ui.itemIcon(g, cell.id, r.x + 12, r.y + 5, 20)
                c.text(g, c.fit(cell.sub, r.width - 2, ui.em(8)), r.x + (r.width - c.width(c.fit(cell.sub, r.width - 2, ui.em(8)), ui.em(8))) / 2, r.y + 27, r.y + 39, text, ui.em(8), false)
            } else if (cell.kind == "unknown") c.text(g, "?", r.x + (r.width - c.width("?", ui.em(13))) / 2, r.y, r.bottom, text, ui.em(13), false)
            else c.text(g, "idle", r.x + (r.width - c.width("idle", ui.em(8))) / 2, r.y, r.bottom, text, ui.em(8), false)
            if (cell.tip.isNotEmpty() && c.hovered(r, vis)) c.tip(r, cell.tip, cell.key)
        }
    }

    /** Right now; returns its content height. */
    private fun nowPane(g: GuiGraphicsExtractor, x: Int, top: Int, right: Int, vis: IntArray): Int {
        val p = m.plan
        val root = m.root
        val rootReady = root.times == 1L && ForgeEngine.readyTimes(root) == 1L
        var y = top
        if (rootReady) {
            val r = Rect(x, y, right, y + ForgeLayout.READY_CARD)
            c.panel(g, r.x, r.y, r.right, r.bottom, ForgeColors.PILL_BG, ForgeColors.PILL_EDGE, SoulPanel.MEDIUM)
            c.icon(g, "check", r.x + 12, r.y + 24, 18, ForgeColors.OK)
            c.text(g, "Everything is here.", r.x + 40, r.y + 14, r.y + 32, 0xFFCFE9D4.toInt(), ui.em(13), false)
            val base = root.recipe?.baseSeconds ?: 0
            ui.runs(g, r.x + 40, r.y + 34, r.y + 50, r.right - 12, listOf(Run("Forge ${ui.name(m.goal)} at The Forge: ", 0xFF9BC4A4.toInt())) + ui.durRuns(base, 4, 0xFF9BC4A4.toInt()), ui.em(10))
            y += ForgeLayout.READY_CARD + ForgeLayout.READY_GAP
        }
        val running = (if (d.busy.isNotEmpty()) "${d.busy.size} running · " else "") + (if (d.done.isNotEmpty()) "${d.done.size} ready · " else "")
        y += sectionHeader(g, x, right, y, true, "FORGE NOW", "$running${d.free} of ${ForgeEngine.SLOTS} slots free")
        slotStrip(g, x, y, vis)
        y += ForgeLayout.SLOT_ROW
        for (a in p.forge) {
            val fetch = a.step.recipe?.let { ui.fetchText(it, max(1, a.now)) }.orEmpty()
            val h = if (fetch.isEmpty()) ForgeLayout.P_ROW else ForgeLayout.P_ROW_FETCH
            val r = Rect(x, y, right, y + h)
            if (r.bottom > vis[1] && r.y < vis[3]) {
                row(g, r, vis, a.step.id)
                val base = a.step.recipe?.baseSeconds ?: 0
                val sub = if (a.now > 0) "Start ${a.now} now" + if (a.step.ready > a.now) " · ${a.step.ready - a.now} more when a slot frees" else "" else "${a.step.ready} ready · no free slot"
                val strong = if (a.now > 0) "×${a.now}" else "–"
                val left = "${ui.num(a.step.times)} left"
                prowSides(g, r, a.step.id, strong, a.now > 0, left)
                val textRight = r.right - 9 - 50 - 9 - max(c.width(strong, ui.em(14)), 0) - 9
                c.text(g, c.fit(ui.name(a.step.id), textRight - (r.x + 38), ui.em(12)), r.x + 38, r.y + 6, r.y + 25, ui.color(a.step.id), ui.em(12), false)
                ui.runs(g, r.x + 38, r.y + 27, r.y + 42, textRight, listOf(Run("", 0, chip = "forge")) + ui.durRuns(base, 2, ForgeColors.SUB) + Run(" · $sub", ForgeColors.DIM), ui.em(9))
                if (fetch.isNotEmpty()) c.text(g, c.fit("Fetch first: $fetch", textRight - (r.x + 38), ui.em(9)), r.x + 38, r.y + 44, r.y + 59, ForgeColors.AMBER, ui.em(9), false)
            }
            y += h + ForgeLayout.ROW_GAP
        }
        if (p.forge.isEmpty()) {
            val text = if (p.waiting.isNotEmpty()) "No forge process has all its inputs yet." else "Nothing left to forge."
            c.text(g, text, x + 2, y + 4, y + 19, ForgeColors.DIM, ui.em(10), false)
            y += 23
        }
        if (p.craft.isNotEmpty()) {
            y += sectionHeader(g, x, right, y, false, "CRAFT NOW", "Crafting table or Supercraft")
            for (a in p.craft) {
                val recipe = a.recipe ?: continue
                val fetch = ui.fetchText(recipe, a.ready)
                val h = if (fetch.isEmpty()) ForgeLayout.P_ROW else ForgeLayout.P_ROW_FETCH
                val r = Rect(x, y, right, y + h)
                if (r.bottom > vis[1] && r.y < vis[3]) {
                    row(g, r, vis, a.id)
                    val strong = "×${ui.amt(a.ready)}"
                    val left = "${ui.num(a.times)} left"
                    val btn = SectionAction("Recipe") { Forge.viewRecipe(a.id) }
                    val btnX1 = r.right - 9 - 50 - 9 - c.width(strong, ui.em(14)) - 9
                    val bw = c.width("Recipe", ui.em(11)) + 24
                    val by = r.y + (r.height - 22) / 2
                    c.button(g, btnX1, by, 22, btn, vis, 11, 12)
                    val br = Rect(btnX1 - bw, by, btnX1, by + 22)
                    if (c.hovered(br, vis)) c.tip(br, ui.viewTip(a.id, recipe, a.ready))
                    prowSides(g, r, a.id, strong, true, left)
                    val textRight = btnX1 - bw - 9
                    val sub = (if (recipe.inputs.size == 1) "${ui.num(recipe.inputs[0].second)} ${ui.name(recipe.inputs[0].first)} → 1" else "${recipe.inputs.size} inputs → 1")
                    c.text(g, c.fit(ui.name(a.id), textRight - (r.x + 38), ui.em(12)), r.x + 38, r.y + 6, r.y + 25, ui.color(a.id), ui.em(12), false)
                    ui.runs(g, r.x + 38, r.y + 27, r.y + 42, textRight, listOf(Run("", 0, chip = "craft"), Run(sub, ForgeColors.SUB), Run(" · " + if (a.ready == a.times) "all" else "${ui.num(a.ready)} of ${ui.num(a.times)}", ForgeColors.DIM)), ui.em(9))
                    if (fetch.isNotEmpty()) c.text(g, c.fit("Fetch first: $fetch", textRight - (r.x + 38), ui.em(9)), r.x + 38, r.y + 44, r.y + 59, ForgeColors.AMBER, ui.em(9), false)
                }
                y += h + ForgeLayout.ROW_GAP
            }
        }
        val waiting = p.waiting.filter { !(it.step.kind == StepKind.FORGE && it.step.ready > 0) }
        if (waiting.isNotEmpty()) {
            y += sectionHeader(g, x, right, y, false, "WAITING FOR MATERIALS", "${waiting.size} steps")
            for (w in waiting.take(40)) {
                val r = Rect(x, y, right, y + ForgeLayout.W_ROW)
                if (r.bottom > vis[1] && r.y < vis[3]) {
                    row(g, r, vis, w.step.id)
                    ui.itemIcon(g, w.step.id, r.x + 9, r.y + 12, 20)
                    val strong = "×${ui.amt(w.step.times - w.step.ready)}"
                    c.text(g, strong, r.right - 9 - c.width(strong, ui.em(12)), r.y, r.bottom, ForgeColors.DIM, ui.em(12), false)
                    val textRight = r.right - 9 - c.width(strong, ui.em(12)) - 9
                    c.text(g, c.fit(ui.name(w.step.id), textRight - (r.x + 38), ui.em(12)), r.x + 38, r.y + 4, r.y + 23, ui.color(w.step.id), ui.em(12), false)
                    val sub = if (w.locked) listOf(Run(w.step.recipe?.lock.orEmpty(), ForgeColors.MISS, icon = "lock"))
                        else if (w.block != null) listOf(Run("needs ${ui.name(w.block.id)}", ForgeColors.SUB), Run(" · ${ui.amt(w.block.use)} of ${ui.amt(w.block.need)}", ForgeColors.DIM)) else emptyList()
                    ui.runs(g, r.x + 38, r.y + 25, r.y + 40, textRight, sub, ui.em(9))
                }
                y += ForgeLayout.W_ROW + ForgeLayout.ROW_GAP
            }
        }
        return y - top
    }

    /** The right edge of a `.p-row`: ×count and "N left" (9 px, 50 wide). */
    private fun prowSides(g: GuiGraphicsExtractor, r: Rect, id: String, strong: String, active: Boolean, left: String) {
        ui.itemIcon(g, id, r.x + 9, r.y + (r.height - 20) / 2, 20)
        val leftX = r.right - 9 - 50
        c.text(g, left, leftX + 50 - c.width(left, ui.em(9)), r.y, r.bottom, ForgeColors.FAINT, ui.em(9), false)
        c.text(g, strong, leftX - 9 - c.width(strong, ui.em(14)), r.y, r.bottom, if (active) ForgeColors.TEXT else ForgeColors.DIM, ui.em(14), false)
    }

    /**
     * Still to gather (approved mock `forge-planner`, design A); returns its content height. The top row of each
     * material is the form the recipes consume, its bar says "N of M · P%" and the legend above the list says what
     * the bar's colors mean; the lower forms it can be crafted from sit in its fold.
     */
    private fun gatherPane(g: GuiGraphicsExtractor, x: Int, top: Int, right: Int, vis: IntArray): Int {
        val rows = m.gather
        val missing = rows.count { it.top.missing > 0 }
        val headTop = top + 2
        val ex = c.tracked(g, "STILL TO GATHER", x + 2, headTop, headTop + 15, 9, 0xFF999999.toInt())
        c.text(g, c.fit("$missing of ${rows.size} materials missing", right - ex - 10, ui.em(10)), ex + 10, headTop, headTop + 15, ForgeColors.DIM, ui.em(10), false)
        var y = top + ForgeLayout.SEC_FIRST
        y = legend(g, x + 2, y, right - 2, rows)
        val probe = ForgeLayout.gatherCells(Rect(x, y, right, y + ForgeLayout.GATHER_ROW))
        c.text(g, "Material the forge uses", x + 4, y, y + ForgeLayout.COLS, ForgeColors.FAINT, ui.em(9), false)
        for ((label, r) in listOf("Need" to probe.columns.need, "Have" to probe.columns.have, "Missing" to probe.columns.miss)) {
            c.text(g, label, r.right - c.width(label, ui.em(9)), y, y + ForgeLayout.COLS, ForgeColors.FAINT, ui.em(9), false)
        }
        g.fill(x, y + ForgeLayout.COLS - 1, right, y + ForgeLayout.COLS, 0xFF262626.toInt())
        y += ForgeLayout.COLS + 2
        for (row in rows) {
            val a = row.top
            val open = row.forms.isNotEmpty() && s.gatherOpen[a.id] == true
            val r = Rect(x, y, right, y + ForgeLayout.GATHER_ROW)
            y += ForgeLayout.GATHER_PITCH
            if (r.bottom > vis[1] && r.y < vis[3]) gatherRow(g, r, vis, row, open)
            if (!open) continue
            val lineTop = y - 1
            val note = "Missing ${ui.amt(a.missing)} ${ui.name(a.id)}? Craft them from:"
            c.text(g, c.fit(note, right - x - ForgeLayout.FORM_INDENT - 4, ui.em(9)), x + ForgeLayout.FORM_INDENT + 4, y, y + ForgeLayout.FOLD_NOTE, 0xFF888888.toInt(), ui.em(9), false)
            y += ForgeLayout.FOLD_NOTE
            for (f in row.forms) {
                val fr = Rect(x, y, right, y + ForgeLayout.FORM_ROW)
                y += ForgeLayout.FORM_PITCH
                if (fr.bottom > vis[1] && fr.y < vis[3]) formRow(g, fr, vis, f)
            }
            g.fill(x + ForgeLayout.FORM_INDENT - 3, lineTop, x + ForgeLayout.FORM_INDENT - 2, y - 4, 0xFF2E2E2E.toInt())
            y += 4
        }
        return y - top
    }

    /**
     * The bar legend above the list (mock `legend`): "Bar = how much of the need you have, by where it is:" and a
     * swatch per source (in the forge and coins only when a row uses them), then the striped "Marked by you".
     * Wraps at [right]; returns the y below it.
     */
    private fun legend(g: GuiGraphicsExtractor, x0: Int, top: Int, right: Int, rows: List<GatherRow>): Int {
        val size = ui.em(9)
        val line = ForgeLayout.LEGEND_LINE
        val ids = rows.map { it.top.id }
        val used = ids.flatMapTo(HashSet()) { id -> d.owned.bySource(id).map { it.source } }
        val items = ArrayList<Pair<String, Int?>>()
        for (id in listOf("sacks", "storage", "inventory", "island", "forge")) {
            val src = ForgeOwned.source(id) ?: continue
            if (id == "forge" && id !in used) continue
            items += src.label to src.color
        }
        if (ForgeEngine.COINS in ids) items += "Purse and bank" to ForgeOwned.COIN_COLOR
        items += "Marked by you" to null
        var x = x0
        var y = top
        val intro = "Bar = how much of the need you have, by where it is:"
        for (word in c.wrap(intro, right - x0, size)) {
            if (x > x0) { x = x0; y += line }
            c.text(g, word, x, y, y + line, 0xFF888888.toInt(), size, false)
            x += c.width(word, size) + 8
        }
        for ((label, color) in items) {
            val w = 13 + c.width(label, size)
            if (x + w > right && x > x0) { x = x0; y += line }
            val bar = Rect(x, y + line / 2 - 2, x + 10, y + line / 2 + 2)
            if (color != null) c.rrect(g, bar.x, bar.y, bar.right, bar.bottom, color, SoulRenderPipelines.ROUND_PILL) else ui.hatch(g, bar, bar)
            c.text(g, label, x + 13, y, y + line, 0xFF888888.toInt(), size, false)
            x += w + 10
        }
        return y + line + 6
    }

    /**
     * A material's top row: name (+ the fold toggle "make from N lower forms"), its bar with "N of M · P%" beneath,
     * Need / Have / Missing. A row with lower forms folds them on a click; the icon keeps the old action (details).
     */
    private fun gatherRow(g: GuiGraphicsExtractor, r: Rect, vis: IntArray, row: GatherRow, open: Boolean) {
        val a = row.top
        val selected = s.sel == a.id
        val hover = c.hovered(r, vis)
        if (selected) {
            c.panel(g, r.x, r.y, r.right, r.bottom, ForgeColors.SEL_BG, ForgeColors.SEL_EDGE, SoulPanel.SMALL)
        } else if (hover) c.rrect(g, r.x, r.y, r.right, r.bottom, ForgeColors.ROW_HOVER2, SoulRenderPipelines.ROUND_SMALL)
        val foldable = row.forms.isNotEmpty()
        if (foldable) c.region(r, vis) { s.gatherOpen[a.id] = !open } else c.region(r, vis) { s.select(a.id) }
        val cells = ForgeLayout.gatherCells(r)
        if (foldable) c.region(cells.icon, vis) { s.select(a.id) }
        ui.itemIcon(g, a.id, cells.icon.x, cells.icon.y, 20)
        if (foldable && c.hovered(cells.icon, vis)) c.tip(cells.icon, listOf("§fShow details"))
        val covered = a.missing == 0L
        val base = ui.color(a.id)
        val nameColor = if (covered) ForgeColors.withAlpha(base, 0xB3) else base
        val nameW = cells.nameRight - cells.nameX
        val nameTop = r.y + 5
        val forms = row.forms.size
        val notes = listOf("make from " + if (forms == 1) "a lower form" else "$forms lower forms", "from " + if (forms == 1) "a lower form" else "$forms lower forms", if (forms == 1) "1 form" else "$forms forms")
        // A foldable row keeps room for the shortest note, so the fold says what it holds, unless that would cut the
        // name below 120 px (then the name wins and the caret alone marks the fold).
        val reserve = if (foldable) 19 + c.width(notes.last(), ui.em(9)) else 0
        val shown = c.fit(ui.name(a.id), if (foldable) maxOf(nameW - reserve, minOf(nameW - 19, 120)) else nameW, ui.em(12))
        c.text(g, shown, cells.nameX, nameTop, nameTop + 15, nameColor, ui.em(12), false)
        if (foldable) {
            val cx = cells.nameX + c.width(shown, ui.em(12)) + 12f
            val cy = nameTop + 7.5f
            val color = if (hover) 0xFFCCCCCC.toInt() else 0xFF888888.toInt()
            if (open) c.polygon(g, floatArrayOf(cx - 3f, cy - 2f, cx + 3f, cy - 2f, cx, cy + 2f), color)
            else c.polygon(g, floatArrayOf(cx - 1.5f, cy - 3f, cx + 2.5f, cy, cx - 1.5f, cy + 3f), color)
            val room = cells.nameRight - (cx.toInt() + 7)
            val note = notes.firstOrNull { c.width(it, ui.em(9)) <= room }
            if (note != null) c.text(g, note, cx.toInt() + 7, nameTop, nameTop + 15, color, ui.em(9), false)
        }
        val owned = d.owned.have(a.id)
        // Lower forms count toward the bar in the row's units (owner 2026-12-07); Have and Missing stay the top's own.
        val lower = row.lower
        val have = row.found.values.sum() + row.marked
        val pct = if (a.need <= 0) 100L else minOf(100L, Math.floor(have * 100 / a.need + 1e-9).toLong())
        val pc = "${ui.amt(owned + Math.floor(lower + row.marked + 1e-9).toLong())} of ${ui.amt(a.need)} · $pct%"
        val pcW = c.width(pc, ui.em(9))
        val barW = minOf(ForgeLayout.GATHER_BAR_W, nameW - pcW - 6).coerceAtLeast(20)
        val barTop = r.y + 26
        ui.haveBar(g, Rect(cells.nameX, barTop, cells.nameX + barW, barTop + ForgeLayout.GATHER_BAR_H), row.found, row.marked, a.need)
        c.text(g, c.fit(pc, cells.nameRight - (cells.nameX + barW + 6), ui.em(9)), cells.nameX + barW + 6, barTop - 5, barTop + ForgeLayout.GATHER_BAR_H + 5, 0xFF999999.toInt(), ui.em(9), false)
        val need = ui.amt(a.need)
        c.text(g, need, cells.columns.need.right - c.width(need, ui.em(12)), r.y, r.bottom, ForgeColors.TEXT, ui.em(12), false)
        haveCell(g, cells.columns.have.right, r.y, r.bottom, owned, a.marked, 12, ForgeColors.TEXT)
        val haveRect = Rect(cells.columns.have.x, r.y, cells.columns.have.right, r.bottom)
        if (c.hovered(haveRect, vis)) c.tip(haveRect, ui.breakdown(a.id, a.found, a.need, a.marked))
        if (a.missing > 0) {
            val t = ui.amt(a.missing)
            c.text(g, t, cells.columns.miss.right - c.width(t, ui.em(12)), r.y, r.bottom, ForgeColors.MISS, ui.em(12), false)
        } else ui.coveredCell(g, cells.columns.miss.right, r.y, r.bottom, a.marked > 0, 11)
    }

    /** A lower form in a fold (mock `.gr.form`): smaller and dimmer, "160 per <the form above>", the tree step's numbers. */
    private fun formRow(g: GuiGraphicsExtractor, r: Rect, vis: IntArray, f: GatherForm) {
        val a = f.step
        val selected = s.sel == a.id
        if (selected) {
            c.panel(g, r.x + ForgeLayout.FORM_INDENT, r.y, r.right, r.bottom, ForgeColors.SEL_BG, ForgeColors.SEL_EDGE, SoulPanel.SMALL)
        } else if (c.hovered(r, vis)) c.rrect(g, r.x + ForgeLayout.FORM_INDENT, r.y, r.right, r.bottom, ForgeColors.ROW_HOVER2, SoulRenderPipelines.ROUND_SMALL)
        c.region(r, vis) { s.select(a.id) }
        val cells = ForgeLayout.gatherCells(r, ForgeLayout.FORM_INDENT, true)
        ForgeItems.icon(g, a.id, cells.icon.x + 2, cells.icon.y + 2, 16)
        val covered = a.missing == 0L
        c.text(g, c.fit(ui.name(a.id), cells.nameRight - cells.nameX, ui.em(11)), cells.nameX, r.y + 3, r.y + 17, ForgeColors.withAlpha(ui.color(a.id), if (covered) 0xB3 else 0xD9), ui.em(11), false)
        val per = "${ui.num(f.per)} per ${ui.name(f.of)}"
        c.text(g, c.fit(per, cells.nameRight - cells.nameX, ui.em(9)), cells.nameX, r.y + 17, r.y + 28, ForgeColors.DIM, ui.em(9), false)
        val need = ui.amt(a.need)
        c.text(g, need, cells.columns.need.right - c.width(need, ui.em(11)), r.y, r.bottom, ForgeColors.SUB, ui.em(11), false)
        haveCell(g, cells.columns.have.right, r.y, r.bottom, d.owned.have(a.id), a.marked, 11, ForgeColors.SUB)
        val haveRect = Rect(cells.columns.have.x, r.y, cells.columns.have.right, r.bottom)
        if (c.hovered(haveRect, vis)) c.tip(haveRect, ui.breakdown(a.id, a.found, a.need, a.marked))
        if (a.missing > 0) {
            val t = ui.amt(a.missing)
            c.text(g, t, cells.columns.miss.right - c.width(t, ui.em(11)), r.y, r.bottom, ForgeColors.MISS_SOFT, ui.em(11), false)
        } else ui.coveredCell(g, cells.columns.miss.right, r.y, r.bottom, a.marked > 0, 10)
    }

    // ---------------------------------------------------------------- material details

    private fun searchRow(id: String): SearchRow? {
        val ids = SearchEverywhere.active().map { it.id }
        return SearchEverywhere.index.rows.filter { it.item.skyblockId == id }.maxByOrNull { it.total(ids) }
    }

    private class Static(val source: String, val label: String, val count: Long, val note: String, val color: Int)

    private fun detailPane(g: GuiGraphicsExtractor, inner: Rect, view: Rect, id: String): Int {
        val a = m.byId[id]
        val parts = d.owned.bySource(id)
        val total = d.owned.have(id)
        val kind = a?.kind ?: StepKind.BASE
        val area = Rect(inner.x, inner.y, inner.right, max(inner.y, inner.bottom))
        val pos = if (compact) 0 else s.detailScroll.pos.toInt()
        val x = inner.x
        val right = inner.right - 6
        val vis = c.clip(g, intersect(area, view))
        var y = inner.y - pos
        if (!visible(vis)) { c.endClip(g); return 400 }
        // Back link.
        val back = if (s.tab == "gather") "Still to gather" else "Right now"
        c.polygon(g, floatArrayOf(x + 5f, y + 9f, x + 5f, y + 17f, x.toFloat(), y + 13f), ForgeColors.LINK)
        c.text(g, back, x + 12, y, y + 18, ForgeColors.LINK, ui.em(11), false)
        c.region(Rect(x, y, x + 14 + c.width(back, ui.em(11)), y + 22), vis) { s.select(null) }
        y += ForgeLayout.D_BACK
        // Header.
        ui.itemIcon(g, id, x, y + 3, 42)
        val st = a?.let { ForgeEngine.status(it) }
        val eyebrow = if (kind == StepKind.FORGE) "FORGE STEP · ${ui.dur(a!!.recipe!!.baseSeconds).uppercase()} EACH" else if (kind == StepKind.CRAFT) "CRAFT STEP" else if (kind == StepKind.COINS) "COINS" else "BASE MATERIAL"
        c.tracked(g, eyebrow, x + 54, y + 5, y + 20, 9, ForgeColors.DIM)
        val row = searchRow(id)
        var nameRight = right
        if (row != null) {
            val label = "Show in Search"
            val w = c.width(label, ui.em(11))
            val r = Rect(right - w, y + 3, right, y + 21)
            c.text(g, label, right - w, y + 3, y + 21, ForgeColors.LINK, ui.em(11), false)
            c.region(r, vis) { showInSearch(row) }
        }
        c.text(g, c.fit(ui.name(id), nameRight - (x + 54), ui.em(18)), x + 54, y + 26, y + 48, ui.color(id), ui.em(18), false)
        y += ForgeLayout.D_HEAD
        // Summary.
        val colW = (right - x - 2) / 3
        val labels = listOf("Need", "Have", "Missing")
        for (i in 0..2) c.text(g, labels[i], x + 1 + i * colW, y + 10, y + 24, ForgeColors.DIM, ui.em(9), false)
        c.text(g, ui.num(a?.need ?: 0), x + 1, y + 24, y + 50, ForgeColors.TEXT, ui.em(16), false)
        c.text(g, ui.num(total), x + 1 + colW, y + 24, y + 50, ForgeColors.TEXT, ui.em(16), false)
        val mx = x + 1 + 2 * colW
        if (a == null || a.missing == 0L) c.text(g, "none", mx, y + 24, y + 50, ForgeColors.OK, ui.em(16), false)
        else if (st!!.state == StepState.MISSING) c.text(g, ui.num(a.missing), mx, y + 24, y + 50, ForgeColors.MISS, ui.em(16), false)
        else {
            val label = (if (kind == StepKind.FORGE) "Forge " else "Craft ") + ui.amt(st.make)
            c.text(g, label, mx, y + 24, y + 50, ForgeColors.OK, ui.em(16), false)
            if (st.short > 0) c.text(g, "${ui.amt(st.short)} short", mx + c.width(label, ui.em(16)) + 4, y + 24, y + 50, ForgeColors.MISS, ui.em(9), false)
        }
        g.fill(x, y + ForgeLayout.D_SUM - 1, right, y + ForgeLayout.D_SUM, ForgeColors.EDGE)
        y += ForgeLayout.D_SUM + ForgeLayout.D_GAP
        // Made from.
        val recipe = a?.recipe
        if (a != null && recipe != null) {
            c.tracked(g, "MADE FROM, PER " + if (kind == StepKind.FORGE) "PROCESS" else "CRAFT", x, y + 4, y + 19, 9, ForgeColors.DIM)
            y += ForgeLayout.MADE_EYEBROW
            for ((cid, n) in recipe.inputs) {
                val r = Rect(x, y, right, y + ForgeLayout.MINI_ROW)
                ui.itemIcon(g, cid, x, y + 2, 20)
                val hover = c.hovered(r, vis)
                val nm = ui.name(cid)
                c.text(g, c.fit(nm, right - x - 27 - 60, ui.em(11)), x + 27, y, y + ForgeLayout.MINI_ROW, ui.color(cid), ui.em(11), false)
                if (hover) g.fill(x + 27, y + 17, x + 27 + c.width(c.fit(nm, right - x - 27 - 60, ui.em(11)), ui.em(11)), y + 18, ui.color(cid))
                val num = ui.num(n)
                c.text(g, num, right - c.width(num, ui.em(11)), y, y + ForgeLayout.MINI_ROW, 0xFFCCCCCC.toInt(), ui.em(11), false)
                c.region(r, vis) { s.select(cid) }
                y += ForgeLayout.MINI_ROW
            }
            if (kind == StepKind.CRAFT && st != null && (st.state == StepState.READY || st.state == StepState.PARTIAL)) {
                val by = y + 6
                val w = c.width("Open recipe in game", ui.em(11)) + 24
                val br = Rect(x, by, x + w, by + 24)
                c.button(g, x + w, by, 24, SectionAction("Open recipe in game", accent = true) { Forge.viewRecipe(id) }, vis, 11, 12)
                if (c.hovered(br, vis)) c.tip(br, ui.viewTip(id, recipe, st.make))
                val fetch = ui.fetchText(recipe, st.make)
                if (fetch.isNotEmpty()) c.text(g, c.fit("Fetch first: $fetch", right - x - w - 10, ui.em(9)), x + w + 10, by, by + 24, ForgeColors.AMBER, ui.em(9), false)
                y += ForgeLayout.RECIPE_ROW
            }
            if (a.times > 0) {
                val text = "${ui.num(a.times)} ${if (kind == StepKind.FORGE) "processes" else "crafts"} to go · ${ui.num(a.ready)} can start now"
                val runs = arrayListOf(Run(text, ForgeColors.DIM))
                if (kind == StepKind.FORGE) { runs += Run(" · ", ForgeColors.DIM); runs += ui.durRuns(recipe.baseSeconds * a.times, 2, ForgeColors.DIM); runs += Run(" in sequence", ForgeColors.DIM) }
                ui.runs(g, x, y + 4, y + 19, right, runs, ui.em(10))
                y += ForgeLayout.MADE_NOTE
            }
            y += ForgeLayout.D_GAP
        }
        // Used for.
        val parents = m.agg.filter { p -> p.times > 0 && p.recipe?.inputs?.any { it.first == id } == true }
        if (parents.isNotEmpty()) {
            var lx = x
            var ly = y
            fun piece(text: String, color: Int, link: String?) {
                val w = c.width(text, ui.em(10))
                if (lx > x && lx + w > right) { lx = x; ly += 15 }
                c.text(g, text, lx, ly, ly + 16, color, ui.em(10), false)
                if (link != null) c.region(Rect(lx, ly, lx + w, ly + 16), vis) { s.select(link) }
                lx += w
            }
            piece("Used for ", 0xFF888888.toInt(), null)
            for ((i, p) in parents.withIndex()) {
                piece(ui.name(p.id), ForgeColors.LINK, p.id)
                if (i < parents.size - 1) piece(", ", 0xFF888888.toInt(), null)
            }
            y = ly + ForgeLayout.USED + ForgeLayout.D_GAP
        }
        // Places: the search screen's real sections, then static headers.
        val active = SearchEverywhere.active().filter { it.id != SackSearchSource.ID }
        val sources = if (row == null) emptyList() else active.filter { row.has(it.id) }
        var placesH = 0
        if (row != null && sources.isNotEmpty()) {
            placesH = c.sectionsHeight(row, sources, right - x)
            c.drawSections(g, row, sources, x, right, y, vis)
        }
        val searchIds = SearchEverywhere.sources.map { it.id } - SackSearchSource.ID
        val statics = parts.filter { it.source !in searchIds }.map { p ->
            val label = if (p.source == "purse") "PURSE" else if (p.source == "bank") "BANK" else (ForgeOwned.source(p.source)?.label ?: p.source).uppercase()
            val note = if (p.source == "sacks") "from your sacks" else if (p.source == "inventory") "carried now" else if (p.source == "forge") "running in the forge" else ""
            Static(p.source, label, p.count, note, if (p.source == "purse" || p.source == "bank") ForgeOwned.COIN_COLOR else ForgeOwned.source(p.source)?.color ?: ForgeColors.DIM)
        }
        var py = y + placesH
        for (st2 in statics) {
            if (py > y) py += 8 + 4
            val r = Rect(x, py, right - 2, py + SearchEverywhereLayout.SECTION_H)
            if (r.bottom > vis[1] && r.y < vis[3]) staticHeader(g, r, st2)
            py += SearchEverywhereLayout.SECTION_H
        }
        if (py == y) {
            c.text(g, "You have none of it in any remembered place.", x + 2, y + 4, y + 19, ForgeColors.DIM, ui.em(10), false)
            py = y + 23
        }
        // Closing note.
        val uncached = listOfNotNull(
            if (!d.known("sacks")) "Sacks unknown" else null,
            if (d.owned.known["storage"] == false) "storage not seen yet" else null,
            if (d.owned.known["island"] == false) "no island chests yet" else null,
        )
        val note = if (uncached.isEmpty()) "What you last saw, not a live count. Opening a chest or page refreshes it." else uncached.joinToString(" · ") + ": you may have more."
        var ny = py + ForgeLayout.NOTE_GAP
        for (line in c.wrap(note, right - x, ui.em(10))) {
            c.text(g, line, x, ny, ny + 15, if (uncached.isEmpty()) ForgeColors.DIM else ForgeColors.AMBER, ui.em(10), false)
            ny += 15
        }
        c.endClip(g)
        val content = ny - (inner.y - pos) + 8
        if (!compact) {
            s.detailScroll.content = content
            s.detailScroll.view = area.height
            s.detailScroll.clamp()
            c.scrollbar(g, s.detailScroll, area.x, max(area.y, view.y), area.right, max(max(area.y, view.y), min(area.bottom, view.bottom)))
        }
        return content
    }

    private fun staticHeader(g: GuiGraphicsExtractor, r: Rect, st: Static) {
        c.panel(g, r.x, r.y, r.right, r.bottom, 0xFF1F1F1F.toInt(), 0xFF303030.toInt(), SoulPanel.SMALL)
        val cy = r.y + 18
        c.rrect(g, r.x + 23, cy - 3, r.x + 30, cy + 4, st.color, SoulRenderPipelines.ROUND_SMALL)
        var x = c.tracked(g, st.label, r.x + 37, r.y, r.bottom, 10, 0xFFAAAAAA.toInt()) + 11
        val count = ui.num(st.count)
        c.text(g, count, x, r.y, r.bottom, 0xFFDDDDDD.toInt(), ui.em(12), false)
        x += c.width(count, ui.em(12)) + 11
        if (st.note.isNotEmpty()) c.text(g, c.fit(st.note, r.right - 11 - x, ui.em(10)), x, r.y, r.bottom, ForgeColors.DIM, ui.em(10), false)
    }

    private fun focusSearch() { ForgeTab.focusRequested = true }
}

/**
 * The tree's "done" counter: sets, steps and types how many of an item the player marked as done for the goal
 * ([Forge.setMark]). The cap is the id's whole need in the goal (its aggregate [ForgeStep.need]), the same for every
 * row of that id; a stored mark above it (the need shrank later) stays until the player changes it.
 */
internal object MarkEditor {
    private val s = ForgeSession

    private fun cap(m: ForgeModel, id: String) = m.byId[id]?.need ?: 0L

    private fun stored(m: ForgeModel, id: String) = m.marks[id] ?: 0L

    private fun typed(): Long? = s.markField.text.filter { it.isDigit() }.take(12).toLongOrNull()

    /** The counter's value: the number being typed, else the stored mark. */
    fun value(m: ForgeModel, id: String): Long = (if (s.markEdit == id) typed() else null) ?: stored(m, id)

    fun set(m: ForgeModel, id: String, count: Long) {
        if (s.markEdit == id) cancel()
        val next = count.coerceIn(0, cap(m, id))
        if (next != stored(m, id)) Forge.setMark(m.goal, id, next)
    }

    /** One more ([delta] > 0) or less, within 0..cap; while typing the field follows. */
    fun step(m: ForgeModel, id: String, delta: Int) {
        val cur = value(m, id)
        val n = cap(m, id)
        val next = if (delta > 0) (if (cur >= n) cur else minOf(n, cur + delta)) else maxOf(0L, minOf(cur, n) + delta)
        if (s.markEdit == id) select(next)
        if (next != stored(m, id)) Forge.setMark(m.goal, id, next)
    }

    /** Focuses [id]'s number for typing, its text selected so typing replaces it (another typed number commits first). */
    fun begin(m: ForgeModel, id: String) {
        if (s.markEdit != null && s.markEdit != id) commit(m)
        s.markEdit = id
        s.markField.focused = true
        select(value(m, id))
    }

    private fun select(v: Long) {
        s.markField.set(v.toString())
        s.markField.anchor = 0
    }

    /** Enter or a click elsewhere: stores the typed number (empty = 0, above the cap = the cap). */
    fun commit(m: ForgeModel) {
        val id = s.markEdit ?: return
        val v = typed() ?: 0L
        cancel()
        if (v != stored(m, id)) set(m, id, v)
    }

    fun cancel() {
        s.markEdit = null
        s.markRect = null
        s.markField.focused = false
    }
}

/** The name room (px) a tree row keeps before its mark control drops words. */
private const val MIN_NAME = 96

/** The sub-line tail of a part marked done whose own parts are no longer counted. */
private const val BELOW = " · parts below not counted"
