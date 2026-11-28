package com.soulreturns.features.islandchests

import com.soulreturns.config.gui.render.SoulRichText
import com.soulreturns.data.skyblock.SkyblockRarity
import net.minecraft.network.chat.Component

private val rarityWords = SkyblockRarity.entries.sortedByDescending { it.name.length }.joinToString("|") { it.name.replace('_', ' ') }
private val rarityLine = Regex("^(?:[a-z] )?(?:SHINY )?($rarityWords)(?: [A-Z_]+)*(?: [a-z])?$")
private val petLevelPrefix = Regex("^\\s*\\[Lvl\\s+[^]]+]\\s*", RegexOption.IGNORE_CASE)

/** The lore footer's rarity ("EPIC" of "EPIC PET") and whether a recombobulator's obfuscation marker flanks it. */
internal class RarityFooter(val rarity: SkyblockRarity, val recombobulated: Boolean)

internal fun StoredChestItem.rarityFooter(): RarityFooter? {
    for (line in loreLines.asReversed()) {
        val word = rarityLine.matchEntire(stripColors(line).trim())?.groupValues?.get(1) ?: continue
        val rarity = SkyblockRarity.forName(word.replace(' ', '_')) ?: continue
        return RarityFooter(rarity, "§k" in line)
    }
    return null
}

internal fun StoredChestItem.searchColor(): Int {
    rarityFooter()?.let { return it.rarity.color }
    val spans = SoulRichText.spans(Component.literal(displayNameRaw.orEmpty()))
    val color = spans.firstOrNull { petLevelPrefix.replace(it.text, "").isNotBlank() }?.color
    return color?.let { it or 0xFF000000.toInt() } ?: 0xFFEEEEEE.toInt()
}
