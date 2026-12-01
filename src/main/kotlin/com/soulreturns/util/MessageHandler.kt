package com.soulreturns.util

import com.soulreturns.Soul
import com.soulreturns.core.events.Events
import com.soulreturns.data.model.ActionBarMessage
import com.soulreturns.data.model.ChatMessage
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.event.Event
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import java.util.Locale

/**
 * Central chat pump. Distinguishes server/system lines from player chat and publishes a typed
 * [ChatMessage] event for each, plus exposes legacy server/player callback registration.
 */
object MessageHandler {
    private val serverMessageHandlers = mutableListOf<(String) -> Unit>()
    private val playerMessageHandlers = mutableListOf<(String) -> Unit>()
    private var isRegistered = false

    /** Ordered before Fabric's default phase: the listener runs ahead of every default-phase listener. */
    private val FIRST = Identifier.fromNamespaceAndPath("soul", "first")

    /** The game message `ALLOW_GAME` already published; client thread only. */
    private var taken: Component? = null

    /**
     * Every line is published once, **as the server sent it**.
     *
     * Game messages (all of Hypixel's chat) are read in `ALLOW_GAME`: other mods rewrite the line in
     * `MODIFY_GAME` before `GAME` fires (SkyOcean's stylized chat prefixes turn `Guild >` into
     * `GUILD >`, which broke every channel reader), and cancel it by returning `false` from `ALLOW_GAME`.
     * A listener in a phase ahead of ours can cancel before we are asked; Fabric then fires
     * `GAME_CANCELED` with the untouched message, which is taken there instead.
     *
     * Signed player chat has no modify step: Fabric fires exactly one of `CHAT`/`CHAT_CANCELED`.
     * Nothing is deduplicated: identical lines in a row are real (three equal books in one loot bundle).
     */
    fun register() {
        if (isRegistered) return

        ClientReceiveMessageEvents.CHAT.register { message, _, _, _, _ -> receive(message) }
        ClientReceiveMessageEvents.CHAT_CANCELED.register { message, _, _, _, _ -> receive(message) }
        ClientReceiveMessageEvents.ALLOW_GAME.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE)
        ClientReceiveMessageEvents.ALLOW_GAME.register(
            FIRST,
            ClientReceiveMessageEvents.AllowGame { message, overlay ->
                taken = message
                game(message, overlay)
                true
            },
        )
        ClientReceiveMessageEvents.GAME.register { _, _ -> taken = null }
        ClientReceiveMessageEvents.GAME_CANCELED.register { message, overlay ->
            if (taken !== message) game(message, overlay)
            taken = null
        }

        isRegistered = true
    }

    private fun game(message: Component, overlay: Boolean) {
        if (overlay) Events.publish(ActionBarMessage(message.string)) else receive(message)
    }

    fun onServerMessage(handler: (String) -> Unit) {
        serverMessageHandlers.add(handler)
    }

    fun onPlayerMessage(handler: (String) -> Unit) {
        playerMessageHandlers.add(handler)
    }

    /** One received chat line (not the action bar), as Fabric hands it over. */
    internal fun receive(message: Component) {
        handleMessage(message.string, message)
    }

    /** Bypass the event pipeline and process [message] directly — for testing. */
    fun simulateMessage(message: String) {
        handleMessage(message, null)
    }

    private fun handleMessage(
        raw: String,
        component: Component?,
    ) {
        try {
            val trimmed = raw.trim()

            val source =
                if (MessageDetector.isPlayerMessage(trimmed)) {
                    ChatMessage.Source.PLAYER
                } else {
                    ChatMessage.Source.SERVER
                }

            Events.publish(ChatMessage(trimmed, source, component))

            val handlers = if (source == ChatMessage.Source.PLAYER) playerMessageHandlers else serverMessageHandlers
            DebugLogger.logMessageHandler("${source.name.lowercase().replaceFirstChar(Char::uppercase)} message: $trimmed")
            handlers.forEach { handler ->
                try {
                    handler(trimmed)
                } catch (t: Throwable) {
                    Soul.getLogger().error("Error in ${source.name.lowercase()} message handler", t)
                }
            }
        } catch (t: Throwable) {
            Soul.getLogger().error("Error handling message in MessageHandler", t)
        }
    }
}

/** Detects message types and patterns over raw Hypixel chat strings. Pure string logic — no MC API. */
object MessageDetector {
    fun isPlayerMessage(message: String): Boolean {
        val stripped = stripColorCodes(message)

        return when {
            stripped.contains("Party >", ignoreCase = false) -> true
            stripped.contains("Guild >", ignoreCase = false) -> true
            stripped.contains("Officer >", ignoreCase = false) -> true
            stripped.matches(".*\\[(VIP|MVP|MOD|ADMIN|HELPER|YOUTUBE|PIG).*?].*:.*".toRegex(RegexOption.IGNORE_CASE)) -> true
            stripped.matches("\\[\\d+] (?:\\[.*?] )?[a-zA-Z0-9_]{3,16}: .*".toRegex()) -> true
            // (?![+\\-]\\d) excludes SkyBlock skill XP lines like "Runecrafting: +582 XP".
            stripped.matches("[a-zA-Z0-9_]{3,16}: (?![+\\-]\\d).*".toRegex()) -> true
            else -> false
        }
    }

    /**
     * Strip `§` + any single following char — covers vanilla codes AND Hypixel's non-standard
     * placeholder codes (§y, §x, §u, …) used as scoreboard line keys.
     */
    fun stripColorCodes(text: String): String = text.replace("§.".toRegex(), "")

    /**
     * Replace characters that cannot be seen or pasted with a `<U+XXXX>` placeholder, leaving
     * everything legible untouched. For diagnostic dumps.
     *
     * **Hypixel ships a resource pack that draws its own icons from the Unicode private-use area**
     * (`U+E000`-`U+F8FF`); the scoreboard's location marker is `U+E067`. Those codepoints draw as an
     * icon in game, as nothing at all anywhere else, and a copy-paste drops them silently — so a raw
     * dump of a line containing one is indistinguishable from a dump of a line without it. That
     * ambiguity is not academic: it is what made Hypixel's 2026-08-11 swap of the location marker look
     * like the marker had simply been deleted.
     *
     * Ordinary symbols (`❤`, `☀`, `⏣`) paste fine and are deliberately left alone — escaping them only
     * makes a dump harder to read.
     *
     * `<U+E067>` rather than `\uE067` on purpose: it survives JSON encoding without picking up a second
     * backslash, and it cannot be mistaken for an escape that was already in the text.
     */
    fun escapeInvisible(text: String): String {
        if (text.none { it.isInvisibleGlyph() }) return text
        return buildString(text.length) {
            for (c in text) {
                if (c.isInvisibleGlyph()) append(String.format(Locale.ROOT, "<U+%04X>", c.code)) else append(c)
            }
        }
    }

    /** Renders as nothing, or not at all, outside the game it came from. */
    private fun Char.isInvisibleGlyph(): Boolean =
        code in 0xE000..0xF8FF || // private-use area — Hypixel's resource-pack icons
            code < 0x20 || code == 0x7F || // C0 controls
            code in 0x80..0x9F || // C1 controls
            code in 0x200B..0x200F || // zero-width space + bidi marks
            code == 0xFEFF // BOM / zero-width no-break space

    fun containsPattern(
        message: String,
        pattern: String,
        ignoreCase: Boolean = true,
    ): Boolean = stripColorCodes(message).contains(pattern, ignoreCase)

    fun extractPlayerName(message: String): String? {
        val stripped = stripColorCodes(message)
        val patterns =
            listOf(
                "(?:Party|Guild|Officer) > (?:\\[.*?] )?([a-zA-Z0-9_]+)\\s*:".toRegex(),
                "(?:\\[\\d+] )?(?:\\[.*?] )?([a-zA-Z0-9_]+)\\s*:".toRegex(),
            )
        for (pattern in patterns) {
            val match = pattern.find(stripped)
            if (match != null) return match.groupValues.getOrNull(1)
        }
        return null
    }
}
