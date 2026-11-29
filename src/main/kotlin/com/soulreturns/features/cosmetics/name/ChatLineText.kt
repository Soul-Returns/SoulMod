package com.soulreturns.features.cosmetics.name

import com.soulreturns.features.cosmetics.Cosmetics
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.FormattedCharSink

/**
 * One displayed chat line (after vanilla's wrapping) that draws its players' glint. Names are looked up again
 * only when [Cosmetics.revision] moved, so a line received before its sender's loadout arrived gets the glint
 * then; otherwise a draw is one int compare and the original or the cached [DecoratedText]. Badges are not
 * added here: they are already part of the wrapped line ([ChatBadges]), so the wrap accounts for their width.
 */
class ChatLineText(private val original: FormattedCharSequence) : FormattedCharSequence {
    private var revision = Int.MIN_VALUE
    private var decorated: DecoratedText? = null

    override fun accept(sink: FormattedCharSink): Boolean {
        if (!Cosmetics.enabled()) return original.accept(sink)
        val now = Cosmetics.revision
        if (now != revision) {
            decorated = NameCosmetics.decorateByText(original, badges = false)
            revision = now
        }
        return (decorated ?: original).accept(sink)
    }
}
