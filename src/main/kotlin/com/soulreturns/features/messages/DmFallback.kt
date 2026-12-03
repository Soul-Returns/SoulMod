package com.soulreturns.features.messages

import com.soulreturns.platform.http.BackendResult

/**
 * What happens to a message Soul did not take. Soul is best effort: a message the player typed must never vanish, so
 * a text-only one that Soul cannot deliver goes to Hypixel as a plain private message; anything that cannot (images,
 * a text longer than Hypixel's line) is reported once instead.
 *
 * The command is `w`, never `msg`: another client mod can register a client-side `msg` command that swallows every
 * `msg …` before it reaches the server, while `/w` always works on Hypixel.
 */
object DmFallback {
    enum class Route { SOUL, HYPIXEL, ERROR }

    /** Hypixel's chat limit: the whole `/w <name> <text>` line, slash included. */
    private const val LINE_MAX = 256

    fun command(name: String, text: String): String = "w $name $text"

    fun maxText(name: String): Int = LINE_MAX - "/w $name ".length

    fun fits(name: String, text: String): Boolean = text.length <= maxText(name)

    /**
     * Whether Hypixel is the right place for the message after [reply] failed: the partner is no longer a Soul user
     * (404 `not_soul_user`), or Soul could not be reached or answered with a server error (transport, timeout, 5xx),
     * had no sign-in or is closed on the Alpha network. Other 4xx (locked, blocked, too long, rate limited) and a
     * malformed answer (the message may be stored) are not.
     */
    fun wantsHypixel(reply: MessagesApi.Reply<*>): Boolean {
        if (reply.ok) return false
        val status = reply.status
        if (status == 404) return reply.error == "not_soul_user"
        return status >= 500 ||
            status == BackendResult.Failure.TRANSPORT ||
            status == BackendResult.Failure.TIMEOUT ||
            status == BackendResult.Failure.NO_AUTH ||
            status == BackendResult.Failure.ALPHA_BLOCKED
    }

    /** [hasText] / [hasImages]: what the message carries; [fitsHypixel]: its text fits one Hypixel line. */
    fun route(reply: MessagesApi.Reply<*>, hasText: Boolean, hasImages: Boolean, fitsHypixel: Boolean): Route {
        if (reply.ok) return Route.SOUL
        return if (wantsHypixel(reply) && hasText && !hasImages && fitsHypixel) Route.HYPIXEL else Route.ERROR
    }
}
