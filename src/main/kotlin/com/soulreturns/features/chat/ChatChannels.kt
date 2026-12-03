package com.soulreturns.features.chat

import com.soulreturns.util.MessageDetector

/**
 * The tabs of the Soul chat ([ChatHud], S-92). Every line is in [ALL]; a line also lands in one channel tab when its
 * color-stripped text starts with Hypixel's prefix for it. Direct messages a later Soul feature adds through vanilla's
 * chat in the same `From …` / `To …` form land in [MESSAGES] by the same rule. Ints, not an enum (no `when (enum)`).
 */
object ChatChannels {
    const val ALL = 0
    const val GUILD = 1
    const val PARTY = 2
    const val MESSAGES = 3

    /** Tab labels, indexed by channel. */
    val LABELS = listOf("All", "Guild", "Party", "Messages")

    /** The channel tab a chat line belongs to besides [ALL] ([ALL] when none). */
    fun of(text: String): Int {
        val plain = MessageDetector.stripColorCodes(text)
        return if (plain.startsWith("Guild > ")) {
            GUILD
        } else if (plain.startsWith("Party > ")) {
            PARTY
        } else if (plain.startsWith("From ") || plain.startsWith("To ")) {
            MESSAGES
        } else {
            ALL
        }
    }
}
