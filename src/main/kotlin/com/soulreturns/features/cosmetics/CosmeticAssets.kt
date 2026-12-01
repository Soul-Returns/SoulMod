package com.soulreturns.features.cosmetics

import com.soulreturns.platform.concurrent.SoulScope
import com.soulreturns.platform.http.BackendClient
import com.soulreturns.platform.http.BackendResult
import com.soulreturns.util.SoulLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.HexFormat
import java.util.concurrent.ConcurrentHashMap

/**
 * The on-disk cache of cosmetic images, named by their sha256. Only data is ever fetched: at most the largest per-kind
 * cap ([CosmeticCodec.MAX_ANY_ASSET_BYTES]; the kind's own cap is checked against the catalog entry by
 * [CosmeticCodec.parseEntry] and [Cosmetics.assetFile]), size and hash checked before a file counts, never executed.
 *
 * [file] never blocks: the first call for an asset starts a single download job and answers null until it
 * has finished and [onReady] bumped the revision. A failure cools the asset down for [FAILURE_COOLDOWN_MS]
 * so a missing or wrong file is not retried per frame.
 */
internal class CosmeticAssetCache(
    private val dir: () -> Path,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onReady: () -> Unit,
    private val fetch: suspend (sha256: String, target: Path) -> BackendResult<BackendClient.Downloaded> = { sha, target ->
        BackendClient.download("/cosmetics/assets/$sha", target, "cosmetics-asset", CosmeticCodec.MAX_ANY_ASSET_BYTES, timeoutMs = 30_000L)
    },
    private val scope: CoroutineScope = SoulScope.io,
) {
    private val logger = SoulLogger("Soul/Cosmetics")

    private val ready = ConcurrentHashMap<String, Path>()
    private val jobs = ConcurrentHashMap<String, Job>()
    private val cooldownUntil = ConcurrentHashMap<String, Long>()
    private val lastFailure = ConcurrentHashMap<String, String>()

    /** Files supplied by the local dev override: they never touch the cache directory or the backend. */
    private val local = ConcurrentHashMap<String, Path>()

    fun registerLocal(sha256: String, path: Path) {
        local[sha256] = path
    }

    /** The verified local file for [asset], or null (and a download is under way when it is eligible). */
    fun file(asset: CosmeticAsset, allowDownload: Boolean): Path? {
        local[asset.sha256]?.let { if (Files.isRegularFile(it)) return it }
        ready[asset.sha256]?.let { return it }
        if (!allowDownload || !CosmeticCodec.validAsset(asset)) return null
        if ((cooldownUntil[asset.sha256] ?: 0L) > clock()) return null
        if (jobs.containsKey(asset.sha256)) return null
        // Started only once it is registered: a job that finished inside a compute on `jobs` would remove itself
        // re-entrantly (ConcurrentHashMap's "Recursive update", which crashed the render thread on a cached file).
        val job = scope.launch(start = CoroutineStart.LAZY) { load(asset) }
        if (jobs.putIfAbsent(asset.sha256, job) != null) {
            job.cancel()
            return null
        }
        job.invokeOnCompletion { jobs.remove(asset.sha256, job) }
        job.start()
        return null
    }

    private suspend fun load(asset: CosmeticAsset) {
        val target = dir().resolve(asset.sha256)
        try {
            if (Files.isRegularFile(target) && verify(target, asset)) return markReady(asset, target)
            Files.createDirectories(target.parent)
            val tmp = target.resolveSibling("${asset.sha256}.tmp")
            val result = fetch(asset.sha256, tmp)
            if (result !is BackendResult.Ok) {
                Files.deleteIfExists(tmp)
                return fail(asset, (result as BackendResult.Failure).message)
            }
            if (!admit(tmp, asset, target)) return fail(asset, "downloaded file does not match the catalog hash or size")
            markReady(asset, target)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            fail(asset, "${t.javaClass.simpleName}: ${t.message}")
        }
    }

    private fun markReady(asset: CosmeticAsset, path: Path) {
        ready[asset.sha256] = path
        cooldownUntil.remove(asset.sha256)
        lastFailure.remove(asset.sha256)
        onReady()
    }

    private fun fail(asset: CosmeticAsset, message: String) {
        cooldownUntil[asset.sha256] = clock() + FAILURE_COOLDOWN_MS
        lastFailure[asset.sha256] = message
        logger.warn("Cosmetic asset ${asset.sha256.take(12)} failed: $message")
    }

    /** Move [tmp] into place as [target] when it is exactly [asset]; delete it otherwise. */
    fun admit(tmp: Path, asset: CosmeticAsset, target: Path): Boolean {
        if (!verify(tmp, asset)) {
            Files.deleteIfExists(tmp)
            return false
        }
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
        }
        return true
    }

    fun clear() {
        ready.clear()
        cooldownUntil.clear()
        lastFailure.clear()
    }

    fun status(): Status = Status(ready.size, jobs.size, cooldownUntil.count { it.value > clock() }, lastFailure.toMap(), local.size)

    data class Status(val ready: Int, val downloading: Int, val coolingDown: Int, val failures: Map<String, String>, val local: Int)

    companion object {
        const val FAILURE_COOLDOWN_MS = 60_000L

        /** True when [path] is within the largest asset cap and exactly [asset]'s size and sha256. */
        fun verify(path: Path, asset: CosmeticAsset): Boolean {
            if (!CosmeticCodec.validAsset(asset)) return false
            val size = Files.size(path)
            if (size != asset.size || size > CosmeticCodec.MAX_ANY_ASSET_BYTES) return false
            val digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))
            return HexFormat.of().formatHex(digest) == asset.sha256
        }

        fun sha256(bytes: ByteArray): String = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
    }
}
