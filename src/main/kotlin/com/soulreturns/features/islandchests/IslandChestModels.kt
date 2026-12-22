package com.soulreturns.features.islandchests

import com.soulreturns.features.inventorybuttons.InventoryButtonIcons.ItemLook
import com.soulreturns.util.MessageDetector
import com.soulreturns.util.MojangUuid
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.security.MessageDigest
import java.util.HexFormat
import java.util.Locale

@Serializable
data class ChestPos(val x: Int, val y: Int, val z: Int)

/**
 * One stack as the search remembers it. [timestamp] is the item's own `custom_data.timestamp` (when
 * Hypixel made it), kept only on this client: it is not in the co-op wire payload and a downloaded
 * snapshot gets it back from the local copy of the same variant ([IslandChestBucket.reconcile]).
 */
@Serializable
data class StoredChestItem(
    val material: String,
    val skyblockId: String? = null,
    val displayNameRaw: String? = null,
    val loreLines: List<String> = emptyList(),
    val count: Int,
    @Serializable(with = ChestItemLookSerializer::class) val look: ItemLook? = null,
    val timestamp: Long? = null,
)

internal fun StoredChestItem.sameSearchIdentity(other: StoredChestItem): Boolean =
    material == other.material && skyblockId == other.skyblockId &&
        displayNameRaw == other.displayNameRaw && loreLines == other.loreLines

private val enchantmentNameLine = Regex("""[\p{L}\p{N}'’ -]+ (?:[IVXLCDM]+|[0-9]+)(?:, [\p{L}\p{N}'’ -]+ (?:[IVXLCDM]+|[0-9]+))*,?""")

internal fun StoredChestItem.isEnchantedBook(): Boolean = skyblockId == "ENCHANTED_BOOK" || material == "minecraft:enchanted_book"

/** "Sugar Rush III, Corruption I": a book's enchantments and levels from its lore, null when no heading is readable. */
internal fun StoredChestItem.enchantmentLabel(): String? {
    if (!isEnchantedBook()) return null
    val enchantments = loreLines.mapNotNull { raw ->
        val line = stripColors(raw).trim()
        if (enchantmentNameLine.matches(line)) line.trimEnd(',') else null
    }
    return enchantments.takeIf { it.isNotEmpty() }?.joinToString(", ")
}

internal fun StoredChestItem.searchName(): String =
    enchantmentLabel() ?: stripColors(displayNameRaw ?: skyblockId?.replace('_', ' ') ?: material.substringAfter(':').replace('_', ' '))

@Serializable
data class StoredIslandChest(
    val key: String,
    val blocks: List<ChestPos>,
    val blockId: String,
    val slots: List<StoredChestItem?>,
    val observerUuid: String,
    val observerName: String? = null,
    val observedAt: Long,
    val revision: Long = 0,
    val syncState: String = "local",
)

data class ChestMatch(val chest: StoredIslandChest, val count: Long)
data class ChestSearchResult(val key: String, val item: StoredChestItem, val count: Long, val matches: List<ChestMatch>)
data class IslandChestView(
    val profileId: String? = null,
    val profileName: String? = null,
    val ironman: Boolean = false,
    val ownIsland: Boolean = false,
    val sharingEnabled: Boolean = false,
    val syncState: String = "local",
    val chests: List<StoredIslandChest> = emptyList(),
)

@Serializable
private data class ChestIcon(val item: String, val skin: String = "", val model: String = "", val glint: Boolean = false)

object ChestItemLookSerializer : KSerializer<ItemLook?> {
    private val delegate = ChestIcon.serializer().nullable
    override val descriptor: SerialDescriptor = delegate.descriptor
    override fun serialize(encoder: Encoder, value: ItemLook?) = delegate.serialize(encoder, value?.let { ChestIcon(it.item, it.skin, it.model, it.glint) })
    override fun deserialize(decoder: Decoder): ItemLook? = delegate.deserialize(decoder)?.let { ItemLook(it.item, it.skin, it.model, it.glint) }
}

internal val chestPositionOrder = compareBy<ChestPos>({ it.x }, { it.y }, { it.z })
internal fun chestKey(blocks: List<ChestPos>): String = blocks.minWith(chestPositionOrder).let { "${it.x},${it.y},${it.z}" }
internal fun overlaps(a: StoredIslandChest, b: StoredIslandChest): Boolean = a.blocks.any { it in b.blocks }
private fun samePhysicalObservation(a: StoredIslandChest, b: StoredIslandChest): Boolean {
    if (a.observedAt != b.observedAt || a.blockId != b.blockId || a.blocks != b.blocks || a.slots.size != b.slots.size ||
        MojangUuid.undashedOrNull(a.observerUuid) != MojangUuid.undashedOrNull(b.observerUuid)) return false
    return a.slots.indices.all { index ->
        val first = a.slots[index]
        val second = b.slots[index]
        if (first == null || second == null) first == second else first.sameSearchIdentity(second) && first.count == second.count
    }
}
internal fun chestBucketKey(account: String?, profile: String?): String? {
    val a = MojangUuid.undashedOrNull(account) ?: return null
    val p = MojangUuid.undashedOrNull(profile) ?: return null
    return "$a/$p"
}

/**
 * Lookup keys for the search. Both are hashes of length-prefixed fields, so an absent field never equals
 * an empty one. [variantKey] is the exact appearance (material, id, raw name, raw lore): what a downloaded
 * snapshot's item shares with the local copy it takes its icon from. [groupKey] is what the search counts
 * as one item, see its own doc.
 */
internal class KeyDigest {
    private val digest = MessageDigest.getInstance("SHA-256")

    fun add(value: String?): KeyDigest {
        if (value == null) {
            repeat(4) { digest.update(0xFF.toByte()) }
            return this
        }
        val bytes = value.toByteArray(Charsets.UTF_8)
        digest.update((bytes.size ushr 24).toByte())
        digest.update((bytes.size ushr 16).toByte())
        digest.update((bytes.size ushr 8).toByte())
        digest.update(bytes.size.toByte())
        digest.update(bytes)
        return this
    }

    fun hex(): String = HexFormat.of().formatHex(digest.digest())
}

internal fun StoredChestItem.variantKey(): String {
    val key = KeyDigest().add(material).add(skyblockId).add(displayNameRaw)
    loreLines.forEach { key.add(it) }
    return key.hex()
}

/** Lowercase text queries match word by word; book lore is indexed so enchantments are searchable. */
internal fun StoredChestItem.searchText(): String = buildString {
    append(MessageDetector.stripColorCodes(displayNameRaw.orEmpty()))
    append(' ').append(skyblockId.orEmpty())
    append(' ').append(skyblockId.orEmpty().replace('_', ' '))
    append(' ').append(material)
    if (skyblockId == "ENCHANTED_BOOK" || material == "minecraft:enchanted_book") {
        for (line in loreLines) append(' ').append(MessageDetector.stripColorCodes(line))
    }
}.lowercase(Locale.ROOT)

internal class IslandChestSearchIndex {
    private var source: List<StoredIslandChest>? = null
    private var rows: List<ChestSearchResult> = emptyList()
    private var searchTexts: List<String> = emptyList()
    private var lastQuery: String? = null
    private var filtered: List<ChestSearchResult> = emptyList()
    fun search(chests: List<StoredIslandChest>, query: String): List<ChestSearchResult> {
        if (source !== chests) {
            source = chests
            class CountedChest(val chest: StoredIslandChest, var count: Long = 0)
            class Group {
                val newest = NewestVariant()
                val chests = LinkedHashMap<String, CountedChest>()
            }
            val groups = LinkedHashMap<String, Group>()
            for (chest in chests) for (item in chest.slots) {
                if (item == null || item.count <= 0) continue
                val group = groups.getOrPut(item.groupKey()) { Group() }
                group.newest.offer(item, chest.observedAt)
                group.chests.getOrPut(chest.key) { CountedChest(chest) }.count += item.count.toLong()
            }
            rows = groups.map { (key, group) ->
                val matches = group.chests.values.map { ChestMatch(it.chest, it.count) }
                ChestSearchResult(key, group.newest.item!!, matches.sumOf { it.count }, matches)
            }.sortedWith(compareBy({ MessageDetector.stripColorCodes(it.item.displayNameRaw ?: it.item.skyblockId ?: it.item.material).lowercase(Locale.ROOT) }, { it.key }))
            searchTexts = rows.map { it.item.searchText() }
            lastQuery = null
        }
        val normalized = query.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return rows
        if (lastQuery != normalized) {
            lastQuery = normalized
            val words = normalized.split(' ').filter(String::isNotEmpty)
            filtered = if (words.isEmpty()) rows else rows.filterIndexed { index, _ ->
                words.all { it in searchTexts[index] }
            }
        }
        return filtered
    }
}

@Serializable
internal data class LocalChestObservation(
    val observationId: String,
    val baseRevision: Long,
    val chest: StoredIslandChest,
    val blocked: Boolean = false,
    val rejection: String? = null,
)

@Serializable
internal data class IslandChestBucket(
    val revision: Long = 0,
    val shared: List<StoredIslandChest> = emptyList(),
    val local: List<LocalChestObservation> = emptyList(),
    val snapshotRevision: Long? = null,
    val excludedKeys: Set<String> = emptySet(),
) {
    fun withExclusion(key: String, excluded: Boolean): IslandChestBucket = copy(
        excludedKeys = if (excluded) excludedKeys + key else excludedKeys - key,
    )

    fun observe(observation: LocalChestObservation): IslandChestBucket = copy(
        local = local.filterNot { overlaps(it.chest, observation.chest) } + observation,
    )

    fun visible(sharing: Boolean): List<StoredIslandChest> {
        val sharedState = if (sharing) "shared" else "cached"
        val result = shared.map { if (it.syncState == sharedState) it else it.copy(syncState = sharedState) }.toMutableList()
        for (observation in local) {
            // Revisions, not clocks, decide whether a queued observation may replace shared evidence.
            if (result.any { overlaps(it, observation.chest) && it.revision > observation.baseRevision }) continue
            result.removeAll { overlaps(it, observation.chest) }
            val state = if (observation.blocked) observation.rejection ?: "conflict" else if (sharing) "pending" else "local"
            result += if (observation.chest.syncState == state) observation.chest else observation.chest.copy(syncState = state)
        }
        // Filter after resolving overlaps so an excluded observation cannot uncover an older shared chest.
        if (excludedKeys.isNotEmpty()) result.removeAll { it.key in excludedKeys }
        result.sortBy { it.key }
        return result
    }

    fun reconcile(revision: Long, chests: List<StoredIslandChest>): IslandChestBucket {
        if (revision < this.revision) return this
        // A downloaded item has neither icon nor timestamp: both come back from the local copy of its exact variant.
        val known = HashMap<String, StoredChestItem>()
        for (item in (shared + local.map { it.chest }).flatMap { it.slots.filterNotNull() }) {
            known.merge(item.variantKey(), item) { old, new -> if ((new.timestamp ?: Long.MIN_VALUE) >= (old.timestamp ?: Long.MIN_VALUE)) new else old }
        }
        val restored = chests.map { chest ->
            chest.copy(slots = chest.slots.map { item ->
                val local = item?.let { known[it.variantKey()] }
                item?.copy(look = local?.look, timestamp = local?.timestamp)
            })
        }
        return copy(revision = revision, snapshotRevision = revision, shared = restored, local = local.mapNotNull { observation ->
            val newer = restored.filter { overlaps(it, observation.chest) && it.revision > observation.baseRevision }
            if (newer.any { samePhysicalObservation(it, observation.chest) }) null
            else if (newer.isNotEmpty()) observation.copy(blocked = true) else observation
        })
    }

    fun acknowledge(sent: LocalChestObservation, revision: Long): IslandChestBucket {
        val accepted = sent.chest.copy(revision = revision, syncState = "shared")
        val newer = shared.any { overlaps(it, accepted) && it.revision > revision }
        return copy(
            revision = maxOf(this.revision, revision),
            shared = if (newer) shared else shared.filterNot { overlaps(it, accepted) } + accepted,
            local = local.mapNotNull { observation ->
                if (observation.observationId == sent.observationId) null
                // Our own CAS acknowledgement proves no intervening write to these blocks.
                else if (!newer && !observation.blocked && observation.baseRevision == sent.baseRevision &&
                    observation.chest.blocks == sent.chest.blocks) observation.copy(baseRevision = revision)
                else observation
            },
        )
    }

    fun reject(id: String, reason: String = "conflict"): IslandChestBucket = copy(
        local = local.map { if (it.observationId == id) it.copy(blocked = true, rejection = reason) else it },
    )
}
