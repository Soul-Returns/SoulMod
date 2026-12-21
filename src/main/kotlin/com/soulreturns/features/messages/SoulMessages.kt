package com.soulreturns.features.messages

import com.soulreturns.api.HypixelNetwork
import com.soulreturns.config.cfg
import com.soulreturns.core.events.Events
import com.soulreturns.data.hypixel.PlayerIdentityResolver
import com.soulreturns.data.model.ChatMessage
import com.soulreturns.platform.concurrent.SoulScope
import com.soulreturns.platform.http.BackendAuthenticated
import com.soulreturns.platform.http.BackendResult
import com.soulreturns.platform.realtime.RealtimeClient
import com.soulreturns.stats.PlayerDataset
import com.soulreturns.util.MojangUuid
import com.soulreturns.util.SoulLogger
import com.soulreturns.util.toLegacyText
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.minecraft.client.Minecraft
import java.nio.file.Path
import java.time.Instant
import java.util.Locale

/**
 * Direct messages (spec `mocks/chat/`, SkyBackend README "Soul direct messages").
 *
 * - **Soul messages**: when both players use SoulMod, a message goes through the backend (links and images work)
 *   and shows as a normal chat line in Hypixel's form, `From <rank name> 🔒: text` / `To …`, added through vanilla's
 *   chat so the Soul chat files it under Messages. Incoming ones arrive as the realtime `message` event; your own
 *   from another instance show as `To …`. They always show, whatever the settings.
 * - **Routing** (`messages.throughSoul`, default off): `/msg`, `/w`, `/tell`, `/message` and `/r` to a SoulMod user
 *   go through Soul; everything else, and every case Soul cannot answer, goes to Hypixel untouched.
 * - **Hypixel `/msg`** lines are only read: kept in [DmHistoryStore] on this instance for the Messages window, never
 *   blocked, filtered, rewritten or sent anywhere.
 * - **PIN**: a locked instance (423) gets one chat hint instead of failing silently; the window shows the lock screen.
 *
 * Client thread unless noted.
 */
object SoulMessages {
    private val logger = SoulLogger("Soul/Messages")

    /** A partner's thread as loaded from the backend, oldest first. */
    class Thread {
        val messages = ArrayList<DmMessage>()
        var hasMore = false
        var loading = false
        var loaded = false
        var error: String? = null
    }

    // ---------------------------------------------------------------- state

    /** `GET /messages/status`; null until known. */
    var status: DmStatus? = null
        private set

    /** Soul conversations from the backend, newest first. */
    var conversations: List<DmConversation> = emptyList()
        private set
    var conversationsLoaded = false
        private set
    internal var conversationsFailed = false
        private set
    private var conversationsJob: Job? = null

    private val threads = HashMap<String, Thread>()
    private val names = HashMap<String, String>()
    private val uuidsByName = HashMap<String, String>()
    private val displays = HashMap<String, String>()
    private val soulUsers = java.util.concurrent.ConcurrentHashMap<String, Pair<Boolean, Long>>()
    private val seen = LinkedHashSet<Long>()
    private val pendingLines = ArrayList<DmMessage>()

    /** The uuid of whoever sent the newest Soul message, and when; the newest Hypixel `From` line's time. */
    private var lastSoulFrom: String? = null
    private var lastSoulFromAt = 0L
    private var lastHypixelFromAt = 0L

    /** While true, [intercept] lets a command through: Soul itself is handing it to the server. */
    private var bypass = false

    /** The lock hint went to chat in this lock episode. */
    private var lockHinted = false

    /**
     * What the backend holds as this token's receiving flag (`PUT /messages/receiving`); null = unknown (a new token
     * has none). Only a player with a live token and the flag set counts as a Soul user, so an old mod, or a player
     * with `messages.throughSoul` off, never gets Soul messages. [receivingEpoch] counts authentications: an answer
     * for an older token is dropped.
     */
    private var receivingReported: Boolean? = null
    private var receivingEpoch = 0
    private var receivingJob: Job? = null
    private var receivingRetryAt = 0L

    /** The player whose conversation the Messages window shows, for read marks: both of their histories count. */
    class Viewing(val uuid: String?, val name: String) {
        fun matches(uuid: String?, name: String?): Boolean =
            (uuid != null && uuid == this.uuid) || (name != null && name.equals(this.name, ignoreCase = true))
    }

    var viewing: Viewing? = null

    /** Bumped on every change the window draws from. */
    var revision = 0
        private set

    private const val SOUL_USER_TTL_MS = 60_000L
    private const val SOUL_USER_STALE_MS = 300_000L
    private const val PROBE_RETRY_MS = 15_000L
    private const val RECEIVING_RETRY_MS = 30_000L
    private const val DECIDE_TIMEOUT_MS = 4_000L
    private const val MAX_SEEN = 2048

    // ---------------------------------------------------------------- history store

    private var history = DmHistoryStore(PlayerDataset.file(HISTORY_FILE))
    private var historyLoaded = false
    private var stopping = false
    private var ticks = 0
    private var saveJob: Job? = null
    private const val HISTORY_FILE = "messages.json"

    fun register() {
        RealtimeClient.onRealtimeEvent("message") { event -> onClient { onMessageEvent(event.topic, event.data) } }
        RealtimeClient.onRealtimeEvent("message_read") { event -> onClient { onReadEvent(event.topic, event.data) } }
        Events.subscribe<BackendAuthenticated> {
            onClient {
                receivingEpoch++
                receivingReported = null
                receivingRetryAt = 0L
            }
            refreshStatus()
        }
        Events.subscribe<ChatMessage> { onChat(it) }
        PlayerDataset.attach(
            object : PlayerDataset.Store {
                override fun flush() = history.flush()

                override fun open(dataset: String) = openHistory()
            },
        )
        openHistory()
        ClientTickEvents.END_CLIENT_TICK.register {
            if (++ticks % 20 != 0) return@register
            syncReceiving()
            if (historyLoaded && !stopping && history.hasChanges() && PlayerDataset.writable() && saveJob?.isActive != true) {
                val store = history
                saveJob = SoulScope.io.launch { store.flush() }
            }
        }
        ClientLifecycleEvents.CLIENT_STOPPING.register {
            stopping = true
            history.flush()
        }
    }

    private fun openHistory() {
        val next = DmHistoryStore(PlayerDataset.file(HISTORY_FILE))
        history = next
        historyLoaded = false
        SoulScope.io.launch {
            next.load()
            onClient {
                if (history !== next) return@onClient
                historyLoaded = true
                revision++
            }
        }
    }

    fun selfUuid(): String? = try {
        Minecraft.getInstance().user?.profileId?.let(MojangUuid::undashed)
    } catch (_: Throwable) {
        null
    }

    private fun onClient(block: () -> Unit) {
        val mc = Minecraft.getInstance()
        if (mc.isSameThread) block() else mc.execute(block)
    }

    // ---------------------------------------------------------------- lock

    /** A PIN is set and this instance has not entered it. */
    fun locked(): Boolean = status?.let { it.pinSet && !it.unlocked } == true

    private var statusJob: Job? = null

    /**
     * Keeps the backend's receiving flag equal to `messages.throughSoul`: once per token (the first sync after every
     * authenticate or token refresh, cached bearers included) and whenever the toggle changes. Client tick, 1 s grid.
     */
    private fun syncReceiving() {
        if (HypixelNetwork.isAlpha || receivingJob?.isActive == true) return
        val want = cfg.messages.throughSoul
        if (want == receivingReported || System.currentTimeMillis() < receivingRetryAt) return
        val epoch = receivingEpoch
        receivingJob = SoulScope.io.launch {
            val reply = MessagesApi.setReceiving(want)
            onClient {
                if (!reply.ok) {
                    receivingRetryAt = System.currentTimeMillis() + RECEIVING_RETRY_MS
                } else if (epoch == receivingEpoch) {
                    receivingReported = want
                }
            }
        }
    }

    fun refreshStatus(then: (() -> Unit)? = null) {
        statusJob = SoulScope.io.launch {
            val reply = MessagesApi.status()
            onClient {
                reply.value?.let { setStatus(it) }
                then?.invoke()
            }
        }
    }

    /** [status], asking the backend once when it is not known yet (the settings' PIN rows). */
    fun statusOrFetch(): DmStatus? {
        if (status == null && statusJob?.isActive != true && System.currentTimeMillis() - statusAskedAt > 30_000) {
            statusAskedAt = System.currentTimeMillis()
            refreshStatus()
        }
        return status
    }

    private var statusAskedAt = 0L

    private fun setStatus(next: DmStatus) {
        val wasLocked = locked()
        status = next
        if (!locked()) lockHinted = false
        if (wasLocked && !locked()) {
            conversationsLoaded = false
            threads.clear()
            DmImages.forgetFailures()
            refreshConversations()
        }
        revision++
    }

    /** A call answered 423: this instance is locked. One chat hint per lock episode. */
    private fun onLocked() {
        setStatus(DmStatus(pinSet = true, unlocked = false))
        if (lockHinted) return
        lockHinted = true
        DmChat.lockHint()
    }

    /** Enter the PIN on this instance; [done] gets null on success, else the text to show. */
    fun unlock(pin: String, done: (String?) -> Unit) {
        SoulScope.io.launch {
            val reply = MessagesApi.unlock(pin)
            onClient {
                if (reply.ok) {
                    setStatus(DmStatus(pinSet = true, unlocked = true))
                    done(null)
                } else {
                    done(pinError(reply))
                }
            }
        }
    }

    /** Set or change the PIN (4 to 8 digits). */
    fun setPin(pin: String, done: (String?) -> Unit) {
        SoulScope.io.launch {
            val reply = MessagesApi.setPin(pin)
            onClient {
                if (reply.ok) {
                    setStatus(DmStatus(pinSet = true, unlocked = true))
                    done(null)
                } else {
                    if (reply.locked) setStatus(DmStatus(pinSet = true, unlocked = false))
                    done(pinError(reply))
                }
            }
        }
    }

    fun removePin(done: (String?) -> Unit) {
        SoulScope.io.launch {
            val reply = MessagesApi.removePin()
            onClient {
                if (reply.ok) {
                    setStatus(DmStatus(pinSet = false, unlocked = true))
                    done(null)
                } else {
                    if (reply.locked) setStatus(DmStatus(pinSet = true, unlocked = false))
                    done(pinError(reply))
                }
            }
        }
    }

    private fun pinError(reply: MessagesApi.Reply<*>): String {
        val error = reply.error
        return if (error == "wrong_pin") {
            val left = MessagesApi.attemptsLeft(reply)
            if (left != null) "Wrong PIN. $left ${if (left == 1) "try" else "tries"} left." else "Wrong PIN."
        } else if (error == "too_many_attempts") {
            "Too many wrong PINs. Try again in ${reply.retryAfterS ?: 900} s."
        } else if (error == "invalid_pin") {
            "The PIN is 4 to 8 digits."
        } else if (reply.locked) {
            "This instance is locked: enter your PIN first."
        } else {
            failureText(reply)
        }
    }

    fun failureText(reply: MessagesApi.Reply<*>): String =
        if (reply.status == BackendResult.Failure.NO_AUTH) {
            "Not signed in to Soul."
        } else if (reply.status == BackendResult.Failure.ALPHA_BLOCKED) {
            "Not available on the Hypixel Alpha network."
        } else if (reply.status == 429) {
            "Too fast. Try again in ${reply.retryAfterS ?: 60} s."
        } else if (reply.status < 0 || reply.status >= 500) {
            "Soul's server can't be reached right now."
        } else {
            "Something went wrong (${reply.error ?: reply.status})."
        }

    // ---------------------------------------------------------------- names

    /** The partner's name as last seen, null when unknown. */
    fun name(uuid: String): String? = names[uuid]

    /** The rank-colored name for [name] as Hypixel last showed it, else the name in gray. */
    fun display(name: String): String {
        val key = name.lowercase(Locale.ROOT)
        return displays[key] ?: selfUuid()?.let { history.read(it).conversations[key]?.display?.takeIf(String::isNotEmpty) }
            ?: HypixelDmLines.plainDisplay(name)
    }

    /** Friends already supply a UUID, including when there is no conversation or tab-list entry yet. */
    internal fun remember(uuid: String, name: String) {
        if (name.isEmpty() || !MojangUuid.isUndashed(uuid)) return
        names[uuid] = name
        uuidsByName[name.lowercase(Locale.ROOT)] = uuid
    }

    private fun tabListUuid(name: String): String? {
        val info = Minecraft.getInstance().connection?.getPlayerInfo(name) ?: return null
        val id = info.profile.id() ?: return null
        return if (id.version() == 4) MojangUuid.undashed(id) else null
    }

    private fun tabListName(uuid: String): String? {
        val id = MojangUuid.parse(uuid) ?: return null
        return Minecraft.getInstance().connection?.getPlayerInfo(id)?.profile?.name()
    }

    /** Online in this lobby (its tab list). */
    fun inTabList(uuid: String): Boolean = tabListName(uuid) != null

    private fun knownUuid(name: String): String? =
        uuidsByName[name.lowercase(Locale.ROOT)] ?: tabListUuid(name) ?: PlayerIdentityResolver.cached(name)?.uuidUndashed

    // ---------------------------------------------------------------- routing

    /**
     * `ClientPacketListener.sendCommand` before anything else: true when Soul takes [command] over (sent through
     * Soul, or held while Soul works out whether the player uses SoulMod and then handed to the server as typed).
     */
    @JvmStatic
    fun intercept(command: String): Boolean {
        if (bypass || !cfg.messages.throughSoul || HypixelNetwork.isAlpha) return false
        val dm = DmCommands.parse(command) ?: return false
        val self = selfUuid() ?: return false
        if (dm is DmCommand.Reply) {
            val target = lastSoulFrom ?: return false
            if (lastHypixelFromAt > lastSoulFromAt) return false
            sendThroughSoul(target, names[target] ?: return false, dm.text, emptyList(), null)
            return true
        }
        val to = dm as DmCommand.To
        val uuid = knownUuid(to.name)
        if (uuid == self) return false
        val known = uuid?.let(::cachedSoulUser)
        if (known == false) return false
        if (known == true) {
            sendThroughSoul(uuid, names[uuid] ?: to.name, to.text, emptyList(), null)
            return true
        }
        SoulScope.io.launch {
            val decided = withTimeoutOrNull(DECIDE_TIMEOUT_MS) {
                val id = uuid ?: PlayerIdentityResolver.resolve(to.name)?.uuidUndashed
                if (id == null || id == self) null else if (checkSoulUser(id) == true) id else null
            }
            onClient {
                if (decided != null) sendThroughSoul(decided, names[decided] ?: to.name, to.text, emptyList(), null) else handToServer(command)
            }
        }
        return true
    }

    /** Sends [command] to the server exactly as typed, past [intercept]. */
    fun handToServer(command: String) {
        val connection = Minecraft.getInstance().connection ?: return
        bypass = true
        try {
            connection.sendCommand(command)
        } finally {
            bypass = false
        }
    }

    private fun cachedSoulUser(uuid: String): Boolean? {
        val (soul, at) = soulUsers[uuid] ?: return null
        return if (System.currentTimeMillis() - at < SOUL_USER_TTL_MS) soul else null
    }

    /** Off the client thread: whether [uuid] can receive Soul messages now; null when Soul could not answer. */
    private suspend fun checkSoulUser(uuid: String): Boolean? {
        val reply = MessagesApi.soulUsers(listOf(uuid))
        val users = reply.value ?: return null
        val soul = uuid in users.soulUsers
        onClient { soulUsers[uuid] = soul to System.currentTimeMillis() }
        return soul
    }

    private val probing = HashSet<String>()
    private val probeRetryAt = HashMap<String, Long>()

    /**
     * For the window: whether [name] can receive Soul messages right now (`POST /messages/soul-users`, cached for
     * 60 s); null while unknown. Never answers from whether a conversation exists. An expired answer keeps showing for
     * a few minutes while it is checked again (a send never trusts it, see [sendFromWindow]); a missing or failed
     * check is retried every 15 s.
     */
    fun soulStatus(name: String, uuid: String? = null): Boolean? {
        val id = uuid ?: knownUuid(name)
        val entry = id?.let { soulUsers[it] }
        val now = System.currentTimeMillis()
        if (entry != null && now - entry.second < SOUL_USER_TTL_MS) return entry.first
        startProbe(name, id)
        return if (entry != null && now - entry.second < SOUL_USER_STALE_MS) entry.first else null
    }

    private fun startProbe(name: String, uuid: String?) {
        val key = name.lowercase(Locale.ROOT)
        if (key in probing || System.currentTimeMillis() < (probeRetryAt[key] ?: 0L)) return
        probing += key
        SoulScope.io.launch {
            val id = uuid ?: PlayerIdentityResolver.resolve(name)?.uuidUndashed
            val soul = if (id == null) null else checkSoulUser(id)
            onClient {
                if (id != null) remember(id, name)
                probing -= key
                if (soul == null) probeRetryAt[key] = System.currentTimeMillis() + PROBE_RETRY_MS else probeRetryAt.remove(key)
                revision++
            }
        }
    }

    /**
     * A send from the Messages window. Whether the partner is a Soul user is decided by the current check, never by
     * an existing conversation: a fresh answer is used as it is; otherwise the check runs first (at most 4 s). A Soul
     * user gets the message through Soul ([sendThroughSoul]); anyone else, or when the check fails, gets the
     * whisper `w <name> <text>` on Hypixel. [images] only travel through Soul: with some, the Hypixel route sends nothing and
     * reports it.
     * [done] gets null on success, else the error to show.
     */
    fun sendFromWindow(name: String, uuid: String?, text: String, images: List<Outgoing>, done: (String?) -> Unit) {
        val self = selfUuid()
        val id = uuid ?: knownUuid(name)
        val known = id?.let(::cachedSoulUser)
        if (id != null && known == true && id != self) {
            sendThroughSoul(id, names[id] ?: name, text, images, done)
            return
        }
        if (known == false || id != null && id == self) {
            sendPlain(name, text, images.isNotEmpty(), done)
            return
        }
        SoulScope.io.launch {
            val soulId = withTimeoutOrNull(DECIDE_TIMEOUT_MS) {
                val resolved = id ?: PlayerIdentityResolver.resolve(name)?.uuidUndashed
                if (resolved == null || resolved == self) null else if (checkSoulUser(resolved) == true) resolved else null
            }
            onClient {
                if (soulId != null) sendThroughSoul(soulId, names[soulId] ?: name, text, images, done) else sendPlain(name, text, images.isNotEmpty(), done)
            }
        }
    }

    private fun sendPlain(name: String, text: String, hasImages: Boolean, done: (String?) -> Unit) {
        if (hasImages) {
            done("$name doesn't use SoulMod right now. Images only go through Soul, so nothing was sent.")
            return
        }
        if (text.isBlank()) {
            done(null)
            return
        }
        if (!DmFallback.fits(name, text)) {
            done("Hypixel messages are at most ${DmFallback.maxText(name)} characters here.")
            return
        }
        handToServer(DmFallback.command(name, text))
        done(null)
    }

    /** An image picked for a Soul message: a local PNG or JPEG. */
    class Outgoing(val path: Path, val name: String)

    /**
     * Sends through Soul: uploads [images] first, then the message. When Soul did not take a text-only message (the
     * partner no longer receives through Soul, Soul unreachable or failing) it goes to the server as `/w <name> <text>`
     * instead ([DmFallback], `w <name> <text>`); one with images gets an error. [done] (window sends) gets null on success or fallback,
     * else the error to show; without it errors go to chat.
     */
    fun sendThroughSoul(uuid: String, name: String, text: String?, images: List<Outgoing>, done: ((String?) -> Unit)?) {
        remember(uuid, name)
        SoulScope.io.launch {
            val ids = ArrayList<String>()
            for (image in images) {
                val prepared = DmImages.prepareUpload(image.path)
                if (prepared.error != null) {
                    onClient { report("${image.name}: ${prepared.error}", done) }
                    return@launch
                }
                val uploaded = MessagesApi.upload(image.name, prepared.mime!!, prepared.bytes!!)
                if (!uploaded.ok) {
                    onClient {
                        if (uploaded.locked) onLocked()
                        report(if (uploaded.error == "file_too_large") "${image.name} is larger than 8 MB." else if (uploaded.error == "invalid_image") "${image.name} is not a PNG or JPEG of at most 8192 px a side." else failureText(uploaded), done)
                    }
                    return@launch
                }
                ids += uploaded.value!!.id
            }
            val body = text?.takeIf { it.isNotBlank() }
            val reply = MessagesApi.send(uuid, body, ids)
            onClient { onSent(reply, uuid, name, body, images.isNotEmpty(), done) }
        }
    }

    private fun onSent(reply: MessagesApi.Reply<DmMessage>, uuid: String, name: String, text: String?, hasImages: Boolean, done: ((String?) -> Unit)?) {
        val message = reply.value
        if (message != null) {
            soulUsers[uuid] = true to System.currentTimeMillis()
            deliver(message)
            done?.invoke(null)
            return
        }
        val route = DmFallback.route(reply, text != null, hasImages, text != null && DmFallback.fits(name, text))
        if (route == DmFallback.Route.HYPIXEL) {
            soulUsers.remove(uuid)
            handToServer(DmFallback.command(name, text!!))
            done?.invoke(null)
            return
        }
        if (reply.error == "not_soul_user") soulUsers.remove(uuid)
        if (reply.locked) {
            onLocked()
            done?.invoke("Locked on this instance: enter your PIN.")
            return
        }
        var shown = if (reply.error == "blocked") {
            "You can't message $name."
        } else if (reply.error == "not_soul_user") {
            "$name doesn't use SoulMod right now."
        } else if (reply.error == "text_too_long") {
            "Messages are at most ${MessagesApi.MAX_TEXT} characters."
        } else {
            failureText(reply)
        }
        if (DmFallback.wantsHypixel(reply)) {
            shown += if (hasImages) " Images only go through Soul, so nothing was sent." else " It is too long for Hypixel (at most ${DmFallback.maxText(name)} characters), so nothing was sent."
        }
        report(shown, done)
    }

    private fun report(text: String, done: ((String?) -> Unit)?) {
        if (done != null) done(text) else DmChat.error(text)
    }

    // ---------------------------------------------------------------- delivery

    /** A Soul message to show: chat line, thread, conversation list. Each message once. */
    private fun deliver(message: DmMessage) {
        if (!seen.add(message.id)) return
        if (seen.size > MAX_SEEN) seen.iterator().let { it.next(); it.remove() }
        val self = selfUuid() ?: return
        val outgoing = message.from == self
        val partner = if (outgoing) message.to else message.from
        threads[partner]?.let { thread -> if (thread.loaded && thread.messages.none { it.id == message.id }) thread.messages += message }
        val viewed = viewing?.matches(partner, names[partner]) == true
        val index = conversations.indexOfFirst { it.player.uuid == partner }
        val old = conversations.getOrNull(index)
        val unread = if (outgoing || viewed) old?.unread ?: 0 else (old?.unread ?: 0) + 1
        val entry = DmConversation(DmPlayer(partner, names[partner] ?: old?.player?.name ?: ""), message, unread)
        conversations = listOf(entry) + conversations.filterIndexed { i, _ -> i != index }
        if (!outgoing) {
            lastSoulFrom = partner
            lastSoulFromAt = System.currentTimeMillis()
            if (viewed) markRead(partner)
        }
        revision++
        val name = names[partner] ?: tabListName(partner)?.also { remember(partner, it) }
        if (name == null) {
            pendingLines += message
            refreshConversations()
            return
        }
        DmChat.soulLine(outgoing, display(name), name, message)
    }

    private fun onMessageEvent(topic: String?, data: JsonObject) {
        val self = selfUuid() ?: return
        if (topic != "user/$self") return
        val message = try {
            MessagesApi.json.decodeFromJsonElement(DmMessage.serializer(), data["message"] ?: return)
        } catch (t: Throwable) {
            logger.warn("Dropped a malformed message event: ${t.message}")
            return
        }
        if (message.id <= 0) return
        if (locked()) {
            if (message.from != self && !lockHinted) {
                lockHinted = true
                DmChat.lockHint()
            }
            return
        }
        deliver(message)
    }

    private fun onReadEvent(topic: String?, data: JsonObject) {
        val self = selfUuid() ?: return
        if (topic != "user/$self") return
        val reader = (data["player"] as? JsonPrimitive)?.content?.let(MojangUuid::undashedOrNull) ?: return
        val upTo = (data["upTo"] as? JsonPrimitive)?.longOrNull ?: return
        val thread = threads[reader] ?: return
        val now = Instant.now().toString()
        for (i in thread.messages.indices) {
            val m = thread.messages[i]
            if (m.from == self && m.id <= upTo && m.readAt == null) thread.messages[i] = m.copy(readAt = now)
        }
        revision++
    }

    // ---------------------------------------------------------------- loading for the window

    fun refreshConversations() {
        if (conversationsJob?.isActive == true) return
        conversationsFailed = false
        conversationsJob = SoulScope.io.launch {
            val reply = MessagesApi.conversations()
            onClient {
                val body = reply.value
                if (body == null) {
                    if (reply.locked) setStatus(DmStatus(pinSet = true, unlocked = false))
                    else conversationsFailed = true
                    revision++
                    return@onClient
                }
                for (c in body.conversations) remember(c.player.uuid, c.player.name)
                conversations = body.conversations
                conversationsLoaded = true
                val waiting = pendingLines.toList()
                pendingLines.clear()
                for (m in waiting) {
                    val partner = if (m.from == selfUuid()) m.to else m.from
                    val name = names[partner] ?: continue
                    DmChat.soulLine(m.from == selfUuid(), display(name), name, m)
                }
                revision++
            }
        }
    }

    /** The thread with [uuid], loading its newest page on first use. */
    fun thread(uuid: String): Thread {
        val thread = threads.getOrPut(uuid) { Thread() }
        if (!thread.loaded && !thread.loading && thread.error == null) loadPage(uuid, thread, null)
        return thread
    }

    fun loadOlder(uuid: String) {
        val thread = threads[uuid] ?: return
        if (!thread.loaded || thread.loading || !thread.hasMore) return
        loadPage(uuid, thread, thread.messages.firstOrNull()?.id)
    }

    private fun loadPage(uuid: String, thread: Thread, before: Long?) {
        thread.loading = true
        SoulScope.io.launch {
            val reply = MessagesApi.page(uuid, before)
            onClient {
                thread.loading = false
                val page = reply.value
                if (page == null) {
                    if (reply.locked) setStatus(DmStatus(pinSet = true, unlocked = false)) else thread.error = failureText(reply)
                    revision++
                    return@onClient
                }
                val known = thread.messages.mapTo(HashSet()) { it.id }
                val fresh = page.messages.filter { it.id !in known }
                if (before == null) thread.messages.addAll(fresh) else thread.messages.addAll(0, fresh)
                thread.messages.sortBy { it.id }
                for (m in fresh) seen += m.id
                thread.hasMore = page.hasMore
                thread.loaded = true
                revision++
            }
        }
    }

    /** The window shows [uuid]'s thread: mark the newest incoming message read. */
    fun markRead(uuid: String) {
        val self = selfUuid() ?: return
        val index = conversations.indexOfFirst { it.player.uuid == uuid }
        if (index >= 0 && conversations[index].unread > 0) {
            conversations = conversations.toMutableList().also { it[index] = it[index].copy(unread = 0) }
            revision++
        }
        val newest = threads[uuid]?.messages?.lastOrNull { it.from != self && it.readAt == null } ?: conversations.getOrNull(index)?.lastMessage?.takeIf { it.from != self && it.readAt == null }
        if (newest == null) return
        threads[uuid]?.let { thread ->
            val now = Instant.now().toString()
            for (i in thread.messages.indices) if (thread.messages[i].from != self && thread.messages[i].readAt == null) thread.messages[i] = thread.messages[i].copy(readAt = now)
        }
        SoulScope.io.launch { MessagesApi.markRead(uuid, newest.id) }
    }

    // ---------------------------------------------------------------- Hypixel /msg (read only)

    internal fun partners(localOnly: Boolean = false, recipient: String? = null): List<DmMerge.Partner> =
        DmMerge.partners(
            if (localOnly) emptyList() else conversations,
            hypixelConversations(),
            nameOf = { c -> c.player.name.ifEmpty { name(c.player.uuid) ?: c.player.uuid } },
            uuidOf = ::uuidOf,
            recipient = recipient,
        )

    /** The Hypixel conversations of the signed-in account, newest first. */
    fun hypixelConversations(): List<LocalConversation> {
        if (!historyLoaded) return emptyList()
        val self = selfUuid() ?: return emptyList()
        return history.read(self).conversations.values.sortedByDescending { it.lastAt }
    }

    fun markHypixelRead(name: String) {
        val self = selfUuid() ?: return
        if (historyLoaded && history.markRead(self, name)) revision++
    }

    private fun onChat(message: ChatMessage) {
        val legacy = (message.component?.toLegacyText() ?: message.raw).trim()
        if (!legacy.contains("From ") && !legacy.contains("To ") && !legacy.contains(" > ")) return
        HypixelDmLines.chatDisplay(legacy)?.let { (name, shown) -> displays[name.lowercase(Locale.ROOT)] = shown }
        val dm = HypixelDmLines.parse(legacy) ?: return
        displays[dm.name.lowercase(Locale.ROOT)] = dm.display
        val now = System.currentTimeMillis()
        if (!dm.outgoing) lastHypixelFromAt = now
        val self = selfUuid() ?: return
        if (!historyLoaded) return
        val viewed = viewing?.matches(null, dm.name) == true
        history.record(self, dm.name, dm.display, LocalDm(dm.outgoing, dm.text, now), unread = !dm.outgoing && !viewed)
        revision++
    }

    /** The uuid Soul knows for [name] (conversations, tab list, resolver cache), if any. */
    fun uuidOf(name: String): String? = knownUuid(name)
}
