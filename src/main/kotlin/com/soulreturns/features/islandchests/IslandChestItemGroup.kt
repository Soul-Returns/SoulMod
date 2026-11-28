package com.soulreturns.features.islandchests

private val colorCodes = Regex("§.")

internal fun stripColors(text: String): String = colorCodes.replace(text, "")

/**
 * Items whose identity is in their data while their name is the same for every one of them (the effect of a
 * potion, a rune's type, an attribute). Their key keeps the color-free lore, so they only ever merge with an
 * identical description; enchanted books are the same without a readable enchantment heading.
 */
private val dataIdentified = setOf("POTION", "RUNE", "UNIQUE_RUNE", "ATTRIBUTE_SHARD")

/**
 * What the search counts as one item: the SkyBlock id and the display name without color codes, whatever the
 * vanilla material, name color, rarity color, lore, tooltip style, uuid or timestamp. Hypixel rewrites those on
 * an item only when it is dropped or changes lobbies, so copies lying in a chest keep an older generation's
 * data; they are still the same item. What stays apart, because the player tells them apart:
 *  - a different name: reforge, stars and pet level are part of it;
 *  - a recombobulated copy (the rarity's obfuscation marker in the lore footer);
 *  - a pet's tier (`PET` shares one id and a name that has no tier);
 *  - a book's enchantments and levels ([searchName] reads them from the lore), potions, runes and attribute
 *    shards ([dataIdentified]);
 *  - without a SkyBlock id, the vanilla material.
 * Enchants, gemstones, hot potato books and the like live in the lore only and do not split a group.
 */
internal fun StoredChestItem.groupKey(): String {
    val footer = rarityFooter()
    val key = KeyDigest().add(skyblockId).add(searchName().trim())
    if (skyblockId == null) key.add(material)
    key.add(if (footer?.recombobulated == true) "recombobulated" else "")
    if (skyblockId == "PET") key.add(footer?.rarity?.name)
    if (skyblockId in dataIdentified || (isEnchantedBook() && enchantmentLabel() == null)) loreLines.forEach { key.add(stripColors(it).trim()) }
    return key.hex()
}

/**
 * The copy of a group whose look a row shows: the highest `custom_data.timestamp` (a copy without one ranks
 * below every copy that has one), then the copy in the most recently observed place, then the first seen.
 */
internal class NewestVariant {
    var item: StoredChestItem? = null
        private set
    private var stamp = Long.MIN_VALUE
    private var seen = Long.MIN_VALUE

    fun offer(candidate: StoredChestItem, seenAt: Long) {
        val candidateStamp = candidate.timestamp ?: Long.MIN_VALUE
        if (item == null || candidateStamp > stamp || (candidateStamp == stamp && seenAt > seen)) {
            item = candidate
            stamp = candidateStamp
            seen = seenAt
        }
    }
}
