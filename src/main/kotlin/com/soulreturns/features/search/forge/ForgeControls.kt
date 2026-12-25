package com.soulreturns.features.search.forge

import com.soulreturns.features.search.StorageSource
import com.soulreturns.features.search.plural
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import kotlin.math.roundToInt

internal const val MARK = 0xFF59DCCB.toInt()

/** An old mark may exceed today's need. Focusing it or stepping up must not erase the excess. */
internal fun markValue(stored: Long, need: Long, typed: String, delta: Int = 0): Long {
    val value = typed.toLongOrNull() ?: if (delta == 0) 0L else stored
    if (delta == 0) return if (value == stored) stored else value.coerceIn(0L, need)
    if (delta > 0) return if (value == stored && stored >= need) stored else minOf(need, value + delta)
    return maxOf(0L, minOf(need, value) + delta)
}

/** Marks edit a live dependency tree: publish a typed number only on commit, not between digits. */
internal class MarkField(
    private val saved: Long,
    private val need: Long,
    private val save: (Long) -> Unit,
) : TextField(saved.toString(), {}) {
    init {
        maxLength = 12
        allow = { it in '0'.code..'9'.code }
        clearable = false
        fieldHeight = 24
        style = Tokens.Type.SMALL
        width = 78
    }

    override fun edited(text: String) = echo(text)

    override fun pointerDown(px: Float, py: Float, button: Int): Boolean {
        val selected = model.anchor != model.caret
        val drag = super.pointerDown(px, py, button)
        if (!selected && button == Keys.MOUSE_LEFT) applyEdit { it.selectAll(); true }
        return drag
    }

    override val capturesKeys: Boolean get() = true

    override fun key(key: Int, modifiers: Int): Boolean {
        if (key != Keys.ESCAPE) return super.key(key, modifiers)
        applyEdit { it.reset(value); true }
        tree?.setFocus(null, false)
        return true
    }

    override fun submitted(): Boolean {
        tree?.setFocus(null, false)
        return true
    }

    override fun blurred() {
        val next = markValue(saved, need, model.text)
        applyEdit { it.reset(next.toString()); true }
        if (next != saved) save(next)
    }

    override fun stepKey(dir: Int, modifiers: Int): Boolean {
        val delta = if (modifiers and Keys.SHIFT != 0) dir * 10 else dir
        val next = markValue(saved, need, model.text, delta)
        applyEdit { it.replaceAll(next.toString()); it.selectAll(); true }
        if (next != saved) save(next)
        return true
    }

    override fun wheel(dy: Float) = state.focused && dy != 0f && stepKey(if (dy > 0) 1 else -1, 0)
}

internal fun sourceColor(source: String): Int = if (source == "purse" || source == "bank") ForgeOwned.COIN_COLOR
    else ForgeOwned.source(source)?.color ?: Tokens.Text.DIM

/** Multi-source stock in units of the top form. Stripes distinguish player marks from observed stock. */
internal class StockBar(
    private val owned: OwnedSnapshot,
    private val found: Map<String, Double>,
    private val marked: Double,
    private val need: Long,
) : Node() {
    override fun measureContent(maxW: Int, maxH: Int, ctx: LayoutContext) = size(0, 5)

    override fun drawSelf(d: KitDraw) {
        d.panel(x, y, x + w, y + h, Tokens.Radius.PILL, Tokens.Surface.CONTROL)
        if (need <= 0L) return
        var share = 0.0
        var start = x
        for ((id, count) in found) {
            if (count <= 0.0) continue
            val parts = owned.bySource(id)
            val total = parts.sumOf { it.count }
            if (total <= 0) continue
            for (p in parts) {
                share = minOf(1.0, share + (count / need) * p.count / total)
                val end = x + (share * w).roundToInt()
                if (end > start) slice(d, start, end, sourceColor(p.source))
                start = end
            }
        }
        if (marked <= 0) return
        val end = x + (minOf(1.0, share + marked / need) * w).roundToInt()
        if (end <= start) return
        slice(d, start, end, 0xFF26645E.toInt())
        while (start < end) {
            slice(d, start, minOf(end, start + 3), MARK)
            start += 6
        }
    }

    private fun slice(d: KitDraw, start: Int, end: Int, tint: Int) {
        SoulPanel.slice(d.g, x, y, x + w, y + h, Tokens.Radius.PILL, start, y, end, y + h, d.color(tint), d.scissor)
    }
}

internal fun OwnedSnapshot.fetch(recipe: ForgeRecipe, count: Long): String {
    val chests = LinkedHashSet<String>()
    val pages = LinkedHashSet<String>()
    for ((id, per) in recipe.inputs) {
        if (id == ForgeEngine.COINS) continue
        val parts = bySource(id)
        val carried = parts.sumOf {
            if (it.source == "inventory" || (ForgeEngine.FORGE_TAKES_FROM_SACKS && it.source == "sacks")) it.count else 0L
        }
        if (carried >= per * maxOf(count, 1L)) continue
        for (part in parts) {
            if (part.source == "island") for (hit in part.hits) chests += hit.place.key
            if (part.source == "storage") for (hit in part.hits) pages += (hit.place as? StorageSource.Place)?.page?.label ?: hit.place.key
        }
    }
    if (chests.isEmpty() && pages.isEmpty()) return ""
    val places = buildList {
        if (chests.isNotEmpty()) add(plural(chests.size, "island chest"))
        addAll(pages)
    }
    return places.joinToString(", ", limit = 2, truncated = "+${places.size - 2}")
}
