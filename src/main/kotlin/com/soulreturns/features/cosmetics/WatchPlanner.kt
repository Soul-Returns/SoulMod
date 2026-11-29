package com.soulreturns.features.cosmetics

import java.util.UUID

/**
 * Decides which `POST /cosmetics/watch` goes out next. Pure bookkeeping with the clock passed in, so
 * the debounce, the batch and cap limits, resets and backoff are unit tested without a client.
 *
 * The backend keeps a watch set per watcher: this mirrors it in [watched] (as far as responses confirm).
 * The tracker feeds the players the client sees through [setDesired], most important first; the planner
 * turns the difference into requests of at most [batch] adds and [batch] removes, never closer together
 * than [minIntervalMs], never more than one in flight, never growing the server set past [cap].
 *
 * A request that fails leaves the server's state unknown (it may have applied it), so the next one is a
 * `reset` that rebuilds the set from scratch, after a backoff that grows to [MAX_BACKOFF_MS] (a 429's
 * `Retry-After` counts too).
 */
internal class WatchPlanner(
    private val minIntervalMs: Long = MIN_INTERVAL_MS,
    private val batch: Int = BATCH,
    private val cap: Int = CAP,
) {
    class Request(val add: List<UUID>, val remove: List<UUID>, val reset: Boolean)

    private var desired: List<UUID> = emptyList()
    private val watched = LinkedHashSet<UUID>()
    private var resyncPending = false
    private var serverMayHold = false
    private var inFlight: Request? = null
    private var lastSentAt = Long.MIN_VALUE / 2
    private var blockedUntil = 0L
    private var failures = 0

    /** Players to watch, most important first (in the level before tab-only). Beyond [cap] is dropped. */
    @Synchronized
    fun setDesired(prioritized: List<UUID>) {
        desired = if (prioritized.size <= cap && prioritized.toSet().size == prioritized.size) prioritized else prioritized.distinct().take(cap)
    }

    /** Rebuild the server's set at the next request (stream reconnect). */
    @Synchronized
    fun requestResync() {
        resyncPending = true
    }

    /** A new world: forget what was watched, abandon a request in flight, reset the server's set if it may hold one. */
    @Synchronized
    fun worldChanged() {
        watched.clear()
        desired = emptyList()
        inFlight = null
        resyncPending = serverMayHold
    }

    /** Back to the idle state (setting off, leaving the server). Failure backoff is kept. */
    @Synchronized
    fun stop() {
        worldChanged()
    }

    /** The next request if one is due at [now], marking it in flight. */
    @Synchronized
    fun next(now: Long): Request? {
        if (inFlight != null || now < blockedUntil || now - lastSentAt < minIntervalMs) return null
        val request = build() ?: return null
        inFlight = request
        lastSentAt = now
        return request
    }

    private fun build(): Request? {
        if (resyncPending) {
            if (desired.isEmpty() && !serverMayHold) {
                resyncPending = false
                return null
            }
            return Request(desired.take(batch), emptyList(), reset = true)
        }
        val wanted = desired.toHashSet()
        val toAdd = desired.filter { it !in watched }
        val toRemove = watched.filter { it !in wanted }
        if (toAdd.isEmpty() && toRemove.isEmpty()) return null
        // The server may check the cap before it applies the removes of the same request.
        val room = (cap - watched.size).coerceAtLeast(0)
        val add = toAdd.take(minOf(batch, room))
        val remove = toRemove.take(batch)
        if (add.isEmpty() && remove.isEmpty()) return null
        return Request(add, remove, reset = false)
    }

    /** The backend applied [request]. Ignored when it is no longer the one in flight (a world change abandoned it). */
    @Synchronized
    fun succeeded(request: Request): Boolean {
        if (inFlight !== request) return false
        inFlight = null
        failures = 0
        blockedUntil = 0L
        if (request.reset) {
            watched.clear()
            resyncPending = false
        } else {
            watched.removeAll(request.remove.toSet())
        }
        watched.addAll(request.add)
        serverMayHold = watched.isNotEmpty()
        return true
    }

    /** The request failed: back off, and rebuild the server's set next time since it may or may not have applied it. */
    @Synchronized
    fun failed(request: Request, now: Long, retryAfterMs: Long?): Boolean {
        if (inFlight !== request) return false
        inFlight = null
        failures++
        val backoff = minOf(MAX_BACKOFF_MS, BASE_BACKOFF_MS shl (failures - 1).coerceAtMost(10))
        blockedUntil = now + maxOf(backoff, retryAfterMs ?: 0L)
        resyncPending = true
        serverMayHold = true
        return true
    }

    @Synchronized
    fun isWatchedOrPending(uuid: UUID): Boolean = uuid in watched || inFlight?.add?.contains(uuid) == true

    @Synchronized
    fun watchedSnapshot(): Set<UUID> = LinkedHashSet(watched)

    @Synchronized
    fun status(now: Long): Status = Status(watched.size, desired.size, inFlight != null, resyncPending, failures, (blockedUntil - now).coerceAtLeast(0))

    data class Status(val watched: Int, val desired: Int, val inFlight: Boolean, val resyncPending: Boolean, val failures: Int, val backoffMs: Long)

    companion object {
        const val MIN_INTERVAL_MS = 1_500L
        const val BATCH = 100
        const val CAP = 400
        const val BASE_BACKOFF_MS = 3_000L
        const val MAX_BACKOFF_MS = 60_000L
    }
}

/**
 * Applies loadouts to the [store]: watch responses and realtime events. A realtime event is newer than a
 * watch response that was already on the wire when it arrived, so such a response must not overwrite it.
 */
internal class LoadoutSync(private val store: CosmeticStore, private val clock: () -> Long = System::currentTimeMillis) {
    private val freshAt = java.util.concurrent.ConcurrentHashMap<UUID, Long>()

    /**
     * A `cosmetics-loadout` event. Applied only for [self] or a player [watched] says is watched (or about to
     * be); everything else is dropped so a stale or foreign event never fills the store.
     */
    fun onEvent(uuid: UUID, loadout: Loadout, self: UUID?, watched: (UUID) -> Boolean): Boolean {
        if (uuid != self && !watched(uuid)) return false
        freshAt[uuid] = clock()
        store.setLoadout(uuid, loadout)
        return true
    }

    /** The own loadout from `/cosmetics/me`, unless something newer than [startedAt] (an event, an equip answer) already set it. */
    fun applyOwn(uuid: UUID, startedAt: Long, loadout: Map<String, String>) {
        if ((freshAt[uuid] ?: Long.MIN_VALUE) >= startedAt) return
        store.setLoadout(uuid, loadout)
    }

    /** [uuid]'s state just came from a source newer than any request in flight (an equip answer). */
    fun markFresh(uuid: UUID) {
        freshAt[uuid] = clock()
    }

    /** Apply a successful watch response: the added players' loadouts (absent = nothing), forget the dropped ones. */
    fun onWatchResponse(request: WatchPlanner.Request, startedAt: Long, loadouts: Map<UUID, Loadout>, previouslyWatched: Set<UUID>, self: UUID?) {
        for (uuid in request.add) {
            if ((freshAt[uuid] ?: Long.MIN_VALUE) >= startedAt) continue
            store.setLoadout(uuid, loadouts[uuid] ?: emptyMap())
        }
        val dropped = if (request.reset) previouslyWatched - request.add.toSet() else request.remove.toSet()
        store.forget(dropped, keep = self)
        freshAt.keys.removeAll(dropped)
    }

    fun clear() {
        freshAt.clear()
    }
}

/**
 * Where the watch tracker may name nearby players to the backend: a Hypixel connection whose sidebar confirmed
 * production, or the test setups (the agent test client's test bearer, a development environment). Anywhere
 * else only the own state is used and nothing about the players around is sent.
 */
internal object WatchGate {
    fun allows(network: String, datasetConfirmed: Boolean, testBearer: Boolean, developmentEnvironment: Boolean): Boolean =
        (network == com.soulreturns.api.HypixelNetwork.PRODUCTION && datasetConfirmed) || testBearer || developmentEnvironment
}
