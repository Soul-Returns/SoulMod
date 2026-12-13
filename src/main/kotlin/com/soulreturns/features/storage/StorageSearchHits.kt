package com.soulreturns.features.storage

/**
 * The overlay's search hits, fixed per query (owner, 2026-12-13): a page's hits are taken the first time it is seen with
 * known contents under the current query and then kept, so a matching item taken out of a page leaves its slot lit (with
 * a ghost of the item, [Page.stacks]) and the page keeps its count and its place on the wall, until the query changes
 * ([query]) or the overlay closes ([clear]). Pages whose contents become known later get their hits when first seen.
 */
internal class StorageSearchHits<K, T>(private val copy: (T) -> T) {
    /** One page's hits: [slots] lit, the [stacks] they held then (null where no hit), [count] of them. */
    class Page<T>(val slots: BooleanArray, val stacks: List<T?>, val count: Int) {
        fun lit(slot: Int): Boolean = slot in slots.indices && slots[slot]
    }

    var query: String = ""
        private set
    private val pages = HashMap<K, Page<T>>()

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
    fun of(page: K, items: List<T>?, matches: (T) -> Boolean): Page<T>? {
        if (query.isEmpty()) return null
        pages[page]?.let { return it }
        if (items == null) return null
        val slots = BooleanArray(items.size)
        val stacks = MutableList<T?>(items.size) { null }
        var count = 0
        for (i in items.indices) {
            val item = items[i]
            if (matches(item)) {
                slots[i] = true
                stacks[i] = copy(item)
                count++
            }
        }
        return Page(slots, stacks, count).also { pages[page] = it }
    }

    /** Hits of [page] already taken, without taking any. */
    fun peek(page: K): Page<T>? = if (query.isEmpty()) null else pages[page]
}
