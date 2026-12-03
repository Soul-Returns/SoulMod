package com.soulreturns.features.messages

import com.soulreturns.features.contests.ContestsApi
import com.soulreturns.platform.http.BackendClient
import com.soulreturns.platform.http.BackendResult
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

@Serializable
data class DmAttachment(val id: String = "", val mime: String = "", val width: Int = 0, val height: Int = 0, val size: Long = 0)

/** A Soul direct message; uuids undashed lowercase, times ISO 8601 UTC. */
@Serializable
data class DmMessage(
    val id: Long = 0,
    val from: String = "",
    val to: String = "",
    val text: String? = null,
    val attachments: List<DmAttachment> = emptyList(),
    val sentAt: String = "",
    val readAt: String? = null,
)

@Serializable
data class DmPlayer(val uuid: String = "", val name: String = "")

@Serializable
data class DmConversation(val player: DmPlayer = DmPlayer(), val lastMessage: DmMessage? = null, val unread: Int = 0)

@Serializable
data class DmConversations(val conversations: List<DmConversation> = emptyList())

@Serializable
data class DmPage(val messages: List<DmMessage> = emptyList(), val hasMore: Boolean = false)

@Serializable
data class DmStatus(val pinSet: Boolean = false, val unlocked: Boolean = true)

@Serializable
data class DmSoulUsers(val soulUsers: List<String> = emptyList())

@Serializable
private data class PinBody(val pin: String)

@Serializable
private data class UuidsBody(val uuids: List<String>)

@Serializable
private data class SendBody(val text: String?, val attachmentIds: List<String>)

@Serializable
private data class ReadBody(val upTo: Long)

@Serializable
private data class ReceivingBody(val enabled: Boolean)

/**
 * `/messages` on the Soul backend (SkyBackend README "Soul direct messages"): every call carries the instance
 * secret as `X-Soul-Instance` ([MessagesInstance]). Answers are never cached (`X-Backend-Expire-In: 0`).
 */
object MessagesApi {
    const val INTENT = "messages"
    const val MAX_ATTACHMENT_BYTES = 8 * 1024 * 1024
    const val MAX_ATTACHMENTS = 4
    const val MAX_TEXT = 2000

    internal val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    /** [value] on success; else the HTTP or synthetic status, the backend's error code and its `Retry-After`. */
    data class Reply<T>(val value: T?, val status: Int, val error: String?, val retryAfterS: Long? = null, val body: String? = null) {
        val ok: Boolean get() = value != null
        val locked: Boolean get() = status == 423
    }

    private fun headers() = mapOf("X-Soul-Instance" to MessagesInstance.secret())

    suspend fun status(): Reply<DmStatus> = get("/messages/status", DmStatus.serializer())

    suspend fun setPin(pin: String): Reply<Unit> =
        unit(BackendClient.put("/messages/pin", PinBody(pin), PinBody.serializer(), INTENT, headers = headers()))

    suspend fun removePin(): Reply<Unit> = unit(BackendClient.delete("/messages/pin", INTENT, headers = headers()))

    suspend fun unlock(pin: String): Reply<Unit> =
        unit(BackendClient.post("/messages/unlock", PinBody(pin), PinBody.serializer(), INTENT, headers = headers()))

    suspend fun soulUsers(uuids: List<String>): Reply<DmSoulUsers> =
        post("/messages/soul-users", UuidsBody(uuids), UuidsBody.serializer(), DmSoulUsers.serializer())

    /**
     * `PUT /messages/receiving`: records on this bearer token whether this player takes Soul messages. Only players
     * with a live token and the flag set are Soul users. Needs no PIN unlock and no instance secret.
     */
    suspend fun setReceiving(enabled: Boolean): Reply<Unit> =
        unit(BackendClient.put("/messages/receiving", ReceivingBody(enabled), ReceivingBody.serializer(), INTENT))

    suspend fun conversations(): Reply<DmConversations> = get("/messages/conversations", DmConversations.serializer())

    suspend fun page(uuid: String, before: Long?, limit: Int = 50): Reply<DmPage> =
        get("/messages/conversations/$uuid?limit=$limit" + (before?.let { "&before=$it" } ?: ""), DmPage.serializer())

    suspend fun send(uuid: String, text: String?, attachmentIds: List<String>): Reply<DmMessage> =
        post("/messages/conversations/$uuid", SendBody(text, attachmentIds), SendBody.serializer(), DmMessage.serializer())

    suspend fun markRead(uuid: String, upTo: Long): Reply<Unit> =
        unit(BackendClient.post("/messages/conversations/$uuid/read", ReadBody(upTo), ReadBody.serializer(), INTENT, headers = headers()))

    suspend fun upload(fileName: String, mime: String, bytes: ByteArray): Reply<DmAttachment> =
        decoded(BackendClient.upload("/messages/attachments", "file", fileName, mime, bytes, INTENT, headers = headers()), DmAttachment.serializer())

    suspend fun image(id: String): Reply<ByteArray> {
        val result = BackendClient.bytes("/messages/attachments/$id", INTENT, MAX_ATTACHMENT_BYTES, headers = headers())
        if (result is BackendResult.Ok) return Reply(result.value, 200, null)
        return failed(result as BackendResult.Failure)
    }

    private suspend fun <T> get(path: String, serializer: KSerializer<T>): Reply<T> {
        val result = BackendClient.get(path, serializer, INTENT, bypassCache = true, headers = headers())
        if (result is BackendResult.Ok) return Reply(result.value, 200, null)
        return failed(result as BackendResult.Failure)
    }

    private suspend fun <B, T> post(path: String, body: B, bodySerializer: KSerializer<B>, serializer: KSerializer<T>): Reply<T> =
        decoded(BackendClient.post(path, body, bodySerializer, INTENT, headers = headers()), serializer)

    private fun <T> decoded(result: BackendResult<JsonObject>, serializer: KSerializer<T>): Reply<T> {
        if (result !is BackendResult.Ok) return failed(result as BackendResult.Failure)
        return try {
            Reply(json.decodeFromJsonElement(serializer, result.value), 200, null)
        } catch (t: Throwable) {
            Reply(null, BackendResult.Failure.MALFORMED, ContestsApi.ERR_MALFORMED)
        }
    }

    private fun unit(result: BackendResult<JsonObject>): Reply<Unit> =
        if (result is BackendResult.Ok) Reply(Unit, 204, null) else failed(result as BackendResult.Failure)

    private fun <T> failed(failure: BackendResult.Failure): Reply<T> =
        Reply(null, failure.status, ContestsApi.parseError(failure).error, failure.retryAfter?.seconds, failure.message)

    private val ATTEMPTS_LEFT = Regex("\"attemptsLeft\"\\s*:\\s*(\\d+)")

    /** `attemptsLeft` of a `wrong_pin` answer. */
    fun attemptsLeft(reply: Reply<*>): Int? = reply.body?.let { ATTEMPTS_LEFT.find(it)?.groupValues?.get(1)?.toIntOrNull() }
}
