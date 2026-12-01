package com.soulreturns.features.cosmetics.name

import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.FormattedCharSink

/**
 * One displayed chat line (after vanilla's wrapping) of [message] that draws its players' glint. Names are looked up
 * again only when [NameLooks.version] moved, so a line received before its sender's loadout arrived gets the glint
 * then; otherwise a draw is one int compare and the original or the cached [DecoratedText]. Badges are not added here:
 * they are part of the wrapped line ([ChatBadges]), so the wrap accounts for their width; [badges] is what the line
 * was wrapped with, and a line that sees the looks move asks [ChatBadges.check] whether its message needs a new wrap.
 */
class ChatLineText(
    private val original: FormattedCharSequence,
    private val message: GuiMessage,
    private val badges: String,
) : FormattedCharSequence {
    private var version = Int.MIN_VALUE
    private var decorated: DecoratedText? = null

    override fun accept(sink: FormattedCharSink): Boolean {
        val now = NameLooks.version()
        if (now != version) {
            version = now
            ChatBadges.check(message, badges)
            decorated = NameCosmetics.decorateByText(original, badges = false)
        }
        return (decorated ?: original).accept(sink)
    }
}
