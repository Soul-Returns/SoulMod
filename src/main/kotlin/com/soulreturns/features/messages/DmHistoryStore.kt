package com.soulreturns.features.messages

import com.soulreturns.config.DataBackups
import com.soulreturns.util.SoulLogger
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Locale

/** One Hypixel `/msg` line kept on this instance. */
@Serializable
data class LocalDm(val out: Boolean, val text: String, val at: Long)

/** A Hypixel `/msg` conversation: the partner's name, rank-colored [display] and the newest [MAX_MESSAGES] lines. */
@Serializable
data class LocalConversation(
    val name: String,
    val display: String = "",
    val messages: List<LocalDm> = emptyList(),
    val unread: Int = 0,
) {
    val lastAt: Long get() = messages.lastOrNull()?.at ?: 0L
}

/** One Minecraft account's conversations, keyed by the partner's lowercase name. */
@Serializable
data class LocalAccount(val conversations: Map<String, LocalConversation> = emptyMap())

/**
 * The local history of Hypixel `/msg` conversations (`messages.json` of the open dataset): kept only on this
 * instance, never sent anywhere. Soul conversations live on the backend and are not stored here.
 *
 * `{"schemaVersion": 1, "accounts": {"<undashed uuid>": {"conversations": {"<name>": {…}}}}}`. Accounts are held as
 * raw JSON and decoded on first use, so another account's data survives a round trip untouched. A file that cannot
 * be read, or one from a newer schema, is backed up and never overwritten; an account that cannot be decoded is
 * backed up and left as it is.
 */
internal class DmHistoryStore(
    private val file: Path,
    private val backup: (Path, String) -> Unit = { path, reason -> DataBackups.backup(path, reason); Unit },
) {
    private val logger = SoulLogger("Soul/Messages")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var accounts: Map<String, JsonElement> = emptyMap()
    private val decoded = HashMap<String, LocalAccount>()
    private val unreadable = HashSet<String>()
    private var writable = true
    private var version = 0L
    private var savedVersion = 0L
    private val writeLock = Any()

    @Synchronized
    fun load() {
        if (!Files.isRegularFile(file)) return
        try {
            val root = json.parseToJsonElement(Files.readString(file)) as? JsonObject
            val schema = (root?.get("schemaVersion") as? JsonPrimitive)?.intOrNull
            val stored = root?.get("accounts") as? JsonObject
            if (root == null || schema == null || schema !in 1..SCHEMA_VERSION || stored == null) {
                writable = false
                backup(file, if ((schema ?: 0) > SCHEMA_VERSION) "newer-v$schema" else "unreadable")
                return
            }
            accounts = stored
        } catch (e: Exception) {
            writable = false
            backup(file, "unreadable")
            logger.warn("Cannot read the message history; preserving the original file", e)
        }
    }

    @Synchronized
    fun read(account: String): LocalAccount = decoded.getOrPut(account) {
        val raw = accounts[account] ?: return@getOrPut LocalAccount()
        try {
            json.decodeFromJsonElement(LocalAccount.serializer(), raw)
        } catch (e: Exception) {
            unreadable += account
            backup(file, "unreadable-account")
            logger.warn("Cannot read an account's message history; preserving its original data", e)
            LocalAccount()
        }
    }

    /** Adds one line to the conversation with [name] (created when new); [display] replaces the stored one when given. */
    @Synchronized
    fun record(account: String, name: String, display: String?, line: LocalDm, unread: Boolean) {
        update(account) { stored ->
            val key = name.lowercase(Locale.ROOT)
            val old = stored.conversations[key]
            val messages = ((old?.messages ?: emptyList()) + line).takeLast(MAX_MESSAGES)
            val next = LocalConversation(
                name = name,
                display = display ?: old?.display ?: "",
                messages = messages,
                unread = if (unread) (old?.unread ?: 0) + 1 else 0,
            )
            val all = stored.conversations + (key to next)
            val kept = if (all.size <= MAX_CONVERSATIONS) all else all.entries.sortedByDescending { it.value.lastAt }.take(MAX_CONVERSATIONS).associate { it.key to it.value }
            LocalAccount(kept)
        }
    }

    @Synchronized
    fun markRead(account: String, name: String): Boolean {
        val key = name.lowercase(Locale.ROOT)
        val old = read(account).conversations[key] ?: return false
        if (old.unread == 0) return false
        update(account) { stored -> LocalAccount(stored.conversations + (key to old.copy(unread = 0))) }
        return true
    }

    private fun update(account: String, change: (LocalAccount) -> LocalAccount) {
        val old = read(account)
        val next = change(old)
        if (next == old) return
        decoded[account] = next
        if (writable && account !in unreadable) version++
    }

    @Synchronized
    fun hasChanges(): Boolean = writable && version != savedVersion

    /** Writes every change so far (temp file + move); off the client thread except at shutdown and dataset switches. */
    fun flush() {
        synchronized(writeLock) {
            val (snapshotVersion, output) = synchronized(this) {
                if (!writable || version == savedVersion) return
                val merged = accounts.toMutableMap()
                for ((account, data) in decoded) {
                    if (account !in unreadable) merged[account] = json.encodeToJsonElement(LocalAccount.serializer(), data)
                }
                version to JsonObject(mapOf("schemaVersion" to JsonPrimitive(SCHEMA_VERSION), "accounts" to JsonObject(merged)))
            }
            try {
                Files.createDirectories(file.parent)
                val temp = file.resolveSibling("${file.fileName}.tmp")
                Files.writeString(temp, json.encodeToString(JsonObject.serializer(), output))
                try {
                    Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING)
                }
                synchronized(this) {
                    accounts = output["accounts"] as JsonObject
                    savedVersion = snapshotVersion
                }
            } catch (e: Exception) {
                logger.warn("Could not save the message history", e)
            }
        }
    }

    companion object {
        const val SCHEMA_VERSION = 1
        const val MAX_MESSAGES = 200
        const val MAX_CONVERSATIONS = 100
    }
}
