package com.soulreturns.data.model

import com.soulreturns.core.events.Event
import net.minecraft.network.chat.Component

/**
 * A single received chat line, published on the [com.soulreturns.core.events.Events] bus.
 *
 * @param raw the trimmed plain-text content (color codes still present; strip via
 *   [com.soulreturns.util.MessageDetector.stripColorCodes] when matching)
 * @param source whether the message looks like player chat or a server/system line
 * @param component the original [Component] (null for synthetic/test messages)
 */
data class ChatMessage(
    val raw: String,
    val source: Source,
    val component: Component?,
) : Event {
    /**
     * The line as received, leading indentation kept ([raw] is trimmed). Matchers that depend on
     * Hypixel's indent (the nucleus loot bundle's four-space reward lines) must read this, not [raw].
     */
    val text: String get() = component?.string ?: raw

    enum class Source { SERVER, PLAYER }
}
