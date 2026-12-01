package com.soulreturns.features.cosmetics

/**
 * Decides when an id the catalog does not hold (seen in `/cosmetics/me`, a watch answer or a loadout event)
 * should make the client refetch the catalog: the catalog is stale, a cosmetic was added after the last fetch
 * and the invalidate was missed (realtime is not replayed over a reconnect gap, and is not connected at all
 * off Hypixel). Pure, clock passed in.
 *
 * A cosmetic that is truly gone (disabled) stays unknown after every refetch, so the same set of unknown ids
 * triggers at most once per [perSetMs]; sets that keep changing are held to one refetch per [globalMs] overall,
 * so a busy hub cannot turn this into a loop.
 */
internal class UnknownIdTrigger(
    private val clock: () -> Long = System::currentTimeMillis,
    private val perSetMs: Long = PER_SET_MS,
    private val globalMs: Long = GLOBAL_MS,
    private val maxSets: Int = 64,
) {
    private val lastBySet = LinkedHashMap<Set<String>, Long>()
    private var lastAny = Long.MIN_VALUE / 2

    /** True when a refetch should start now for [unknown] (non-empty ids missing from the catalog); records it. */
    @Synchronized
    fun shouldRefetch(unknown: Set<String>): Boolean {
        if (unknown.isEmpty()) return false
        val now = clock()
        if (now - lastAny < globalMs) return false
        val last = lastBySet[unknown]
        if (last != null && now - last < perSetMs) return false
        lastBySet.remove(unknown)
        lastBySet[unknown] = now
        lastAny = now
        while (lastBySet.size > maxSets) lastBySet.remove(lastBySet.keys.first())
        return true
    }

    @Synchronized
    fun clear() {
        lastBySet.clear()
        lastAny = Long.MIN_VALUE / 2
    }

    companion object {
        const val PER_SET_MS = 60_000L
        const val GLOBAL_MS = 10_000L
    }
}
