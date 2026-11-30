package com.soulreturns.features.cosmetics.cape

/**
 * Values that hold a resource (a GPU texture, a cloth), released through [release] once nothing used them for [idleMs]
 * or, beyond [max] entries, least recently used first. Pure and single-threaded (the render thread owns it).
 */
internal class IdleCache<K, V : Any>(
    private val idleMs: Long,
    private val max: Int,
    private val release: (V) -> Unit,
) {
    private class Slot<V>(val value: V, var used: Long)

    // Access order: the eldest entry is the least recently used.
    private val map = LinkedHashMap<K, Slot<V>>(16, 0.75f, true)

    val size: Int get() = map.size

    /** The value for [key], marked as used at [now]; null when there is none. */
    fun get(key: K, now: Long): V? {
        val slot = map[key] ?: return null
        slot.used = now
        return slot.value
    }

    /** Stores [value] (releasing one it replaces), then evicts the least recently used beyond [max]. */
    fun put(key: K, value: V, now: Long) {
        map.put(key, Slot(value, now))?.let { if (it.value !== value) release(it.value) }
        while (map.size > max) {
            val eldest = map.entries.iterator().next()
            map.remove(eldest.key)
            release(eldest.value.value)
        }
    }

    /** Releases every value not used since [now] - [idleMs]. */
    fun sweep(now: Long) {
        val it = map.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (now - e.value.used > idleMs) {
                it.remove()
                release(e.value.value)
            }
        }
    }

    fun remove(key: K) {
        map.remove(key)?.let { release(it.value) }
    }

    fun clear() {
        val values = map.values.map { it.value }
        map.clear()
        values.forEach(release)
    }

    fun values(): Collection<V> = map.values.map { it.value }
}
