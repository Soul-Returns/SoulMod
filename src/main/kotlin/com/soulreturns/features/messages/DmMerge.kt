package com.soulreturns.features.messages

import java.time.OffsetDateTime
import java.util.Locale

/**
 * One conversation per player for the Messages window: the backend's Soul history and the local Hypixel `/msg`
 * history of the same player, merged. Pure functions, no client state.
 */
internal object DmMerge {
    /** A player with whatever history exists for them: [soul] (backend), [local] (Hypixel), or both. */
    class Partner(val uuid: String?, val name: String, val soul: DmConversation?, val local: LocalConversation?) {
        val key: String get() = key(name)
        val unread: Int get() = (soul?.unread ?: 0) + (local?.unread ?: 0)
        private val soulAt = soul?.lastMessage?.let { epoch(it.sentAt) } ?: 0L
        val lastAt: Long = maxOf(soulAt, local?.lastAt ?: 0L)
        val latestIsSoul: Boolean = soul?.lastMessage != null && (local?.messages.isNullOrEmpty() || soulAt >= lastAt)
    }

    /** One message of a merged thread. [soul] = it travelled through the Soul backend. */
    class Item(
        /** Soul ids are positive; local lines use their own negative sequence, independent of paged Soul history. */
        val rowKey: Long,
        val out: Boolean,
        val text: String,
        val attachments: List<DmAttachment>,
        val at: Long,
        val soul: Boolean,
        val seen: Boolean,
    )

    fun key(name: String): String = "n:" + name.lowercase(Locale.ROOT)

    fun epoch(iso: String): Long = try {
        OffsetDateTime.parse(iso).toInstant().toEpochMilli()
    } catch (_: Exception) {
        0L
    }

    /**
     * Pairs every local conversation with the backend conversation of the same player: by uuid when [uuidOf] knows
     * the local name's uuid, else by case-insensitive name ([nameOf] is the backend conversation's name). The result
     * is newest first. A partner's name is the backend's when there is a Soul conversation (the current spelling).
     */
    fun partners(
        soul: List<DmConversation>,
        local: List<LocalConversation>,
        nameOf: (DmConversation) -> String,
        uuidOf: (String) -> String?,
        recipient: String? = null,
    ): List<Partner> {
        val byUuid = HashMap<String, DmConversation>()
        val byName = HashMap<String, DmConversation>()
        for (c in soul) {
            if (c.player.uuid.isNotEmpty()) byUuid.putIfAbsent(c.player.uuid, c)
            byName.putIfAbsent(nameOf(c).lowercase(Locale.ROOT), c)
        }
        val used = HashSet<DmConversation>()
        val out = ArrayList<Partner>()
        for (l in local) {
            val uuid = uuidOf(l.name)
            val match = (uuid?.let(byUuid::get) ?: byName[l.name.lowercase(Locale.ROOT)])?.takeIf { it !in used }
            if (match != null) {
                used += match
                out += Partner(match.player.uuid.ifEmpty { uuid }, nameOf(match), match, l)
            } else {
                out += Partner(uuid, l.name, null, l)
            }
        }
        for (c in soul) if (c !in used) out += Partner(c.player.uuid.ifEmpty { null }, nameOf(c), c, null)
        out.sortByDescending { it.lastAt }
        // Keep a first-time recipient selectable without persisting an empty conversation.
        if (recipient != null && DmCommands.validName(recipient) && out.none { it.name.equals(recipient, ignoreCase = true) }) {
            out += Partner(uuidOf(recipient), recipient, null, null)
        }
        return out
    }

    /** The preview line: the text of whichever side has the newest message. */
    fun preview(p: Partner): String {
        val soulMessage = p.soul?.lastMessage
        if (soulMessage != null && p.latestIsSoul) {
            return soulMessage.text?.takeIf { it.isNotBlank() }?.replace('\n', ' ') ?: if (soulMessage.attachments.isNotEmpty()) "Image" else ""
        }
        return p.local?.messages?.lastOrNull()?.text?.replace('\n', ' ') ?: ""
    }

    /**
     * [soul] (backend thread, [self] = this account's undashed uuid) and [local] (Hypixel lines) as one list sorted
     * by time, oldest first; equal times keep Soul before Hypixel, each in its own order.
     */
    fun thread(soul: List<DmMessage>, local: List<LocalDm>, self: String?): List<Item> {
        val lastOwn = soul.lastOrNull { it.from == self }
        val items = ArrayList<Item>(soul.size + local.size)
        for (m in soul) {
            items += Item(m.id, m.from == self, m.text.orEmpty(), m.attachments, epoch(m.sentAt), soul = true, seen = m === lastOwn && m.readAt != null)
        }
        for ((i, m) in local.withIndex()) items += Item(-1L - i, m.out, m.text, emptyList(), m.at, soul = false, seen = false)
        return items.sortedBy { it.at }
    }

    /** Both kinds of message are present, so Soul-sent ones get their small lock. */
    fun mixed(items: List<Item>): Boolean = items.any { it.soul } && items.any { !it.soul }
}
