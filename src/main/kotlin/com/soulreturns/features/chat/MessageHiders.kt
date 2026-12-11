package com.soulreturns.features.chat

import com.soulreturns.config.ChatHider
import com.soulreturns.config.ConfigManager
import com.soulreturns.config.cfg
import com.soulreturns.stats.PersistentStats
import com.soulreturns.util.ChatDisplayFilter
import com.soulreturns.util.MessageDetector
import kotlinx.serialization.Serializable
import net.minecraft.network.chat.Component
import java.time.LocalDate

/**
 * Message hiders (Chat settings › Message hiders, spec `mocks/chat/`): a line matching an enabled hider in
 * `general.chatHiders` leaves the chat, everywhere and for both chats. Display only ([ChatDisplayFilter]): other mods
 * and Soul's own parsers still read it. Hides are counted per day (stats namespace `chatHiders`) for the
 * "Hidden N times today" line.
 */
object MessageHiders {
    /** A hider the player can add: [line] is the exact message (colors stripped), [color] its color (ARGB) in the card. */
    class Preset(val kind: String, val name: String, val line: String, val color: Int, val hint: String)

    val presets: List<Preset> =
        listOf(
            Preset("teleport_blocked", "Teleport blocked", "There are blocks in the way!", 0xFFFF5555.toInt(), "A teleport stopped by a block lands you next to it."),
        )

    private val byLine: Map<String, Preset> = presets.associateBy { it.line }

    fun preset(kind: String): Preset? = presets.firstOrNull { it.kind == kind }

    @Serializable
    data class Today(val day: String = "", val counts: Map<String, Int> = emptyMap())

    private val handle by lazy {
        PersistentStats.namespace("chatHiders", Today.serializer(), { Today() }, { "all" })
    }

    fun register() {
        ChatDisplayFilter.register(::shouldHide)
    }

    private fun shouldHide(message: Component): Boolean {
        val hiders = cfg.general.chatHiders
        if (hiders.isEmpty()) return false
        val kind = matching(hiders, message.string) ?: return false
        try {
            handle.update { counted(this, kind, today()) }
        } catch (_: Throwable) {
            // The count is a convenience; a store that is not open yet must not keep the line in the chat.
        }
        return true
    }

    /** The kind of the enabled hider in [hiders] that hides [text] (a chat line's plain text), or null. */
    fun matching(hiders: List<ChatHider>, text: String): String? {
        val preset = byLine[MessageDetector.stripColorCodes(text).trim()] ?: return null
        return hiders.firstOrNull { it.kind == preset.kind && it.enabled }?.kind
    }

    /** [data] with one more hide of [kind] on [day]; another day's counts start over. */
    fun counted(data: Today, kind: String, day: String): Today {
        val base = if (data.day == day) data.counts else emptyMap()
        return Today(day, base + (kind to (base[kind] ?: 0) + 1))
    }

    fun hiddenToday(kind: String): Int =
        try {
            handle.read().takeIf { it.day == today() }?.counts?.get(kind) ?: 0
        } catch (_: Throwable) {
            0
        }

    fun add(kind: String) =
        ConfigManager.update {
            if (general.chatHiders.any { it.kind == kind }) this else copy(general = general.copy(chatHiders = general.chatHiders + ChatHider(kind)))
        }

    fun remove(kind: String) = ConfigManager.update { copy(general = general.copy(chatHiders = general.chatHiders.filterNot { it.kind == kind })) }

    fun setEnabled(kind: String, enabled: Boolean) =
        ConfigManager.update { copy(general = general.copy(chatHiders = general.chatHiders.map { if (it.kind == kind) it.copy(enabled = enabled) else it })) }

    private fun today(): String = LocalDate.now().toString()
}
