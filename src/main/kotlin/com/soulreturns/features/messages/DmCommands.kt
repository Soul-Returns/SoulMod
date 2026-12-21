package com.soulreturns.features.messages

import java.util.Locale

/** An outgoing private message command the Soul route may take over ([DmCommands.parse]). */
sealed interface DmCommand {
    val text: String

    /** `/msg <name> <text>` and its aliases. */
    data class To(val name: String, override val text: String) : DmCommand

    /** `/r <text>`: to whoever messaged you last. */
    data class Reply(override val text: String) : DmCommand
}

/**
 * Which outgoing commands are private messages: `/msg`, `/w`, `/tell`, `/message` with a valid Minecraft name and
 * text, and `/r` with text. Anything else (no text, a bad name, another command) is null and goes to the server
 * untouched.
 */
object DmCommands {
    private val TO_VERBS = setOf("msg", "w", "tell", "message")
    private val NAME = Regex("[A-Za-z0-9_]{1,16}")

    internal fun validName(name: String): Boolean = NAME.matches(name)

    /** [command] as `ClientPacketListener.sendCommand` gets it (no leading slash; one is tolerated). */
    fun parse(command: String): DmCommand? {
        val line = command.removePrefix("/")
        val space = line.indexOf(' ')
        if (space <= 0) return null
        val verb = line.substring(0, space).lowercase(Locale.ROOT)
        val rest = line.substring(space + 1).trimStart()
        if (verb == "r") return rest.trim().takeIf { it.isNotEmpty() }?.let { DmCommand.Reply(it) }
        if (verb !in TO_VERBS) return null
        val nameEnd = rest.indexOf(' ')
        if (nameEnd <= 0) return null
        val name = rest.substring(0, nameEnd)
        if (!validName(name)) return null
        val text = rest.substring(nameEnd + 1).trim()
        return if (text.isEmpty()) null else DmCommand.To(name, text)
    }
}
