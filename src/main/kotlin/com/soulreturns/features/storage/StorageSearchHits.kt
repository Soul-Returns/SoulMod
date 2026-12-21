package com.soulreturns.features.storage

/**
 * The overlay's search hits, fixed per query (owner, 2026-12-13): a page's hits are taken the first time it is seen with
 * known contents under the current query and then kept, so a page whose matches are taken out keeps its count and its
 * place on the wall (its cells show what they hold now), until the query changes ([query]) or the overlay closes
 * ([clear]). Pages whose contents become known later get their hits when first seen.
 */
internal class StorageSearchHits<K, T> {
    /** One page's hits: [slots] that matched when taken, [count] of them. */
    class Page(private val slots: BooleanArray, val count: Int) {
        fun hadHit(slot: Int): Boolean = slots.getOrElse(slot) { false }

        fun lit(slot: Int, matchesNow: Boolean): Boolean = matchesNow && hadHit(slot)
    }

    var query: String = ""
        private set
    private val pages = HashMap<K, Page>()

    /** Starts over for [text] when it differs from the current query. */
    fun query(text: String) {
        if (text == query) return
        query = text
        pages.clear()
    }

    fun clear() {
        pages.clear()
    }

    /** Hits of [page], fixed from [items] (null: contents unknown, no hits yet) on first sight; null without a query. */
    fun of(page: K, items: List<T>?, matches: (T) -> Boolean): Page? {
        if (query.isEmpty()) return null
        pages[page]?.let { return it }
        if (items == null) return null
        val slots = BooleanArray(items.size) { matches(items[it]) }
        return Page(slots, slots.count { it }).also { pages[page] = it }
    }

    /** Hits of [page] already taken, without taking any. */
    fun peek(page: K): Page? = if (query.isEmpty()) null else pages[page]
}

/** A page emptied after taking a hit keeps its card until the query changes. */
internal fun showStoragePage(keep: Boolean, showEmpty: Boolean, knownEmpty: Boolean, hits: Int, hideMisses: Boolean): Boolean =
    keep || (hits > 0) || (!hideMisses && (showEmpty || !knownEmpty))
