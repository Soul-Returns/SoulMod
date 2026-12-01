package com.soulreturns.features.cosmetics

import com.soulreturns.api.HypixelNetwork
import com.soulreturns.core.events.Events
import com.soulreturns.platform.concurrent.SoulScope
import com.soulreturns.platform.http.BackendAuth
import com.soulreturns.platform.http.BackendAuthenticated
import com.soulreturns.platform.http.BackendResult
import com.soulreturns.platform.realtime.RealtimeClient
import com.soulreturns.platform.realtime.SyncInvalidate
import com.soulreturns.util.MojangUuid
import com.soulreturns.util.SoulLogger
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Keeps [Cosmetics]' store in step with the backend (rule://cosmetics): the catalog, the own state, the
 * watch set of the players around and the realtime events.
 *
 * ### Gating
 * Nothing is requested while the setting is off, on the Hypixel Alpha network, or on a Hypixel connection
 * whose sidebar has not confirmed production yet ([HypixelNetwork.dataset]). Going from inactive to
 * active loads the catalog and the own state; going back wipes every loadout. The cosmetics paths are not
 * on the Alpha allowlist either, so the request layer refuses them there as a second line.
 */
internal object CosmeticsSync {
    private val logger = SoulLogger("Soul/Cosmetics")
    private val store get() = Cosmetics.store

    private const val SCAN_TICKS = 10
    private const val SECOND_TICKS = 20
    private const val CATALOG_STALE_MS = 2L * 60 * 60 * 1000
    private const val CATALOG_STALE_NO_STREAM_MS = 15L * 60 * 1000
    private const val RETRY_BASE_MS = 15_000L
    private const val RETRY_MAX_MS = 5L * 60 * 1000

    internal val planner = WatchPlanner()
    internal val loadouts = LoadoutSync(store)

    @Volatile var active = false
        private set

    /** Bumped by every wipe, so a response that was in flight across one is dropped. */
    private val epoch = AtomicInteger()
    private var lastLevel: Any? = null
    private var tick = 0

    // ------------------------------------------------------------------ own state

    /** `ok`, `signed_out`, `error` or `unknown` (not loaded). */
    @Volatile var meState = "unknown"
        private set
    @Volatile var meError: String? = null
        private set
    @Volatile var owned: List<String> = emptyList()
        private set
    @Volatile var meLoadedAt = 0L
        private set
    private val meBusy = AtomicBoolean()
    private var meFailures = 0
    /** When the own state is fetched again after a failure (epoch ms). */
    @Volatile var meRetryAt = 0L
        private set
    private val meGeneration = AtomicLong()

    // ------------------------------------------------------------------ catalog state

    @Volatile var catalogLastSuccess = 0L
        private set
    @Volatile var catalogError: String? = null
        private set
    @Volatile var catalogRejected = 0
        private set
    /** Why the catalog was last fetched (activated, stale, realtime connected, realtime invalidate, unknown ids …), for the dev status. */
    @Volatile var catalogLastReason: String? = null
        private set
    private val catalogBusy = AtomicBoolean()
    private val catalogRerun = AtomicBoolean()
    private val unknownTrigger = UnknownIdTrigger()
    private var catalogFailures = 0
    @Volatile private var catalogRetryAt = 0L
    private val catalogGeneration = AtomicLong()

    // ------------------------------------------------------------------ diagnostics

    val watchRequests = AtomicLong()
    val watchFailures = AtomicLong()
    @Volatile var lastWatchAt = 0L
        private set
    @Volatile var lastWatchError: String? = null
        private set
    @Volatile var lastRealtimeAt = 0L
        private set
    val realtimeApplied = AtomicLong()
    val realtimeDropped = AtomicLong()
    private val recentWatches = ArrayDeque<Long>()
    @Volatile private var lastStreamSince: java.time.Instant? = null

    fun register() {
        ClientTickEvents.END_CLIENT_TICK.register { mc -> onTick(mc) }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ ->
            val mc = Minecraft.getInstance()
            if (mc.isSameThread) leave() else mc.execute { leave() }
        }
        Events.subscribe<BackendAuthenticated> {
            if (active) {
                scheduleMe(0)
                if (catalogLastSuccess == 0L) scheduleCatalog("authenticated", 0)
            }
        }
        Events.subscribe<SyncInvalidate> { event ->
            if (event.isCatalog() && event.kind == "cosmetics") {
                logger.debug("Catalog invalidate")
                if (active) scheduleCatalog("realtime invalidate", 1_000) else catalogLastSuccess = 0L
            }
        }
        RealtimeClient.onRealtimeEvent("cosmetics-loadout") { event -> onLoadoutEvent(event.topic, event.data) }
        RealtimeClient.onRealtimeEvent("cosmetics-owned") { event ->
            if (active && ownTopic(event.topic)) scheduleMe(0)
        }
    }

    /** The network half of the gate; the setting half is [Cosmetics.enabled]. */
    internal fun networkReady(): Boolean =
        !HypixelNetwork.isAlpha && (HypixelNetwork.current != HypixelNetwork.PRODUCTION || HypixelNetwork.dataset != null)

    /** Whether the players around may be sent to the backend (rule://cosmetics, "Gating"). */
    internal fun watchAllowed(): Boolean = WatchGate.allows(
        HypixelNetwork.current,
        HypixelNetwork.dataset != null,
        BackendAuth.testBearerActive(),
        FabricLoader.getInstance().isDevelopmentEnvironment,
    )

    internal fun selfUuid(): UUID? = try {
        Minecraft.getInstance().user?.profileId
    } catch (_: Throwable) {
        null
    }

    // ------------------------------------------------------------------ lifecycle (client thread)

    private fun onTick(mc: Minecraft) {
        val enabled = Cosmetics.enabled()
        val on = enabled && networkReady()
        if (on != active) {
            active = on
            if (on) activate() else deactivate(keepOwn = enabled)
        }
        if (!on) return
        val level = mc.level
        if (level !== lastLevel) {
            lastLevel = level
            if (level != null) worldChanged() else leave(keepActive = true)
        }
        if (level == null || mc.player == null) return
        tick++
        if (tick % SCAN_TICKS == 0) {
            val known = KnownPlayers.collect(mc)
            store.setNames(known.nameIndex())
            // Off the allowed servers nobody nearby is named: the planner only clears what an earlier server left.
            planner.setDesired(if (watchAllowed()) known.watchOrder() else emptyList())
            sendIfDue()
        }
        if (tick % SECOND_TICKS == 0) everySecond()
    }

    private fun activate() {
        logger.info("Cosmetics on")
        store.bump()
        if (meState != "ok") meRetryAt = 0L
        scheduleMe(0)
        if (System.currentTimeMillis() - catalogLastSuccess > staleAfter()) scheduleCatalog("activated", 0)
    }

    /**
     * Requests stop. [keepOwn] while only the network gate is shut, i.e. every Hypixel server switch until the sidebar
     * confirms production: the own loadout and ownership stay, so the own name cosmetics do not drop out and come back
     * (each such change re-decorates every surface that shows the name).
     */
    private fun deactivate(keepOwn: Boolean) {
        logger.info(if (keepOwn) "Cosmetics paused until the network is confirmed" else "Cosmetics off")
        wipe(keepSelf = keepOwn)
        if (!keepOwn) {
            meState = "unknown"
            owned = emptyList()
        }
        store.bump()
    }

    /** Left the server: everything that came from other players goes. The own state stays for the next join. */
    private fun leave(keepActive: Boolean = false) {
        wipe(keepSelf = true)
        if (!keepActive) lastLevel = null
    }

    private fun wipe(keepSelf: Boolean) {
        epoch.incrementAndGet()
        planner.stop()
        loadouts.clear()
        val self = if (keepSelf) selfUuid() else null
        store.forgetAllBut(self)
        // The own name stays known: chat and the tab list keep showing the own cosmetics across a server switch.
        val selfName = if (self != null) Minecraft.getInstance().user?.name else null
        store.setNames(if (self != null && selfName != null) mapOf(selfName to self) else emptyMap())
    }

    private fun worldChanged() {
        epoch.incrementAndGet()
        planner.worldChanged()
        loadouts.clear()
        store.forgetAllBut(selfUuid())
    }

    /** Dev: the watch set is rebuilt at the next request; [forget] first drops the held loadouts, so the answer is the only source. */
    fun resync(forget: Boolean) {
        if (forget) {
            loadouts.clear()
            store.forgetAllBut(selfUuid())
        }
        planner.requestResync()
    }

    private fun staleAfter(): Long = if (lastStreamSince != null) CATALOG_STALE_MS else CATALOG_STALE_NO_STREAM_MS

    private fun everySecond() {
        val now = System.currentTimeMillis()
        val since = try {
            RealtimeClient.status().connectedSince
        } catch (_: Throwable) {
            null
        }
        if (since != lastStreamSince) {
            lastStreamSince = since
            // Events published while the stream was down are lost: rebuild the watch set and re-read the own state.
            if (since != null) {
                planner.requestResync()
                scheduleMe(0)
                // A catalog invalidate published while the stream was down (or before it first connected) is gone for good.
                scheduleCatalog("realtime connected", 0)
            }
        }
        if (now - catalogLastSuccess > staleAfter() && now >= catalogRetryAt) {
            catalogRetryAt = now + RETRY_BASE_MS
            scheduleCatalog("stale", 0)
        }
        if (meState != "ok" && now >= meRetryAt) {
            meRetryAt = now + RETRY_BASE_MS
            scheduleMe(0)
        }
    }

    // ------------------------------------------------------------------ catalog

    fun scheduleCatalog(reason: String, delayMs: Long) {
        val generation = catalogGeneration.incrementAndGet()
        SoulScope.io.launch {
            if (delayMs > 0) delay(delayMs)
            if (generation != catalogGeneration.get() || !active) return@launch
            logger.debug("Refreshing the catalog ($reason)")
            catalogLastReason = reason
            fetchCatalog()
        }
    }

    /**
     * `GET /cosmetics/catalog` past every cache (`bypassCache`; the catalog has no ETag, so there is no
     * conditional fetch to use). A request made while one is in flight is not dropped: it marks the catalog
     * dirty and the running fetch goes once more, because the running one may have started before the change.
     */
    suspend fun fetchCatalog(): String {
        if (!catalogBusy.compareAndSet(false, true)) {
            catalogRerun.set(true)
            return "already refreshing, will fetch once more after it"
        }
        try {
            var outcome: String
            var rounds = 0
            do {
                catalogRerun.set(false)
                outcome = fetchCatalogOnce()
            } while (catalogRerun.get() && ++rounds <= 2)
            return outcome
        } finally {
            catalogBusy.set(false)
        }
    }

    private suspend fun fetchCatalogOnce(): String {
        val result = CosmeticsBackend.catalog()
        if (result is BackendResult.Ok) {
            val parsed = result.value
            store.setCatalog(parsed.version, parsed.entries)
            catalogLastSuccess = System.currentTimeMillis()
            catalogError = null
            catalogFailures = 0
            catalogRejected = parsed.rejected
            if (parsed.rejected > 0) logger.warn("Catalog: ${parsed.rejected} entr(ies) broke the contract and were skipped")
            return "catalog v${parsed.version}: ${parsed.entries.size} cosmetics"
        }
        val failure = result as BackendResult.Failure
        catalogError = "HTTP ${failure.status}: ${failure.message}"
        catalogFailures++
        catalogRetryAt = System.currentTimeMillis() + backoff(catalogFailures)
        logger.info("Catalog refresh failed: $catalogError")
        return "failed: $catalogError"
    }

    /**
     * Ids the backend named (own state, a watch answer, an event) that the catalog does not hold mean the catalog
     * is stale: refetch it, rate limited by [UnknownIdTrigger]. Any thread. Ignored until a first catalog fetch
     * succeeded (the activation fetch is on its way then).
     */
    internal fun noteIds(ids: Collection<String>) {
        if (!active || catalogLastSuccess == 0L || ids.isEmpty()) return
        val unknown = ids.filterTo(HashSet()) { store.cosmetic(it) == null }
        if (unknown.isEmpty() || !unknownTrigger.shouldRefetch(unknown)) return
        scheduleCatalog("unknown ids ${unknown.take(3)}", 0)
    }

    // ------------------------------------------------------------------ own state

    fun scheduleMe(delayMs: Long) {
        val generation = meGeneration.incrementAndGet()
        SoulScope.io.launch {
            if (delayMs > 0) delay(delayMs)
            if (generation != meGeneration.get() || !active) return@launch
            loadMe()
        }
    }

    /** `GET /cosmetics/me`; the outcome is also in [meState]. */
    suspend fun loadMe(): String {
        if (!meBusy.compareAndSet(false, true)) return "already loading"
        try {
            val startedAt = System.currentTimeMillis()
            val result = CosmeticsBackend.me()
            if (result is BackendResult.Ok) {
                owned = result.value.owned.distinct().sorted()
                noteIds(owned + result.value.equipped.values)
                meState = "ok"
                meError = null
                meFailures = 0
                meLoadedAt = System.currentTimeMillis()
                selfUuid()?.let { loadouts.applyOwn(it, startedAt, result.value.equipped) }
                return "ok"
            }
            val failure = result as BackendResult.Failure
            meState = if (failure.status == BackendResult.Failure.NO_AUTH || failure.status == 401) "signed_out" else "error"
            meError = "HTTP ${failure.status}: ${failure.message}"
            meFailures++
            meRetryAt = System.currentTimeMillis() + backoff(meFailures)
            return meError!!
        } finally {
            meBusy.set(false)
        }
    }

    private fun backoff(failures: Int): Long = minOf(RETRY_MAX_MS, RETRY_BASE_MS shl (failures - 1).coerceIn(0, 10))

    class EquipOutcome(val ok: Boolean, val message: String)

    /** Equip [id] in [slot] (null unequips). Applied locally only after the backend's answer. */
    suspend fun equip(slot: String, id: String?): EquipOutcome {
        if (!active) return EquipOutcome(false, "Cosmetics are not active right now.")
        val result = CosmeticsBackend.equip(slot, id)
        if (result is BackendResult.Ok) {
            val equipped = CosmeticCodec.parseEquipped(result.value) ?: return EquipOutcome(false, "The backend's answer had no loadout.")
            selfUuid()?.let {
                loadouts.markFresh(it)
                store.setLoadout(it, equipped)
                noteIds(equipped.values)
            }
            return EquipOutcome(true, "ok")
        }
        val failure = result as BackendResult.Failure
        val text = failure.message
        val message = when {
            failure.status == BackendResult.Failure.NO_AUTH || failure.status == 401 -> "You are not signed in to the Soul backend."
            failure.status == 429 -> "Slow down a little, then try again."
            failure.status == BackendResult.Failure.TRANSPORT || failure.status == BackendResult.Failure.TIMEOUT ->
                "Could not reach the Soul backend. Try again in a moment."
            text.contains("not_owned") -> "You do not own that cosmetic."
            text.contains("wrong_slot") -> "That cosmetic does not go in this slot."
            text.contains("unknown_cosmetic") -> "The backend does not know that cosmetic."
            else -> "Could not change it ($text)."
        }
        return EquipOutcome(false, message)
    }

    // ------------------------------------------------------------------ watch

    private fun sendIfDue() {
        if (!active || HypixelNetwork.isAlpha) return
        val now = System.currentTimeMillis()
        val request = planner.next(now) ?: return
        val sentEpoch = epoch.get()
        val before = planner.watchedSnapshot()
        val self = selfUuid()
        synchronized(recentWatches) {
            recentWatches.addLast(now)
            while (recentWatches.isNotEmpty() && now - recentWatches.first() > 60_000) recentWatches.removeFirst()
        }
        watchRequests.incrementAndGet()
        lastWatchAt = now
        SoulScope.io.launch {
            val body = WatchRequest(request.add.map(MojangUuid::undashed), request.remove.map(MojangUuid::undashed), request.reset)
            val result = CosmeticsBackend.watch(body)
            if (result is BackendResult.Ok) {
                if (!planner.succeeded(request) || epoch.get() != sentEpoch) return@launch
                lastWatchError = null
                val answered = CosmeticCodec.parseLoadouts(result.value)
                loadouts.onWatchResponse(request, now, answered, before, self)
                noteIds(answered.values.flatMap { it.values })
            } else {
                val failure = result as BackendResult.Failure
                watchFailures.incrementAndGet()
                lastWatchError = "HTTP ${failure.status}: ${failure.message}"
                logger.info("Watch failed: $lastWatchError")
                planner.failed(request, System.currentTimeMillis(), failure.retryAfter?.toMillis())
            }
        }
    }

    /** Watch requests started in the last 60 seconds. */
    fun watchRequestsLastMinute(): Int {
        val now = System.currentTimeMillis()
        return synchronized(recentWatches) { recentWatches.count { now - it <= 60_000 } }
    }

    // ------------------------------------------------------------------ realtime

    private fun onLoadoutEvent(topic: String?, data: kotlinx.serialization.json.JsonObject) {
        if (!active || !ownTopic(topic)) return
        val (uuid, loadout) = CosmeticCodec.parseLoadoutEvent(data) ?: return
        if (loadouts.onEvent(uuid, loadout, selfUuid(), planner::isWatchedOrPending)) {
            noteIds(loadout.values)
            lastRealtimeAt = System.currentTimeMillis()
            realtimeApplied.incrementAndGet()
        } else {
            realtimeDropped.incrementAndGet()
        }
    }

    /** True for the signed-in player's own `user/<uuid>` topic (frames carry no topic, the envelope does); a missing topic is accepted. */
    internal fun ownTopic(topic: String?): Boolean {
        if (topic == null) return true
        val self = selfUuid() ?: return false
        return topic == "user/${MojangUuid.undashed(self)}" || topic == "user/$self"
    }
}
