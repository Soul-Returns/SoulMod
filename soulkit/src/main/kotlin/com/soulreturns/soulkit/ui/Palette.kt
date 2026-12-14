package com.soulreturns.soulkit.ui

import com.soulreturns.soulkit.icon.KitIcon
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.motion.Lerp
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.theme.TypeStyle
import net.minecraft.world.item.ItemStack
import java.util.Locale
import kotlin.math.ceil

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
    /** A short text at the row's right end ("✓ added", "In use"), or null. */
    public val note: String? = null,
    /** The [note]'s color (0: dim text). */
    public val noteTint: Int = 0,
    /** A drawing at the row's right, before the [note] (an example of what the item makes), or null. */
    public val preview: PalettePreview? = null,
    /** An item drawn before the title instead of [icon] (a menu's item), or null. */
    public val stack: ItemStack? = null,
    /** What Enter or a click on it does; the palette closes first. */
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
    public fun score(query: String, text: String): Int {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return 0
        val t = text.lowercase(Locale.ROOT)
        if (t == q) return EXACT
        if (t.startsWith(q)) return PREFIX
        var at = t.indexOf(q, 1)
        while (at > 0) {
            if (!Character.isLetterOrDigit(t[at - 1])) return WORD
            at = t.indexOf(q, at + 1)
        }
        var i = 0
        for (c in t) {
            while (i < q.length && q[i] == ' ') i++
            if (i == q.length) break
            if (c == q[i]) i++
        }
        while (i < q.length && q[i] == ' ') i++
        return if (i == q.length) SUBSEQUENCE else -1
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
        val scored = ArrayList<Pair<Int, Int>>(items.size)
        for (i in items.indices) {
            val s = ranker.score(query, items[i])
            if (s >= 0) scored.add(s to i)
        }
        // sortedWith is stable: equal scores keep the given order.
        return scored.sortedWith { a, b -> b.first.compareTo(a.first) }.map { items[it.second] }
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

    internal var revealPending = true
    internal var keyX = Float.NaN
    internal var keyY = Float.NaN
    internal var count = 0
    internal var listHeight = PALETTE_LIST_HEIGHT
    internal var results: List<PaletteItem> = emptyList()
    internal var tree: KitTree? = null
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
        if (count == 0) return
        selected.value = Math.floorMod(selected.peek() + delta, count)
        revealPending = true
        pin(tree)
    }

    /** Remembers where the pointer rests: hovering selects a row again only once it moves. */
    internal fun pin(tree: KitTree?) {
        if (tree == null) return
        keyX = tree.pointerX
        keyY = tree.pointerY
    }
}

/**
 * A search palette's panel (the mock's `.pal`): the search line (icon, field, `Esc` keycap) over grouped results,
 * each row an icon, the title (the matched part lit), an optional tag chip, sub text and shortcut keycap; the selected
 * row shows `Enter`. Up/Down (and Page Up/Down) move the selection, skipping captions, Enter runs it, hovering a row
 * selects it, a click runs it. Decor nodes ([palette]'s `decor`) are laid over the panel's box and drawn between its
 * surface and its content.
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
        d.panel(x + 1, y + SEARCH_H, x1 - 1, y + SEARCH_H + 1, 0f, SEPARATOR)
        val f = foot
        if (f != null) d.panel(x + 1, f.y, x1 - 1, f.y + 1, 0f, SEPARATOR)
    }

    /** Runs the selected item. */
    internal fun runSelected(): Boolean {
        val r = palette.results
        if (r.isEmpty()) return false
        run(r[palette.selected.peek().coerceIn(0, r.size - 1)])
        return true
    }

    private companion object {
        const val RING = 0x17FFFFFF
        const val SEPARATOR = 0x12FFFFFF
    }
}

/** The results column of a palette: scrolls the selected row into view after a keyboard move. */
internal class PaletteList(private val palette: PaletteState) : Flex(false, 0) {
    override fun drawSelf(d: KitDraw) {
        if (!palette.revealPending) return
        palette.revealPending = false
        for (c in kids) {
            if (c is PaletteRow && c.selected) {
                var p = parent
                while (p != null && p !is Scroll) p = p.parent
                if (p is Scroll) p.reveal(c.y, c.y + c.h)
                return
            }
        }
    }
}

/** One palette result row. */
internal class PaletteRow(
    val item: PaletteItem,
    val index: Int,
    val selected: Boolean,
    private val palette: PaletteState?,
    run: (PaletteItem) -> Unit,
) : Node() {
    init {
        onClick = { run(item) }
        label = item.title
    }

    override val radius: Float get() = 8f

    override val focusable: Boolean get() = false

    override fun dynamic(now: Long): Boolean = item.preview?.animated == true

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
        if (note != null) w += GAP + ceil(ctx.textWidth(note, NOTE)).toInt()
        val sc = item.shortcut
        if (sc != null) w += GAP + kbdWidth(sc, ctx)
        if (selected) w += GAP + kbdWidth(ENTER, ctx)
        return size(w, if (tall) H_DETAIL else H)
    }

    override fun minContentWidth(natural: Int, ctx: LayoutContext): Int = PAD * 2 + lead + 40

    override fun drawSelf(d: KitDraw) {
        val t = d.theme
        val p = palette
        // Hovering selects, unless the pointer has not moved since the selection last moved by keyboard.
        val tr = tree
        if (p != null && tr != null && state.hovered && !selected && (tr.pointerX != p.keyX || tr.pointerY != p.keyY)) {
            p.selected.value = index
            p.keyX = Float.NaN
        }
        val hov = state.hover.value(d.now)
        if (selected) {
            d.panel(x, y, x + w, y + h, radius, d.color(t.accent, 0.18f))
        } else if (hov > 0.01f) {
            d.panel(x, y, x + w, y + h, radius, d.color(t.surfaceRowHover, hov))
        }
        val ic = item.icon
        val stack = item.stack
        if (stack != null) {
            drawItem(d, stack, (x + PAD).toFloat(), y + (h - ITEM) / 2f, ITEM)
        } else if (ic != null) {
            d.icon(ic, (x + PAD).toFloat(), y + (h - ICON) / 2f, ICON.toFloat(), if (selected) t.accentLight else t.textDim)
        }
        var right = x + w - PAD
        if (selected) right = kbd(d, ENTER, right) - GAP
        val sc = item.shortcut
        if (sc != null) right = kbd(d, sc, right) - GAP
        val ctx = metrics()
        val note = item.note
        if (note != null) {
            val nw = ceil(ctx.textWidth(note, NOTE)).toInt()
            d.text(note, (right - nw).toFloat(), y + (h - lineHeightOf(NOTE)) / 2f, NOTE, if (item.noteTint != 0) item.noteTint else t.textDim)
            right -= nw + GAP
        }
        val pv = item.preview
        if (pv != null) {
            right -= pv.width
            pv.draw(d, right, y + PREVIEW_INSET, pv.width, h - PREVIEW_INSET * 2)
            right -= GAP
        }
        val tx = x + PAD + lead
        val tag = item.tag
        val tagSpace = if (tag == null) 0 else TAG_GAP + tagWidth(tag, ctx)
        val ty = if (tall) y + TALL_TOP.toFloat() else y + (h - lineHeightOf(TITLE)) / 2f
        val lineH = lineHeightOf(TITLE)
        // The title wins: the sub text takes only what the whole title leaves, ellipsized, and goes when too little is left.
        val titleW = ceil(ctx.textWidth(item.title, TITLE)).toInt()
        val sub = item.sub
        if (sub != null) {
            val room = right - tx - titleW - tagSpace - GAP * 2
            if (room >= MIN_SUB) {
                val shown = Wrap.ellipsize(sub, room, SUB, ctx)
                val sx = right - ctx.textWidth(shown, SUB)
                d.text(shown, sx, ty + (lineH - lineHeightOf(SUB)) / 2f, SUB, t.textDim)
            }
        }
        val title = Wrap.ellipsize(item.title, right - tx - tagSpace, TITLE, ctx)
        val base = if (selected) t.textStrong else t.textBody
        val q = palette?.query?.peek()?.trim().orEmpty()
        val at = if (q.isEmpty() || title != item.title) -1 else title.lowercase(Locale.ROOT).indexOf(q.lowercase(Locale.ROOT))
        if (at < 0) {
            d.text(title, tx.toFloat(), ty, TITLE, base)
        } else {
            // The matched part in the light accent.
            val a = title.substring(0, at)
            val m = title.substring(at, at + q.length)
            var cx = tx.toFloat()
            if (a.isNotEmpty()) d.text(a, cx, ty, TITLE, base)
            cx += ctx.textWidth(a, TITLE)
            d.text(m, cx, ty, TITLE, t.accentLight)
            cx += ctx.textWidth(m, TITLE)
            if (at + q.length < title.length) d.text(title.substring(at + q.length), cx, ty, TITLE, base)
        }
        if (tag != null) {
            val tint = if (item.tagTint != 0) item.tagTint else t.accent
            val cx = tx + ceil(ctx.textWidth(title, TITLE)).toInt() + TAG_GAP
            val tw = tagWidth(tag, ctx)
            val cy = (ty + (lineH - TAG_H) / 2f).toInt()
            d.panel(cx, cy, cx + tw, cy + TAG_H, -1f, d.color(tint, 0.16f))
            d.text(tag, cx + TAG_PAD.toFloat(), cy + (TAG_H - lineHeightOf(TAG)) / 2f, TAG, tint)
        }
        val detail = item.detail
        if (detail != null) {
            d.text(Wrap.ellipsize(detail, right - tx, SUB, ctx), tx.toFloat(), ty + lineH + 1f, SUB, t.textDim)
        }
    }

    private fun tagWidth(tag: String, ctx: LayoutContext): Int = ceil(ctx.textWidth(tag, TAG)).toInt() + TAG_PAD * 2

    /** Draws a keycap ending at [right]; returns its left edge. */
    private fun kbd(d: KitDraw, text: String, right: Int): Int {
        val w = ceil(d.textWidth(text, KBD)).toInt() + 10
        val x0 = right - w
        val y0 = y + (h - 14) / 2
        d.panel(x0, y0, right, y0 + 14, Tokens.Radius.KBD, d.theme.surfaceKbd, d.theme.borderControl)
        d.text(text, x0 + 5f, y0 + (14 - lineHeightOf(KBD)) / 2f, KBD, Lerp.color(d.theme.textDim, d.theme.textSecondary, 0.5f))
        return x0
    }

    private fun kbdWidth(text: String, ctx: LayoutContext): Int = ceil(ctx.textWidth(text, KBD)).toInt() + 10

    private fun metrics(): LayoutContext = tree?.metrics ?: KitText.metrics

    override fun narration(): String = item.title + (item.tag?.let { ", $it" } ?: "") + (item.detail?.let { ", $it" } ?: "") +
        (item.sub?.let { ", $it" } ?: "") + (item.note?.let { ", $it" } ?: "") + (item.shortcut?.let { ", $it" } ?: "")

    companion object {
        val TITLE = TypeStyle(12f, 400, 0f, false, 15f)
        val SUB = TypeStyle(10.5f, 400, 0f, false, 13f)
        val NOTE = TypeStyle(10f, 600, 0f, false, 12.5f)
        val KBD = TypeStyle(9.5f, 600, 0f, false, 12f)
        val TAG = TypeStyle(8.5f, 600, 0.08f, true, 10f)
        const val ENTER = "Enter"
        const val H = 32
        const val H_DETAIL = 44
        const val TALL_TOP = 7
        const val PREVIEW_INSET = 5
        const val PAD = 8
        const val ICON = 14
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
public const val PALETTE_WIDTH: Int = 520

/** The default height in px the palette's result list grows to before it scrolls. */
public const val PALETTE_LIST_HEIGHT: Int = 320
private val SEARCH_STYLE = TypeStyle(14f, 400, 0f, false, 18f)
private val CAPTION_COLOR = 0xFF666A73.toInt()

/**
 * A search palette's panel, inline (what [KitTree.openPalette] shows in its overlay): [items] gives the entries for a
 * query (ranked by [ranker]; return the same list for a fixed set), [state] holds the query and selection, [onRun]
 * runs an item (an overlay closes itself first). [autoFocus] focuses the search field when it first shows. [decor]
 * adds nodes laid over the panel's box and drawn between its surface and its content (an animation pointing at a
 * result, see [PaletteState.rowOf]); they take no input unless they ask for it. [header] goes between the search line
 * and the results (filter chips: keep the filter in a [KitState] and read it in [items]), [footer] under the results
 * behind a hairline (what Enter does, where an item goes). The results grow to [listHeight] px, then scroll. Give it a
 * width (`fixedWidth(520)`; the overlay sizes it to the screen).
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
    state.revision.value
    KitTree.building?.let { state.tree = it }
    state.listHeight = listHeight
    val sel = state.selected.value
    val groups = PaletteRanking.grouped(PaletteRanking.rank(q, items(q), ranker))
    val flat = ArrayList<PaletteItem>()
    for ((_, list) in groups) flat.addAll(list)
    state.results = flat
    state.count = flat.size
    state.rows.clear()
    val selected = if (flat.isEmpty()) 0 else sel.coerceIn(0, flat.size - 1)
    val panel = PalettePanel(state, onRun)
    if (decor != null) KitBuilder(panel.decor).decor()
    KitBuilder(panel.kids).apply {
        row(gap = 10) {
            icon(KitIcons["search"], 16, null)
            add(TextField(q, { text ->
                state.query.value = text
                state.selected.value = 0
                state.revealPending = true
                state.pin(state.tree)
            })).also { f ->
                f.bare = true
                f.placeholder = placeholder
                f.style = SEARCH_STYLE
                f.fieldHeight = SEARCH_H
                f.clearable = false
                f.autoFocus = autoFocus
                f.label = placeholder
                f.onKey = { key, mods -> paletteKey(state, panel, key, mods) }
            }.grow()
            kbd("Esc")
        }.fixedHeight(SEARCH_H).pad(14, 0, 14, 0)
        if (header != null) column(gap = 6) { header() }.pad(12, 10, 12, 4)
        scroll {
            add(PaletteList(state)).also { list ->
                list.padding = Insets(6, 4, 6, 8)
                KitBuilder(list.kids).apply {
                    if (flat.isEmpty()) {
                        text(if (q.isBlank()) "Nothing to search" else "No results for \u201c$q\u201d", Tokens.Type.BODY, Tokens.Text.DIM).pad(8, 10, 8, 10)
                    }
                    var index = 0
                    for ((group, list2) in groups) {
                        if (group.isNotEmpty()) caption(group, CAPTION_COLOR).pad(8, 8, 8, 2)
                        for (item in list2) {
                            add(PaletteRow(item, index, index == selected, state, onRun)).key("r$index").also { state.rows.add(it) }
                            index++
                        }
                    }
                }
            }
        }.limits(maxH = listHeight)
        if (footer != null) row(gap = 12) { footer() }.pad(14, 8, 14, 9).also { panel.foot = it }
    }
    return add(panel)
}

private fun paletteKey(state: PaletteState, panel: PalettePanel, key: Int, modifiers: Int): Boolean {
    if (key == Keys.DOWN || key == Keys.UP) {
        state.move(if (key == Keys.DOWN) 1 else -1)
        return true
    }
    if (key == Keys.PAGE_DOWN || key == Keys.PAGE_UP) {
        val n = (state.listHeight / PaletteRow.H - 1).coerceAtLeast(1)
        val cur = state.selected.peek()
        val target = if (key == Keys.PAGE_DOWN) minOf(state.count - 1, cur + n) else maxOf(0, cur - n)
        state.move(target - cur)
        return true
    }
    if (key == Keys.ENTER || key == Keys.KP_ENTER) return panel.runSelected()
    return false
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
    st.tree = this
    st.pin(this)
    val before = focused
    val tree = this
    open(
        KitOverlay(key, Placement.CENTER, modal = true, scrim = true, blur = true, top = 0, onClose = {
            if (before != null && before.tree === tree) tree.setFocus(before, false)
        }) {
            add(PaletteLayer(width) { tree.close(key) }).also { layer ->
                KitBuilder(layer.kids).apply {
                    palette(st, placeholder, ranker, autoFocus = true, decor = decor, header = header, footer = footer, listHeight = listHeight, onRun = { item ->
                        if (keepOpen(item)) {
                            item.action()
                            st.refresh()
                        } else {
                            tree.close(key)
                            item.action()
                        }
                    }, items = items).enter(Enter(dy = -12f, scale = 0.97f, durationMs = Tokens.Motion.FADE))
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

    override fun newState(): NodeState = PopState()

    override fun accepts(state: NodeState): Boolean = state is PopState

    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext): Long {
        val avail = (maxW - 32).coerceAtLeast(160)
        for (c in kids) {
            measureChild(c, minOf(avail, panelW), maxH, ctx)
            startEntrance(c)
        }
        return size(maxW, maxH)
    }

    private fun startEntrance(c: Node) {
        val s = c.retained ?: return
        val e = c.enter ?: return
        val mine = state as PopState
        if (mine.appeared) return
        mine.appeared = true
        s.enter.snap(0f)
        s.enter.to(1f, e.durationMs, e.easing, e.delayMs)
    }

    override fun layoutContent(ctx: LayoutContext) {
        for (c in kids) {
            val cw = minOf(panelW, contentW - 32).coerceAtLeast(160)
            if (cw != measuredW(c)) measureChild(c, cw, contentH, ctx)
            val top = (contentH * 0.16f).toInt().coerceIn(16, 118)
            placeChild(c, contentX + (contentW - cw) / 2, contentY + top, cw, minOf(measuredH(c), contentH - top - 16), ctx)
        }
    }
}
