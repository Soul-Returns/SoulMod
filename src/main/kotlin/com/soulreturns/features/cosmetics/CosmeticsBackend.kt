package com.soulreturns.features.cosmetics

import com.soulreturns.platform.http.BackendClient
import com.soulreturns.platform.http.BackendResult
import kotlinx.serialization.json.JsonObject

/**
 * The cosmetics endpoints (rule://cosmetics). Every call goes through [BackendClient]. None of these paths
 * is on the Hypixel Alpha allowlist (default deny), so [AlphaGate] refuses them there, and
 * [CosmeticsSync] does not even try.
 */
internal object CosmeticsBackend {
    suspend fun catalog(): BackendResult<ParsedCatalog> {
        val result = BackendClient.get("/cosmetics/catalog", CatalogWire.serializer(), intent = "cosmetics-catalog", bypassCache = true)
        if (result is BackendResult.Ok) return BackendResult.Ok(CosmeticCodec.parseCatalog(result.value), result.fromCache, result.expiresAt)
        return result as BackendResult.Failure
    }

    suspend fun me(): BackendResult<MeWire> =
        BackendClient.get("/cosmetics/me", MeWire.serializer(), intent = "cosmetics-me", bypassCache = true)

    /** `id = null` unequips [slot]. */
    suspend fun equip(slot: String, id: String?): BackendResult<JsonObject> =
        BackendClient.post("/cosmetics/equip", EquipRequest(slot, id), EquipRequest.serializer(), intent = "cosmetics-equip")

    suspend fun watch(request: WatchRequest): BackendResult<JsonObject> =
        BackendClient.post("/cosmetics/watch", request, WatchRequest.serializer(), intent = "cosmetics-watch")
}
