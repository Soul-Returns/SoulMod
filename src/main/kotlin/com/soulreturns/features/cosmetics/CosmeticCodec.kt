package com.soulreturns.features.cosmetics

import com.soulreturns.util.MojangUuid
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.util.UUID

/** `GET /cosmetics/catalog`: entries stay raw so one malformed row costs only itself. */
@Serializable
internal data class CatalogWire(val version: Long = 0, val cosmetics: List<JsonElement> = emptyList())

/** `GET /cosmetics/me`. */
@Serializable
internal data class MeWire(val owned: List<String> = emptyList(), val equipped: Map<String, String> = emptyMap())

@Serializable
internal data class EquipRequest(val slot: String, val id: String?)

@Serializable
internal data class WatchRequest(val add: List<String>, val remove: List<String>, val reset: Boolean)

/** A parsed catalog: [rejected] counts rows that did not satisfy the contract. */
internal data class ParsedCatalog(val version: Long, val entries: List<Cosmetic>, val rejected: Int)

/** Decoding and validating the contract's JSON shapes. Pure, so tests cover it without a backend. */
internal object CosmeticCodec {
    /** Asset cap of every kind without its own (badges). */
    const val MAX_ASSET_BYTES = 16L * 1024

    /** Capes: a full cape texture, or an animated strip of up to 32 frames. */
    const val MAX_CAPE_ASSET_BYTES = 256L * 1024

    /** The largest cap of any kind: the download and cache bound, the per-kind cap is checked against the catalog entry. */
    const val MAX_ANY_ASSET_BYTES = MAX_CAPE_ASSET_BYTES

    fun maxAssetBytes(kind: String): Long = if (kind == CosmeticKinds.CAPE_TEXTURE) MAX_CAPE_ASSET_BYTES else MAX_ASSET_BYTES

    val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }

    private val ID = Regex("^[a-z0-9_]{1,40}$")
    private val SLOT = Regex("^[a-z0-9_]{1,40}$")
    private val SHA256 = Regex("^[0-9a-f]{64}$")

    fun parseCatalog(body: String): ParsedCatalog = parseCatalog(json.decodeFromString(CatalogWire.serializer(), body))

    fun parseCatalog(wire: CatalogWire): ParsedCatalog {
        val entries = LinkedHashMap<String, Cosmetic>()
        var rejected = 0
        for (row in wire.cosmetics) {
            val entry = parseEntry(row)
            if (entry == null) rejected++ else entries[entry.id] = entry
        }
        return ParsedCatalog(wire.version, entries.values.toList(), rejected)
    }

    /** One entry, or null when its id, slot, kind, params or assets break the contract. */
    fun parseEntry(row: JsonElement): Cosmetic? {
        val entry = try {
            json.decodeFromJsonElement(Cosmetic.serializer(), row)
        } catch (_: Exception) {
            return null
        }
        if (!ID.matches(entry.id) || !SLOT.matches(entry.slot) || entry.kind.isBlank() || entry.kind.length > 64) return null
        val max = maxAssetBytes(entry.kind)
        if (entry.assets.any { (key, asset) -> key.isBlank() || !validAsset(asset, max) }) return null
        return entry
    }

    fun validAsset(asset: CosmeticAsset, max: Long = MAX_ANY_ASSET_BYTES): Boolean = SHA256.matches(asset.sha256) && asset.size in 1..max

    /** A `{slot: id}` object; non-string values are dropped, a non-object is nothing. */
    fun parseLoadout(element: JsonElement?): Loadout {
        val obj = element as? JsonObject ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        for ((slot, value) in obj) {
            val id = (value as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: continue
            if (SLOT.matches(slot) && ID.matches(id)) out[slot] = id
        }
        return out
    }

    /** `{"loadouts": {uuid: {slot: id}}}`; unparseable uuids are skipped. */
    fun parseLoadouts(body: JsonObject): Map<UUID, Loadout> {
        val rows = body["loadouts"] as? JsonObject ?: return emptyMap()
        val out = HashMap<UUID, Loadout>()
        for ((key, value) in rows) {
            val uuid = MojangUuid.parse(key) ?: continue
            out[uuid] = parseLoadout(value)
        }
        return out
    }

    /** `{"equipped": {…}}` from `POST /cosmetics/equip`; null when the body has no such object. */
    fun parseEquipped(body: JsonObject): Loadout? = (body["equipped"] as? JsonObject)?.let { parseLoadout(it) }

    /** `{"uuid": "…", "equipped": {…}}` of a `cosmetics-loadout` event. */
    fun parseLoadoutEvent(data: JsonObject): Pair<UUID, Loadout>? {
        val uuid = MojangUuid.parse((data["uuid"] as? JsonPrimitive)?.contentOrNull) ?: return null
        val equipped = data["equipped"] as? JsonObject ?: return null
        return uuid to parseLoadout(equipped)
    }

    fun parseMe(body: String): MeWire = json.decodeFromString(MeWire.serializer(), body)

    /** A definition for the local override: one catalog entry's JSON, as the dev file or a pasted row. */
    fun parseDefinition(text: String): Cosmetic? = try {
        parseEntry(json.parseToJsonElement(text).jsonObject)
    } catch (_: Exception) {
        null
    }

}
