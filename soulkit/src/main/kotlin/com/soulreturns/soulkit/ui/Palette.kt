package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.text.RunPen
import com.soulreturns.soulkit.text.SoulText
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import net.minecraft.world.item.ItemStack
import kotlin.math.ceil
import kotlin.math.roundToInt

/** One entry of a search palette: what it shows and what it runs. */
public class PaletteItem(
    /** The title, the text a query is matched against first. */
    public val title: String,
    /** The group caption it is listed under ("" for none). */
    public val group: String = "",
    /** A dim second text at the right (where it lives, a hint), or null. */
    public val sub: String? = null,
    /** An icon before the title, or null. */
    public val icon: KitIcon? = null,
    /** A keyboard shortcut shown as a keycap (`Ctrl K`), or null. */
    public val shortcut: String? = null,
    /** More words it is found by (matched after the title, ranked a little lower). */
    public val keywords: String = "",
    /** A small caps chip after the title (BETA, SECRET), or null. */
    public val tag: String? = null,
    /** The [tag] chip's tint (0: the accent). */
    public val tagTint: Int = 0,
    /** A dim second line under the title (what the item is), or null; the row grows taller for it. */
    public val detail: String? = null,
    /** A status chip at the row's right end ("✓ added", "In use"), or null. */
    public val note: String? = null,
    /** The [note]'s tint (0: the light accent). */
    public val noteTint: Int = 0,
    /** A drawing at the row's right, before the [note] (an example of what the item makes), or null. */
    public val preview: PalettePreview? = null,
    /** An item drawn before the title instead of [icon] (a menu's item), or null. */
    public val stack: ItemStack? = null,
    /** What Enter does, in a few words for the footer ("Use layout", "Turn off"). */
    public val verb: String = "Open",
    /** What Enter or a click runs; an overlay closes first unless [KitTree.openPalette]'s `keepOpen` says otherwise. */
    public val action: () -> Unit,
)

/** A drawing at the right of a palette row (an example of what the item makes, rendered), the row's height. */
public class PalettePreview(
    /** Its width in px. */
    public val width: Int,
    /** Whether it moves (the row redraws every frame, e.g. for chroma); a still one is recorded with the row. */
    public val animated: Boolean = false,
    /** Draws it into the box at `x`, `y` of `w` by `h` (tree px); it should stay inside. */
    public val draw: (d: KitDraw, x: Int, y: Int, w: Int, h: Int) -> Unit,
)

/** Ranks palette items for a query: a score, higher first, or below 0 to leave the item out. */
public fun interface PaletteRanker {
    /** The score of [item] for [query] (never empty: an empty query lists everything in order). */
    public fun score(query: String, item: PaletteItem): Int
}

/** The default palette ranking and the helpers behind it (pure). */
public object PaletteRanking {
    /** The text equals the query (case-insensitive). */
    public const val EXACT: Int = 4000

    /** The text starts with the query. */
    public const val PREFIX: Int = 3000

    /** A word of the text starts with the query. */
    public const val WORD: Int = 2000

    /** The query's letters appear in order in the text. */
    public const val SUBSEQUENCE: Int = 1000

    /** How much a keyword match ranks below the same match in the title. */
    public const val KEYWORD_PENALTY: Int = 500

    /**
     * How well [query] matches [text]: [EXACT] > [PREFIX] > [WORD] (the query starts at a word, after a space or a
     * symbol) > [SUBSEQUENCE] (its letters in order, spaces in the query ignored); -1 for no match. Case-insensitive.
     */
    public fun score(query: String, text: String): Int = match(query.trim(), text, null)

    internal fun marks(query: String, title: String): BooleanArray? {
        val q = query.trim()
        if (q.isEmpty() || title.isEmpty()) return null
        val marks = BooleanArray(title.length)
        return if (match(q, title, marks) >= 0) marks else null
    }

    private fun match(q: String, text: String, marks: BooleanArray?): Int {
        if (q.isEmpty()) return 0
        // Search the original string: lowercasing can change its length and shift highlights.
        val first = text.indexOf(q, ignoreCase = true)
        if (first >= 0) {
            var at = first
            while (at > 0 && text[at - 1].isLetterOrDigit()) at = text.indexOf(q, at + 1, ignoreCase = true)
            val start = if (at < 0) first else at
            marks?.fill(true, start, start + q.length)
            return when {
                at < 0 -> SUBSEQUENCE
                at > 0 -> WORD
                text.length == q.length -> EXACT
                else -> PREFIX
            }
        }
        var pos = 0
        for (c in q) {
            if (c.isWhitespace()) continue
            pos = text.indexOf(c, pos, ignoreCase = true)
            if (pos < 0) return -1
            if (marks != null) marks[pos] = true
            pos++
        }
        return SUBSEQUENCE
    }

    /** The default ranker: the title's [score], or its keywords' [KEYWORD_PENALTY] lower, whichever is better. */
    public val DEFAULT: PaletteRanker = PaletteRanker { query, item ->
        val title = score(query, item.title)
        if (item.keywords.isEmpty()) {
            title
        } else {
            val k = score(query, item.keywords)
            maxOf(title, if (k < 0) -1 else k - KEYWORD_PENALTY)
        }
    }

    /** [items] matching [query], best first, ties in their given order; all of them in order for an empty query. */
    public fun rank(query: String, items: List<PaletteItem>, ranker: PaletteRanker = DEFAULT): List<PaletteItem> {
        if (query.isBlank()) return items
        val scored = ArrayList<Pair<Int, PaletteItem>>(items.size)
        for (item in items) {
            val score = ranker.score(query, item)
            if (score >= 0) scored.add(score to item)
        }
        scored.sortWith { a, b -> b.first.compareTo(a.first) }
        return scored.map { it.second }
    }

    /**
     * [ranked] gathered under their groups: groups in the order of their best item, items in rank order within one.
     * The flat order of the result is the order Up/Down walks.
     */
    public fun grouped(ranked: List<PaletteItem>): List<Pair<String, List<PaletteItem>>> {
        val groups = LinkedHashMap<String, ArrayList<PaletteItem>>()
        for (it in ranked) groups.getOrPut(it.group) { ArrayList() }.add(it)
        return groups.map { it.key to it.value }
    }
}

/**
 * An open palette's state: the [query] and the [selected] row (an index into the flat result list). The caller makes
 * one per palette ([KitTree.openPalette] does it); a palette shown inline keeps one across rebuilds.
 */
public class PaletteState(query: String = "") {
    /** The search text. */
    public val query: KitState<String> = state(query)

    /** The selected row in the flat, grouped result order. */
    public val selected: KitState<Int> = state(0)

    internal var builtQuery: String? = null
    internal var builtRevision = 0
    internal var revealPending = false
    internal var keyX = Float.NaN
    internal var keyY = Float.NaN
    internal var listHeight = PALETTE_LIST_HEIGHT
    internal var results: List<PaletteItem> = emptyList()
    internal lateinit var field: TextField
    internal var showVerb = true
    internal var dismiss: (() -> Unit)? = null
    internal val rows = ArrayList<PaletteRow>()

    /** The results of the last build, in the order Up/Down walks. */
    public val items: List<PaletteItem> get() = results

    /**
     * The row showing [item] in the last build, or null: its box (minus [KitTree.scrollAbove] for where it shows) lets
     * a palette's decor point at a result.
     */
    public fun rowOf(item: PaletteItem): Node? {
        for (i in rows.indices) if (rows[i].item === item) return rows[i]
        return null
    }

    internal val revision: KitState<Int> = state(0)

    /**
     * Asks the palette for its items again (same query and selection): after an item changed what it shows, such as a
     * switch an item flipped ([KitTree.openPalette]'s `keepOpen`). Any thread.
     */
    public fun refresh() {
        revision.update { it + 1 }
    }

    /** Moves the selection by [delta] rows (wrapping) and scrolls it into view. */
    public fun move(delta: Int) {
        if (results.isEmpty()) return
        selected.value = Math.floorMod(selected.peek() + delta, results.size)
        revealPending = true
        pin(field.tree)
    }

    internal fun clear() {
        field.replace(0, query.peek().length, "")
        focusSearch()
    }

    internal fun focusSearch() {
        if (this::field.isInitialized) field.tree?.setFocus(field, false)
    }

    internal fun describeSelection(index: Int = selected.peek()) {
        val row = rows.getOrNull(index)
        field.label = if (row == null) {
            "${field.placeholder}, no results"
        } else {
            val action = if (showVerb) ", Enter: ${results[index].verb}" else ""
            "${field.placeholder}, ${index + 1} of ${rows.size}, ${row.narration()}$action"
        }
    }

    /** Remembers where the pointer rests: hovering selects a row again only once it moves. */
    internal fun pin(tree: KitTree?) {
        if (tree == null) return
        keyX = tree.pointerX
        keyY = tree.pointerY
    }
}

/**
 * A search field over grouped results and an action footer. Up/Down and Page Up/Down skip captions, Enter runs the
 * selected item. Moving the pointer over a row selects it; a click runs it. [palette]'s `decor` draws between the
 * panel surface and its content.
 */
public class PalettePanel internal constructor(
    /** Its state. */
    public val palette: PaletteState,
    private val run: (PaletteItem) -> Unit,
) : Flex(false, 0) {
    internal val decor = ArrayList<Node>()
    private var all: List<Node>? = null
    internal var foot: Node? = null

    override val children: List<Node>
        get() {
            if (decor.isEmpty()) return kids
            return all ?: (decor + kids).also { all = it }
        }

    override val radius: Float get() = 14f

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val s = super.measureContent(maxW, maxH, ctx)
        for (n in decor) measureChild(n, Size.w(s), Size.h(s), ctx)
        return s
    }

    override fun layoutContent(ctx: LayoutContext) {
        super.layoutContent(ctx)
        for (n in decor) placeChild(n, x, y, w, h, ctx)
    }

    override fun drawSelf(d: KitDraw) {
        val x1 = x + w
        val y1 = y + h
        d.shadow(x, y, x1, y1, radius, Tokens.Shadow.POPUP)
        d.surface(x, y, x1, y1, radius, d.theme.surfacePopup, RING)
        d.panel(x + 1, y + SEARCH_H, x1 - 1, y + SEARCH_H + 1, 0f, d.theme.borderControl)
        val f = foot
        if (f != null) d.panel(x + 1, f.y - 1, x1 - 1, f.y, 0f, d.theme.borderControl)
    }

    internal fun runSelected() {
        val r = palette.results
        if (r.isNotEmpty()) run(r[palette.selected.peek().coerceIn(0, r.size - 1)])
    }

    private companion object {
        const val RING = 0x17FFFFFF
    }
}

/** Navigation changes only the two rows and the action hint, never the caller's search provider. */
private class PaletteResults(private val palette: PaletteState, private var reset: Boolean) : Scroll(), FrameSync {
    private var active = palette.selected.peek()

    override fun layoutContent(ctx: LayoutContext) {
        super.layoutContent(ctx)
        if (reset) {
            (state as ScrollState).jumpTo(0f)
            palette.revealPending = active != 0
            reset = false
        } else if (contentH != palette.listHeight) {
            palette.revealPending = true
        }
        palette.listHeight = contentH
    }

    private fun select(index: Int) {
        palette.rows[active].selected = false
        palette.rows[index].selected = true
        active = index
        palette.describeSelection(index)
    }

    override fun sync(tree: KitTree, ctx: LayoutContext, now: Long) {
        if (palette.rows.isEmpty()) return
        val index = palette.selected.peek().coerceIn(0, palette.rows.lastIndex)
        if (index != active) {
            select(index)
            palette.pin(tree)
        } else if (!palette.revealPending) return
        palette.revealPending = false
        val row = palette.rows[index]
        val scroll = state as ScrollState
        val top = row.y - contentY
        val bottom = top + row.h
        val pos = scroll.pos.value(now)
        val target = when {
            index == 0 && bottom <= contentH -> 0f
            top < pos -> top.toFloat()
            bottom > pos + contentH -> (bottom - contentH).toFloat()
            else -> pos
        }
        scroll.jumpTo(target)
    }

    override fun drawChildren(d: KitDraw) {
        val tree = d.tree
        if (d.hasPointer && (tree.pointerX != palette.keyX || tree.pointerY != palette.keyY)) {
            palette.pin(tree)
            val row = tree.hoverNode as? PaletteRow
            if (row != null && row.parent?.parent === this && row.index != active) {
                palette.selected.value = row.index
                select(row.index)
            }
        }
        super.drawChildren(d)
    }

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        palette.focusSearch()
        return super.pointerDown(px, py, button)
    }
}

private class TitleRun(val text: String, val style: TypeStyle, val x: Float)

/** One palette result row. */
internal class PaletteRow(
    val item: PaletteItem,
    val index: Int,
    selected: Boolean,
    private val palette: PaletteState?,
    run: (PaletteItem) -> Unit,
) : Node() {
    var selected = selected
        set(value) {
            field = value
            drawVersion++
        }

    private val marks = palette?.builtQuery?.let { PaletteRanking.marks(it, item.title) }
    private var title = item.title
    private var titleRuns: List<TitleRun>? = null
    private var titleWidth = 0
    private var detail: String? = null
    private var sub: String? = null
    private var shortcutW = 0
    private var noteW = 0
    private var previewW = 0
    private var tagW = 0

    init {
        onClick = {
            if (palette != null) palette.selected.value = index
            run(item)
        }
        label = item.title
    }

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        palette?.focusSearch()
        return false
    }

    override fun drawScale(now: Long): Float = 1f - 0.015f * state.press.value(now)

    override val radius: Float get() = 8f

    override val focusable: Boolean get() = false

    override fun dynamic(now: Long): Boolean = previewW > 0 && item.preview?.animated == true

    private val tall: Boolean get() = item.detail != null

    /** Room before the title: the icon's slot, kept for rows without an icon unless they are tall (detail) rows. */
    private val lead: Int get() = if (item.stack != null) ITEM + GAP else if (item.icon != null || !tall) ICON + GAP else 0

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        var w = PAD + lead + ceil(ctx.textWidth(item.title, TITLE)).toInt() + PAD
        val tag = item.tag
        if (tag != null) w += TAG_GAP + tagWidth(tag, ctx)
        val sub = item.sub
        if (sub != null) w += GAP * 2 + ceil(ctx.textWidth(sub, SUB)).toInt()
        val pv = item.preview
        if (pv != null) w += GAP + pv.width
        val note = item.note
        if (note != null) w += GAP + noteWidth(note, ctx)
        val sc = item.shortcut
        if (sc != null) w += GAP + kbdWidth(sc, ctx)
        return size(w, if (tall) H_DETAIL else H)
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = PAD * 2 + lead + MIN_TITLE

    override fun layoutContent(ctx: LayoutContext) {
        var room = w - PAD * 2 - lead
        fun reserve(width: Int, gap: Int = GAP): Int {
            if (width + gap + MIN_TITLE > room) return 0
            room -= width + gap
            return width
        }
        noteW = item.note?.let { reserve(noteWidth(it, ctx)) } ?: 0
        tagW = item.tag?.let { reserve(tagWidth(it, ctx), TAG_GAP) } ?: 0
        shortcutW = item.shortcut?.let { reserve(kbdWidth(it, ctx)) } ?: 0
        previewW = item.preview?.let { reserve(it.width) } ?: 0
        layoutTitle(room, ctx)
        val tagSpace = if (tagW == 0) 0 else tagW + TAG_GAP
        detail = item.detail?.let { Wrap.ellipsize(it, room + tagSpace, SUB, ctx) }
        val spare = room - titleWidth - GAP * 2
        sub = if (spare < MIN_SUB) null else item.sub?.let { Wrap.ellipsize(it, spare, SUB, ctx) }
    }

    private fun layoutTitle(room: Int, ctx: LayoutContext) {
        val text = item.title
        if (marks == null) {
            title = Wrap.ellipsize(text, room, TITLE, ctx)
            titleWidth = ceil(ctx.textWidth(title, TITLE)).toInt()
            return
        }
        val runs = ArrayList<TitleRun>()
        val pen = RunPen(TITLE.size)
        var start = 0
        while (start < text.length) {
            var end = start + 1
            while (end < text.length && marks[start] == marks[end]) end++
            val style = if (marks[start]) MATCH else TITLE
            val piece = text.substring(start, end)
            val offset = pen.place(piece, ctx.textWidth(piece, style), if (ctx === KitText.metrics) KitText.font(style) else null)
            runs.add(TitleRun(piece, style, offset))
            if (pen.pen > room + 0.5f) {
                val dots = ctx.textWidth("…", TITLE)
                while (runs.size > 1 && runs.last().x + dots > room) runs.removeAt(runs.lastIndex)
                val last = runs.removeAt(runs.lastIndex)
                val cut = Wrap.ellipsize(last.text + "…", (room - last.x).toInt(), last.style, ctx).removeSuffix("…")
                if (cut.isNotEmpty()) runs.add(TitleRun(cut, last.style, last.x))
                runs.add(TitleRun("…", TITLE, last.x + ctx.textWidth(cut, last.style)))
                break
            }
            start = end
        }
        titleRuns = runs
        titleWidth = minOf(room, ceil(pen.pen).toInt())
    }

    private fun drawTitle(d: KitDraw, tx: Int, ty: Float, base: Int) {
        val runs = titleRuns
        if (runs == null) {
            d.text(title, tx.toFloat(), ty, TITLE, base)
            return
        }
        val origin = SoulText.snapX(d.g, tx.toFloat())
        for (i in runs.indices) {
            val run = runs[i]
            val font = KitText.font(run.style)
            val top = ty + run.style.lineHeight / 2f - font.centerOffsetPx(run.style.size)
            val color = if (run.style === MATCH) d.theme.accentLight else base
            SoulText.drawRun(d.g, run.text, origin + run.x, top.roundToInt(), run.style.size, d.color(color), font,
                shadow = false, scissor = d.scissor, fade = d.fade)
        }
    }

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val press = state.press.value(d.now)
        val hov = if (palette == null) state.hover.value(d.now) else 0f
        val fill = if (selected) d.color(t.accent, 0.18f) else d.color(t.surfaceRowHover, hov)
        if (selected || hov > 0.01f || press > 0.01f) {
            d.panel(x, y, x + w, y + h, radius, Lerp.color(fill, t.surfaceControlHover, press))
        }
        val ic = item.icon
        val stack = item.stack
        if (stack != null) {
            drawItem(d, stack, (x + PAD).toFloat(), y + (h - ITEM) / 2f, ITEM)
        } else if (ic != null) {
            d.icon(ic, (x + PAD).toFloat(), y + (h - ICON) / 2f, ICON.toFloat(), if (selected) t.accentLight else t.textSecondary)
        }
        var right = x + w - PAD
        if (shortcutW > 0) {
            val left = right - shortcutW
            val top = y + (h - 14) / 2
            d.panel(left, top, right, top + 14, Tokens.Radius.KBD, t.surfaceKbd, t.borderControl)
            d.text(item.shortcut!!, left + 5f, top + (14 - lineHeightOf(KBD)) / 2f, KBD, t.textSecondary)
            right = left - GAP
        }
        if (noteW > 0) {
            val tint = if (item.noteTint == 0) t.accentLight else item.noteTint
            val left = right - noteW
            val top = y + (h - NOTE_H) / 2
            d.panel(left, top, right, top + NOTE_H, SoulPanel.PILL, d.color(tint, 0.15f))
            d.text(item.note!!, left + NOTE_PAD.toFloat(), top + (NOTE_H - lineHeightOf(NOTE)) / 2f, NOTE, tint)
            right = left - GAP
        }
        if (previewW > 0) {
            right -= previewW
            item.preview!!.draw(d, right, y + PREVIEW_INSET, previewW, h - PREVIEW_INSET * 2)
            right -= GAP
        }
        val tx = x + PAD + lead
        val lineH = lineHeightOf(TITLE)
        val ty = y + (h - lineH - if (tall) lineHeightOf(SUB) else 0) / 2f
        drawTitle(d, tx, ty, if (selected) t.textStrong else t.textBody)
        sub?.let { d.text(it, right - d.textWidth(it, SUB), ty + (lineH - lineHeightOf(SUB)) / 2f, SUB, t.textSecondary) }
        if (tagW > 0) {
            val tint = if (item.tagTint != 0) item.tagTint else t.accent
            val cx = tx + titleWidth + TAG_GAP
            val cy = (ty + (lineH - TAG_H) / 2f).toInt()
            d.panel(cx, cy, cx + tagW, cy + TAG_H, SoulPanel.PILL, d.color(tint, 0.16f))
            d.text(item.tag!!, cx + TAG_PAD.toFloat(), cy + (TAG_H - lineHeightOf(TAG)) / 2f, TAG, tint)
        }
        detail?.let { d.text(it, tx.toFloat(), ty + lineH, SUB, t.textSecondary) }
    }

    private fun tagWidth(tag: String, ctx: LayoutContext): Int = ceil(ctx.textWidth(tag, TAG)).toInt() + TAG_PAD * 2

    private fun noteWidth(note: String, ctx: LayoutContext): Int = ceil(ctx.textWidth(note, NOTE)).toInt() + NOTE_PAD * 2

    private fun kbdWidth(text: String, ctx: LayoutContext): Int = ceil(ctx.textWidth(text, KBD)).toInt() + 10

    override fun narration(): String = item.title + (item.tag?.let { ", $it" } ?: "") + (item.detail?.let { ", $it" } ?: "") +
        (item.sub?.let { ", $it" } ?: "") + (item.note?.let { ", $it" } ?: "") + (item.shortcut?.let { ", $it" } ?: "")

    companion object {
        val TITLE = Tokens.Type.LABEL
        val MATCH = TypeStyle(12f, 600, 0f, false, 15f)
        val SUB = Tokens.Type.DETAIL
        val NOTE = TypeStyle(10f, 600, 0f, false, 12f)
        const val NOTE_PAD = 7
        const val NOTE_H = 18
        val KBD = TypeStyle(9.5f, 600, 0f, false, 12f)
        val TAG = TypeStyle(8.5f, 600, 0.08f, true, 10f)
        const val H = 32
        const val H_DETAIL = 42
        const val PREVIEW_INSET = 5
        const val PAD = 10
        const val ICON = 15
        const val MIN_TITLE = 40
        const val ITEM = 16
        const val GAP = 10
        const val MIN_SUB = 40
        const val TAG_GAP = 6
        const val TAG_PAD = 5
        const val TAG_H = 14
    }
}

private const val SEARCH_H = 46

/** The palette's default width in px (narrower on small screens). */
public const val PALETTE_WIDTH: Int = 452

/** The default height in px the palette's result list grows to before it scrolls. */
public const val PALETTE_LIST_HEIGHT: Int = 306
private val SEARCH_STYLE = TypeStyle(14f, 400, 0f, false, 18f)

/**
 * A search palette's panel, inline (what [KitTree.openPalette] shows in its overlay): [items] gives the entries for a
 * query (ranked by [ranker]; return the same list for a fixed set), [state] holds the query and selection, [onRun]
 * runs an item (an overlay closes itself first). [autoFocus] focuses the search field when it first shows. [decor]
 * adds nodes laid over the panel's box and drawn between its surface and its content (an animation pointing at a
 * result, see [PaletteState.rowOf]); they take no input unless they ask for it. [header] goes between the search line
 * and the results (filter chips: keep the filter in a [KitState] and read it in [items]). [footer] replaces the result
 * count and navigation hints, including the selected [PaletteItem.verb]. Results grow to [listHeight] px, then scroll.
 * Give it a width (`fixedWidth(452)`; the overlay sizes it to the screen).
 */
public fun KitBuilder.palette(
    state: PaletteState,
    placeholder: String = "Search",
    ranker: PaletteRanker = PaletteRanking.DEFAULT,
    autoFocus: Boolean = false,
    decor: (KitBuilder.() -> Unit)? = null,
    header: (KitBuilder.() -> Unit)? = null,
    footer: (KitBuilder.() -> Unit)? = null,
    listHeight: Int = PALETTE_LIST_HEIGHT,
    onRun: (PaletteItem) -> Unit = { it.action() },
    items: (query: String) -> List<PaletteItem>,
): PalettePanel {
    val q = state.query.value
    state.builtRevision = state.revision.value
    state.showVerb = footer == null
    val reset = q != state.builtQuery
    if (reset) {
        if (state.builtQuery != null) state.selected.value = 0
        state.builtQuery = q
        state.pin(KitTree.building)
    }
    val ranked = PaletteRanking.rank(q, items(q), ranker)
    val groups = PaletteRanking.grouped(ranked)
    val flat = ArrayList<PaletteItem>(ranked.size)
    for ((_, group) in groups) flat.addAll(group)
    state.results = flat
    state.rows.clear()
    val selected = state.selected.peek().coerceIn(0, flat.lastIndex.coerceAtLeast(0))
    if (state.selected.peek() != selected) {
        state.selected.value = selected
        state.revealPending = true
    }
    val panel = PalettePanel(state, onRun)
    if (decor != null) KitBuilder(panel.decor).decor()
    KitBuilder(panel.kids).apply {
        row(gap = 10) {
            custom(17, 17, Redraw.ON_CHANGE) { d, n ->
                d.icon(KitIcons["search"], n.x.toFloat(), n.y.toFloat(), 17f, d.theme.accentLight)
            }
            state.field = add(TextField(q, { state.query.value = it })).also { f ->
                f.bare = true
                f.placeholder = placeholder
                f.style = SEARCH_STYLE
                f.fieldHeight = SEARCH_H
                f.clearable = false
                f.autoFocus = autoFocus
                f.label = placeholder
                f.onKey = { key, _ -> paletteKey(state, panel, key) }
            }.grow()
            if (q.isNotEmpty()) iconButton(KitIcons["close"], "Clear search", onClick = state::clear).sized(24, 24)
            state.dismiss?.let { dismiss ->
                row { kbd("Esc") }.fixedHeight(28).label("Close search").onClick(dismiss)
            }
        }.fixedHeight(SEARCH_H).padHV(12, 0)
        gap(h = 1)
        if (header != null) column(gap = 6) { header() }.pad(12, 10, 12, 4)
        add(PaletteResults(state, reset)) {
            column {
                if (flat.isEmpty()) {
                    column(gap = 8, align = Align.CENTER) {
                        icon(KitIcons["search"], 20)
                        text(if (q.isBlank()) "Nothing to search" else "No matches", Tokens.Type.TITLE)
                        if (q.isNotBlank()) {
                            add(CenteredText("Try a shorter name or another action.", Tokens.Type.BODY, Tokens.Text.SECONDARY, PALETTE_WIDTH))
                            button("Show everything", onClick = state::clear)
                        }
                    }.padHV(10, 22)
                }
                for ((group, entries) in groups) {
                    if (group.isNotEmpty()) caption(group, Tokens.Text.SECONDARY).pad(9, 9, 9, 4).key("group:$group")
                    for (item in entries) {
                        val index = state.rows.size
                        val row = add(PaletteRow(item, index, index == selected, state, onRun)).key("$index:$group:${item.title}")
                        state.rows.add(row)
                    }
                }
            }.pad(7, 4, 7, 8)
        }.limits(maxH = listHeight).grow()
        gap(h = 1)
        panel.foot = if (footer != null) row(gap = 12) { footer() }.pad(14, 8, 14, 9) else paletteFooter(state, flat)
    }
    state.describeSelection()
    return add(panel)
}

private fun KitBuilder.paletteFooter(state: PaletteState, items: List<PaletteItem>): Flex = row(gap = 6) {
    val count = if (items.size == 1) "1 result" else "${items.size} results"
    text(count, Tokens.Type.DETAIL, Tokens.Text.SECONDARY).grow()
    if (items.isNotEmpty()) {
        arrowKey("arrow_up", "Up")
        arrowKey("arrow_down", "Down")
        text("Move", Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
        spacer()
        kbd("Enter")
        scope {
            val verb = state.selected.select { items[it.coerceIn(0, items.lastIndex)].verb }
            text(verb, Tokens.Type.DETAIL, Tokens.Text.SECONDARY)
        }.shrinks()
    }
}.padHV(14, 9)

private fun KitBuilder.arrowKey(name: String, label: String) {
    val icon = KitIcons[name]
    custom(20, 14, Redraw.ON_CHANGE) { d, n ->
        d.panel(n.x, n.y, n.x + n.w, n.y + n.h, Tokens.Radius.KBD, d.theme.surfaceKbd, d.theme.borderControl)
        d.icon(icon, n.x + 5f, n.y + 2f, 10f, d.theme.textSecondary)
    }.label(label)
}

private fun paletteKey(state: PaletteState, panel: PalettePanel, key: Int): Boolean {
    if (key != Keys.UP && key != Keys.DOWN && key != Keys.PAGE_UP && key != Keys.PAGE_DOWN &&
        key != Keys.ENTER && key != Keys.KP_ENTER) return false
    // A paste and Enter can arrive before the next frame. Never run the previous query's action.
    if (state.builtQuery != state.query.peek() || state.builtRevision != state.revision.peek()) {
        val tree = panel.tree ?: return true
        tree.update(tree.width, tree.height)
    }
    when (key) {
        Keys.DOWN, Keys.UP -> state.move(if (key == Keys.DOWN) 1 else -1)
        Keys.PAGE_DOWN, Keys.PAGE_UP -> {
            val page = (state.listHeight / PaletteRow.H_DETAIL - 1).coerceAtLeast(1)
            val cur = state.selected.peek()
            val target = if (key == Keys.PAGE_DOWN) minOf(state.items.lastIndex, cur + page) else maxOf(0, cur - page)
            state.move(target - cur)
        }
        Keys.ENTER, Keys.KP_ENTER -> panel.runSelected()
    }
    return true
}

/**
 * Opens a search palette (Ctrl K style) as a modal overlay near the top: blurred and dimmed backdrop, the field
 * focused. Esc or a click outside closes it; running an item closes it first, unless [keepOpen] says the item stays (a
 * switch it flips: the item runs, then the palette asks [items] again so the row shows its new state). [decor],
 * [header], [footer] and [listHeight] are [palette]'s; it is [width] px wide where the screen has room. Returns its
 * state.
 */
public fun KitTree.openPalette(
    placeholder: String = "Search",
    ranker: PaletteRanker = PaletteRanking.DEFAULT,
    key: String = PALETTE_KEY,
    keepOpen: (PaletteItem) -> Boolean = { false },
    decor: (KitBuilder.() -> Unit)? = null,
    width: Int = PALETTE_WIDTH,
    listHeight: Int = PALETTE_LIST_HEIGHT,
    header: (KitBuilder.() -> Unit)? = null,
    footer: (KitBuilder.() -> Unit)? = null,
    items: (query: String) -> List<PaletteItem>,
): PaletteState {
    val st = PaletteState()
    val dismiss = { close(key) }
    st.dismiss = dismiss
    val tree = this
    open(
        KitOverlay(key, Placement.CENTER, modal = true, scrim = true, blur = true, top = 0, onKey = { k, mods ->
            val shortcut = k == Keys.A + ('K' - 'A') && mods and (Keys.CTRL or Keys.SUPER) != 0
            if (shortcut) st.focusSearch()
            shortcut
        }) {
            add(PaletteLayer(width, dismiss)).also { layer ->
                KitBuilder(layer.kids).apply {
                    palette(st, placeholder, ranker, autoFocus = true, decor = decor, header = header, footer = footer, listHeight = listHeight, onRun = { item ->
                        if (keepOpen(item)) {
                            item.action()
                            st.refresh()
                        } else {
                            tree.close(key)
                            item.action()
                        }
                    }, items = items)
                }
            }
        },
    )
    return st
}

/** [openPalette] over a fixed list of [items]. */
public fun KitTree.openPalette(
    items: List<PaletteItem>,
    placeholder: String = "Search",
    ranker: PaletteRanker = PaletteRanking.DEFAULT,
    key: String = PALETTE_KEY,
): PaletteState = openPalette(placeholder, ranker, key) { items }

/** The overlay key [KitTree.openPalette] uses by default. */
public const val PALETTE_KEY: String = "soulkit-palette"

/**
 * The full-screen layer of an open palette: places the panel ([panelW] px, narrower on small screens) centered near the
 * top and closes on a click beside it.
 */
internal class PaletteLayer(private val panelW: Int, private val dismiss: () -> Unit) : Container() {

    init {
        onClick = dismiss
    }

    override val focusable: Boolean get() = false

    override val hoverable: Boolean get() = false

    /** A press beside the panel dismisses; one on the panel is the panel's. */
    override fun wantsPress(px: Float, py: Float): Boolean {
        for (c in kids) if (c.contains(px, py)) return false
        return true
    }

    private fun panelWidth(available: Int): Int = minOf(panelW, (available - 32).coerceAtLeast(0))

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        for (c in kids) measureChild(c, panelWidth(maxW), maxH, ctx)
        return size(maxW, maxH)
    }

    override fun layoutContent(ctx: LayoutContext) {
        val cw = panelWidth(contentW)
        val top = (contentH * 0.11f).roundToInt().coerceIn(16, 100)
        val room = (contentH - top - 16).coerceAtLeast(0)
        for (c in kids) placeChild(c, contentX + (contentW - cw) / 2, contentY + top, cw, minOf(measuredH(c), room), ctx)
    }
}
